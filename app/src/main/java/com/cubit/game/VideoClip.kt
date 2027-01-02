package com.betapix.cubit

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** The timing of a shared solve clip: a look round every side, then the taps at an even beat. */
object ClipPlan {
    const val FRAME_MS = 40
    const val TOUR_STEP = 26
    const val TOUR_FRAMES = TOUR_STEP * 7
    const val LEAD_FRAMES = 15
    const val TAIL_FRAMES = 60
    const val CARD_FRAMES = 150
    /** Shorts length: a longer solve is sped up to fit. */
    private const val MAX_PLAY_MS = 60_000L
    /** The frame each tap is played on, keeping the solver's own pace as the replay screen does. */
    fun tapFrames(times: LongArray, speed: Int = 1): IntArray {
        var t = 0L
        val at = LongArray(times.size) { i -> if (i > 0) t += (times[i] - times[i - 1]).coerceIn(250L, 1500L); t }
        val squeeze = if (t > MAX_PLAY_MS) MAX_PLAY_MS.toDouble() / t else 1.0
        return IntArray(at.size) { LEAD_FRAMES + (at[it] * squeeze / speed / FRAME_MS).toInt() }
    }
}

/** A sound effect to mix into the clip: which raw resource, when, how loud and at what pitch. */
class ClipSound(val res: Int, val atMs: Long, val vol: Float, val rate: Float = 1f)

/**
 * Writes an MP4 (H.264 video, AAC sound) with the phone's own codecs, so no library is needed. Give it every frame
 * with [frame], then [finish] with the sounds. [w] and [h] should be multiples of 16.
 */
class VideoClip(private val ctx: Context, private val w: Int, private val h: Int) {
    private val rate = 44100
    private class Sample(val data: ByteArray, val pts: Long, val flags: Int)

    /** One codec and what has come out of it. Held in memory: a clip is a few megabytes. */
    private class Encoder(format: MediaFormat) {
        val codec: MediaCodec = MediaCodec.createEncoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        var output: MediaFormat? = null
        val samples = ArrayList<Sample>()
        private var ended = false
        private val info = MediaCodec.BufferInfo()

        init {
            try { codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start() }
            catch (e: Exception) { codec.release(); throw e }
        }

        fun drain(toEnd: Boolean) {
            var idle = 0
            while (!ended) {
                val i = codec.dequeueOutputBuffer(info, if (toEnd) 10_000L else 0L)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) output = codec.outputFormat
                else if (i >= 0) {
                    idle = 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val b = codec.getOutputBuffer(i)!!
                        b.position(info.offset); b.limit(info.offset + info.size)
                        samples.add(Sample(ByteArray(info.size).also { b.get(it) }, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME))
                    }
                    ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(i, false)
                } else if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!toEnd) return
                    check(++idle < 500) { "encoder stalled" }
                }
            }
        }

        fun input(): Int {
            repeat(500) {
                val i = codec.dequeueInputBuffer(10_000L)
                if (i >= 0) return i
                drain(false)
            }
            error("encoder stalled")
        }

        fun end(pts: Long) {
            codec.queueInputBuffer(input(), 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
        }
    }

    private val video = Encoder(MediaFormat.createVideoFormat("video/avc", w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
        setInteger(MediaFormat.KEY_FRAME_RATE, 1000 / ClipPlan.FRAME_MS)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        // Say which colours the frames are in, or players guess, and HD guesses come out off.
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_PAL)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
    })
    private var count = 0
    private val row = ByteArray(w)

    /** Adds one frame of ARGB pixels. */
    fun frame(px: IntArray) {
        val i = video.input()
        val img = video.codec.getInputImage(i)!!
        val (yp, up, vp) = img.planes
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = px[y * w + x]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
                row[x] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte()
                if (x and 1 == 0 && y and 1 == 0) {
                    val cx = x / 2; val cy = y / 2
                    up.buffer.put(cy * up.rowStride + cx * up.pixelStride, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                    vp.buffer.put(cy * vp.rowStride + cx * vp.pixelStride, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
                }
            }
            if (yp.pixelStride == 1) { yp.buffer.position(y * yp.rowStride); yp.buffer.put(row) }
            else for (x in 0 until w) yp.buffer.put(y * yp.rowStride + x * yp.pixelStride, row[x])
        }
        video.codec.queueInputBuffer(i, 0, w * h * 3 / 2, count++ * ClipPlan.FRAME_MS * 1000L, 0)
        video.drain(false)
    }

    /** Mixes [sounds] into a track as long as the video and writes [out]. */
    fun finish(out: File, sounds: List<ClipSound>) {
        video.end(count * ClipPlan.FRAME_MS * 1000L)
        val pcm = mix(sounds, (count.toLong() * ClipPlan.FRAME_MS * rate / 1000).toInt())
        val audio = Encoder(MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
        })
        try {
            var at = 0
            while (at < pcm.size) {
                val i = audio.input()
                val b = audio.codec.getInputBuffer(i)!!
                b.clear()
                val n = minOf(pcm.size - at, b.remaining() / 2, 2048)
                b.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(pcm, at, n)
                audio.codec.queueInputBuffer(i, 0, n * 2, at * 1_000_000L / rate, 0)
                at += n
                audio.drain(false)
            }
            audio.end(at * 1_000_000L / rate)
            val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val tracks = listOf(video, audio).map { muxer.addTrack(it.output!!) to it.samples }
                muxer.start()
                val info = MediaCodec.BufferInfo()
                // Both tracks in time order, so players needn't seek back and forth.
                tracks.flatMap { (t, list) -> list.map { t to it } }.sortedBy { it.second.pts }.forEach { (t, s) ->
                    info.set(0, s.data.size, s.pts, s.flags)
                    muxer.writeSampleData(t, ByteBuffer.wrap(s.data), info)
                }
                muxer.stop()
            } finally { muxer.release() }
        } finally { audio.codec.release() }
    }

    fun release() = video.codec.release()

    private fun mix(sounds: List<ClipSound>, length: Int): ShortArray {
        val sum = FloatArray(length)
        val decoded = HashMap<Int, Pair<FloatArray, Int>>()
        for (s in sounds) {
            val (data, from) = decoded.getOrPut(s.res) { decode(s.res) }
            val step = from * s.rate.toDouble() / rate
            var src = 0.0
            var i = (s.atMs * rate / 1000).toInt()
            while (i < length && src < data.size - 1) {
                val k = src.toInt(); val f = (src - k).toFloat()
                sum[i++] += (data[k] * (1 - f) + data[k + 1] * f) * s.vol
                src += step
            }
        }
        return ShortArray(length) { sum[it].coerceIn(-32768f, 32767f).toInt().toShort() }
    }

    /** A raw sound as mono samples, and its sample rate. */
    private fun decode(res: Int): Pair<FloatArray, Int> {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ctx.resources.openRawResourceFd(res).use { ex.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val format = ex.getTrackFormat(0)
            ex.selectTrack(0)
            val d = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            d.configure(format, null, null, 0); d.start()
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val out = ArrayList<Float>()
            val info = MediaCodec.BufferInfo()
            var fed = false
            var idle = 0
            while (true) {
                if (!fed) {
                    val i = d.dequeueInputBuffer(10_000L)
                    if (i >= 0) {
                        val n = ex.readSampleData(d.getInputBuffer(i)!!, 0)
                        if (n < 0) { d.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { d.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = d.dequeueOutputBuffer(info, 10_000L)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    channels = d.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    sampleRate = d.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else if (o >= 0) {
                    idle = 0
                    val b = d.getOutputBuffer(o)!!
                    b.position(info.offset); b.limit(info.offset + info.size)
                    val s = b.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                    while (s.remaining() >= channels) {
                        var v = 0f; repeat(channels) { v += s.get() }
                        out.add(v / channels)
                    }
                    d.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else check(++idle < 500) { "decoder stalled" }
            }
            return out.toFloatArray() to sampleRate
        } finally { codec?.release(); ex.release() }
    }
}
