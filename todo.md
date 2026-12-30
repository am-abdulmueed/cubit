D:\coding\cubit-original\app\src\main\java\com\cubit\game\MainActivity.kt
  2209,33:         if (prefs.friendCode == DEV_CODE || DEV_CODE in prefs.friends) return
  2209,45:         if (prefs.friendCode == DEV_CODE || DEV_CODE in prefs.friends) return
  2210,133:         card(c, Glyph.BADGE, tr("Add the developer"), tr("{0} made Cubit and would love to be your friend · {1}", DEV_NAME, fmtCode(DEV_CODE)), action = tr("Add"), top = top) {
  2211,23:             addFriend(DEV_CODE, then)
  2305,34:         if (pl.dev || pl.code == DEV_CODE) t.add(devLine(), 6)
  3041,33:         if (prefs.friendCode != DEV_CODE && DEV_CODE !in prefs.friends)
  3041,45:         if (prefs.friendCode != DEV_CODE && DEV_CODE !in prefs.friends)
  3042,85:             boardLine(links, null, tr("Add {0} as a friend", DEV_NAME)) { addFriend(DEV_CODE) { refresh() } }

D:\coding\cubit-original\app\src\main\java\com\cubit\game\Social.kt
  56,11: const val DEV_CODE = "18B72243"


  dev code change karna ha huma