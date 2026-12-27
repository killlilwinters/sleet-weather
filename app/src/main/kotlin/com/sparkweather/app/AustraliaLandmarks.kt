package com.sparkweather.app

// Sydney
internal val sydneyOperaHouseRows by lazy {
    listOf(
        "w", "..www", "....swwww", ".......swwwww", "........swwwwww", "...www.....swwwwwww",
        "..swwwww..swwwwwwww", "....swwwwww.swwwwwwww", "...swwwwwwwswwwwwwwww",
        "wwwww.....swwwwwwwswwwwwwwws.....", ".wwwwwww..swwwwwwwswwwwwwwws.wwwwww",
        ".swwwwwwww.swwwwwwwswwwwwwswwwwwwws", "swwwwwwwwswwwwwwwswwwwwswwwwwwws.",
        "swwwwwwwwswwwwwwwswwwwsbwwwwwws..", "...swwwwwwwswwwwwwwswwwsbbwwwwws..wwwww",
        "...swwwwwwsswwwssssswwsbbbbwwws...swwws", ".swwssbbbswsbbbbswsbbbbbwws....swws",
        ".ssbbbbbbsbbbbbbssbbbbbbbsbbbbbbsbs", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.",
        ".wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww.", "ggggggggggggggggggggggggggggggggggggggggggggg",
        "wwwwwsswwwwwwwwwwwwwwwwwwwsswwwwwwwwwwwwwwwwwss",
        "wwwwwsswwwwwwwwwwwwwwwwwwwsswwwwwwwwwwwwwwwwwss",
        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    )
}

// Melbourne — Flinders Street Station
internal object MelbourneArt {
    val rows = listOf(
        "g", "g", "g", "t", "ttb", "www", "www", "tttgtbb", "ttttgtbbb", "ttgttgtbbbb",
        "................ttgttgtbbbb...............t", "................tttgttgttbbbb.............ttb",
        ".................tttgttgttbbbb............tttbb",
        "..................tttgttgttbbbb...........wwwwwww",
        "................wwwwwwwwwwwwwww...........ggggs",
        ".................gggggggggggss............ggwgs",
        ".................gbgbgggggbgbs............gwdws",
        "..........g......ggggggggggggs............ggwgs",
        "........tttbb.wwwwwwwwwwwwwwwwwww.........ggggs",
        ".......tttttbb.gggggggggggggggss..........ggggs",
        ".......tttttbb.gggggggwdwgggggss..rrb..rrbggggs",
        "......wwwwwwwwwgggggggwdwgggggss.rrrrbrrrrggggs",
        "........gggggggggggggggwwwgggggsswwwwwwwwwwggggsw",
        "........gggggggggggggggggggggggssgggggggggggggggg",
        "........gggggggggggggggggggggggssgggggggggggggggg",
        "........ggbbgbbggggggggggggggggssgbggbggbggbggbgg",
        "........ggbbgbbggggggggggggggggssgbggbggbggbggbgg",
        "........ggbbgbbgggggggbbbbbggggssgbggbggbggbggbgg",
        "........ggggggggggggbgbbgbbgbggssgggggggggggggggg",
        "........ggbbgbbgggggbgbbgbbgbggssgbggbggbggbggbgg",
        "........ggbbgbbggggbbgbbgbbgbbgssgbggbggbggbggbgg",
        "........ggbbgbbggggbbgbbgbbgbbgssgbggbggbggbggbgg",
        "........rrrrrrrrgggggggggggggggssrrrrrrrrrrrrrrrr",
        "........gggggggggggbbgbbgbbgbbgssgggggggggggggggg",
        "........gbbbgbbbgggggggggggggggssgbbgbbgbbgbbgbbg",
        "........gbbbgbbbgggbbbbbbbbbbbgssgbbgbbgbbgbbgbbg",
        "........gbbbgbbbgggbbbbbbbbbbbgssgbbgbbgbbgbbgbbg"
    )
}

// Brisbane — Story Bridge
internal object BrisbaneArt {
    val rows = listOf(
        "g", "www", ".ww.w", ".wsws.w", ".w.sws..w", "..w.sws...w", "..w..sws...ww",
        "w..............w.s.w.s..wsw............", "ww............w..s.w.s..ws.w...........",
        "wwsw..........ww..s.w.s..ws..ww..........", "wws.w.........ww..s.w.s..w.s..ww.........",
        "w.w.s.w.......wsw.s..w..s.w.s..wsw.........", "w.w.s..w......w.w.s..w..s.w.s..ws.w........",
        "ws.w.s..ww....ws.w.s..w..s.w..s.w.s.w........", "w..w..s.wsw..ws..w.s..w..s.w..s.w.s..w.......",
        "ws..w..s.w.sw.ws..ws...w...sw..s.w..s.ww.......",
        "ws..w..s.w.s.w.s..ws...w...sw...sw..s.w.wwww...",
        "ws...w...sw.s.ws...ws...w...sw...sw...sw..s.wwwww",
        "ws...w...sw..sws...ws...w...sw...sw...sw..s.w.s.w",
        "w....w....w...w....w....w....w....w....w...sw..sw",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww",
        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
        "...ggg...............ggggg.........ws........ws",
        "...ggg...............ggggg.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "...wws...............wwwws.........ws........ws",
        "..wwwww.............wwwwwww........ws........ws",
        "..wwwww.............wwwwwww........ws........ws"
    )
}

// Perth — Bell Tower
internal object PerthArt {
    val rows = listOf(
        "w", "w", "w", "w", "w", "w", "w", "wwb", "www", "wtb", "wtb", "www", "wtb", "wtb", "www",
        "wtttb", "wtttb", "wgbww", "gbttb", "gbtttb.", "grbwwww..", "gbwtgbb..", "grbwttgb...",
        "gbwwwwwgb..", "grbggggggrb..", "grbwtttttgb..", "grb.wtttttgrb..", "grb.wtttttbgb..",
        "grrb.wtttttbgrb..", "grb.gggggggggrrb.", "grrb..wtttttb.grb..", "grrb.wtttttttbgrb..",
        "grrb.wtttttttbgrrb.", "grrb.wtttttttbgrrb.", "grrb.ggggggggggrrb.", "grrrbwtdddddtbgrrb.",
        "grrrbwtdddddtgrrrb.", "grrrbwtdddddtgrrrb.", "wwww....wtdddddtb....wwww"
    )
}

// Adelaide — Adelaide Oval
internal object AdelaideArt {
    val rows = listOf(
        "w", "***...........w...........***", "***........wwwwwww........***",
        "s.......wwswwwwswww.......s", "s.....wwwwswwwwswwwws.....s", "s....wwwwwswwwwswwwwbs....s",
        "wwwww.s..wwswwwwswwwwswwwwbsss..s.wwwww", "wwwwwswww.wwwswwwwswwwwswwwwbssss.wwwwwswww",
        "wwswwwwswwwswwwswwwwwwwwwswwwwbswsswswwwwswwwss",
        "wwwswwwwswwwswbbbwbbbwbbbwbbbwbbbwbbwswwwwswwwsss",
        "wwwswwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbwswwwwwwwwwss",
        "wbbbwbbbwbbbwwbbbwbbbwbbbwbbbwbbbwbbbbwbbbwbbbwbb",
        "brbrbrbrsrbrbrbrbrbrbrbrbrbrbrbrbrsrbrbrbrb", "bbbbbbbbsbbbbbbbbbbbbbbbbbbbbbbbbbsbbbbbbbb",
        "brbrbrbrsrbrbrbrbrbrbrbrbrbrbrbrbrsrbrbrbrb", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww",
        "gggggggggggggggggggggggggggggggggggggggssssssss",
        "gggggggggggggggggggggggggggggggggggggggssssssss",
        "gggbggggbggggbggggbggggbggggbggggbggggbssssbsss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbssbbbss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbssbbbss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbssbbbss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbssbbbss"
    )
}

// Canberra — Parliament House
internal object CanberraArt {
    val rows = listOf(
        "*", "w", "w", "w", "w", "w", "w", "w", "w", "w", "w", "www", "wwwww", "wws.sbw", "ww.s.s.bw",
        "wws...sbw", "ww.s...s.bw", "ww..s...s..bw", "ww..s.....s..bw", "ww..s.....s..bw",
        "ww..s.......s..bw", "ww...s.......s...bw", "ww....s.......s....bw", "ww...s.........s...bw",
        "tttt.........ww....s.........s....bw.........tttt",
        "wwwwtttttt..wwsssssssssssssssssssssbw..ttttttssss",
        "wwwwwwwwwwtttwwwwwwwwwwwwwwwwwwwwwwwtttwwwwwwssss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwssss",
        "wwwwwwwwwwwwgggggggggggggggggggggggggwwwwwwwwssss",
        "wwwwwwwwwwwwwgggwgggwgggwgggwgggwgggwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "wwwwwwwwwwwwwbbbwbbbwbbbwbbbwbbbwbbbwwwwwwwwwssss",
        "ttttttttttttttttttttttttttttttttttttttttttttttttt",
        "ttttttttttttttttttttttttttttttttttttttttttttttttt"
    )
}

// Hobart — Cascade Brewery
internal object HobartArt {
    val rows = listOf(
        "gws", "...w...ggggggs...swww", "...wwwwwwwwwwwwwwwrrb", "....gggggggggggss.rrb",
        "....gggggggggggss.rrb", "....ggbbgbbggbbss.rrb", "....ggbbgbbggbbss.rrb",
        "w.....gggggggggggss.rrb.s", "wwwwwwwwwwwwwwwwwwwwwwwww", "gggggggggggggggggggggss",
        "gggbbgggbbgggbbgggbbgss", "gggbbgggbbgggbbgggbbgss", "w......gggbbgggbbgggbbgggbbgss......s",
        "wwwwwwwgggggggggggggggggggggsswwwwwww", "gggggggggggggggggggggggggggggggggss",
        "wwggggwwggggwwggggggggwwggggssgggss", "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss",
        "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss", "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss",
        "wwggggwwggggwwggggggggwwggggssgggss", "wwggggwwggggwwggggggggwwggggssgggss",
        "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss", "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss",
        "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss", "wwggggwwggggwwggggggggwwggggssgggss",
        "wwggggwwggggwwggggggggwwggggssgggss", "wwgbbgwwgbbgwwggbbggggwwgbbgssgggss",
        "ttt..wwgbbgwwgbbgwwggbbggggwwgbbgssgggss.....", "ttt..wwgbbgwwgbbgwwggbbggggwwgbbgssgggss.....",
        "tttttt.wwggggwwggggwwggggggggwwggggssgggssrrrrrrr",
        "tttttt.wwggggwwggggwwggggggggwwggggssgggss.wwwwww",
        "tttttt.wwgbbgwwgbbgwwggbbggggwwgbbgssgggss.wwwwww",
        "tttttt.wwgbbgwwgbbgwwggbbggggwwgbbgssgggss.wbwbww",
        "tttttt.wwgbbgwwgbbgwwggbbggggwwgbbgssgggss.wbwbww",
        "tttttt.wwggggwwggggwwggggggggwwggggssgggss.wwwwww",
        "tttttt.wwggggwwggggwwggggggggwwggggssgggss.wwwwww"
    )
}

// Darwin — Convention Centre
internal object DarwinArt {
    val rows = listOf(
        "wwwwwwwwwwwwwww", "wwwwwwwwwwwwwwwwwwwwwwwww", "wwwwwwwwwsssssssssssswwwwwwwwwwww",
        "wwwwwwwsssssbgbbgbbgbbgbssswwwwwwwwwwww", "wwwwwssssgbbgbbgbbgbbgbbgbbgbssssswwwwwwwww",
        "wwwwsssbgbbgbbgbbgbbgbbgbbgbbgbbsbbssswwwwwwwww",
        "wwwssbgbbgbbgbbgbbgbbgbbgbbgbbgbbsbbsbbsswwwwwwww",
        ".ssgbtttbgbbgbbgbbgbbgbbgbbgbbgbbsbbsbbsbssswwwww",
        "s.sstttttssssssssssssssssssssssssssssssstttssswww",
        ".bgtttttgbbgbtttbgbbgbbgbbgbbgbbsbbsbbtttttbsss",
        "..bgtttttgbbgtttttgbbgbbgbbgbbgbbsbbsbbtttttbsb.s",
        "bgbtttbgbbgtttttgbbgbbgbbgbbgbbsbbsbbtttttbsb", "bgbbdbbgbbgtttttgbbgbbgbbgbbgbbsbbsbbstttbbsb",
        "bgbbdbbgbbgbtttbgbbgbbgbbgbbgbbsbbsbbsbdsbbsb",
        "wwwwwwdwwwwwwwwdwwwwwwwwwwwwwwwwwwwwwwwwwdwwwwwww",
        "ssbbssdbssbbssbdssbbssbbssbbssbbssbbssbbsdbbsssss",
        "ssbbssdbssbbssbdssbbssbbssbbssbbssbbssbbsdbbsssss"
    )
}

// Gold Coast — Q1
internal object GoldCoastArt {
    val rows = listOf(
        "w", "w", "w", "w", "w", "..www", "...wssw", "...wwbssw", "..wwwbsss", "..wwwwbsbsw",
        "wwwwwwbsbss", "wsswswsbsbd", "wsswswsbsbd", "wbbwbbbdsdd", "wsswsssbsbd", "wsswsssbsbd",
        "wsswsssbsbd", "wbbwbbbdsdd", "wsswsssbsbd", "wsswsssbsbd", "wsswsssbsbd", "wbbwbbbdsdd",
        "wsswsssbsbd", "wsswsssbsbd", "wsswsssbsbd", "wbbwbbbdsdd", "wsswsssbsbd", "wsswsssbsbd",
        "wsswsssbsbd", "wbbwbbbdsdd", "wsswsssbsbd", "wsswsssbsbd", "wsswsssbsbd", "wbbwbbbdsdd",
        "wsswsssbsbd", "wwwwwwwwwwwwwwwwwwwwwwwww", "gggggggggggggggggggggss", "gbbgbbgbbgbbgbbgbbgggss",
        "gbbgbbgbbgbbgbbgbbgggss"
    )
}

// Newcastle — Nobbys Head Light
internal object NewcastleArt {
    val rows = listOf(
        "w", "w", "..w.w", "..w.w", "..w.w", ".wwwwww", ".bwbwbb", ".bwbwbb", ".gggggg", ".wwws", ".wwws",
        ".wwws", ".wwws", "......wwws...ww", "......wwws...**", "rrrrrrwwwsrrrws",
        "......ttt.wwwwwwwwwss.wsrrrrrrrrr", ".....ttt.wbwwwwwwbss.wswwwwwwss",
        ".....ttt.wbwwwwwwbss.wswwbwbwss", "......ttttttttttttttttttttttt",
        "....ttttwwttttttttttttttttbbb", "....ttttwwtttttttttttttttttbbbt",
        "...tttttwwtttttttttttttttttbbbs", "....ttttwwtttttttttbbbbbbtttbbbst",
        "...tttbbwbbtttttttttttttttttbbbdd", "...tttttwwtttttttttttttttttttbbbsst",
        "..tttttwwtttttttttttttbbbbbbtbbbsss", "...tttttwwttttttttttttttttttttbbbssst",
        "..bbbbbwwtttttttttttttttttttttbbbsdds", "..ttttttwwtttttbbbbbbttttttttttbbbsssst",
        "..tttttttwwwtttttttttttttttttttbbbsssst", ".ttttttttttwwttttttttttttttttttbbbsssss",
        "bbbbbbtttttttwwtttttttttttttttttbbbsssddt", ".tttttttttttttwwwttbbbbbttttttttbbbssssss",
        ".ttttttttttttttttwwttttttttttttttbbbsssssdd",
        "ggggggggggggggggggggggggggggggggggggggggggggggggg",
        "ggggggggggggggggggggggggggggggggggggggggggggggggg",
        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    )
}

// Wollongong — Flagstaff Point Lighthouse
internal object WollongongArt {
    val rows = listOf(
        "g", "w", "wws", "wwwws", "wwwwwww", "**w*s", "w*w*s", "w*w*s", "w.ww*w*sw.w", "wwwwwwwwwww",
        "ggggggggggg", "wwwwwwwww", "wwwwwss", "wwwwwss", "wwwwwss", "wwwwwss", "wwwwwss", "wwwbwss",
        "wwwbwss", "wwwwwss", "wwwwwss", "wwwwwss", "wwwwwss", "wwwwwss", "wwwbwss", "wwwbwss", "wwwwwss",
        "wwwwwss", "wwwwwss", "wgggggggs", "wwwwwwwss", "wwwdddwss", "wwwdddwss",
        "w.w.w.w.w.w.w...wwwwdddwsss..wwwwd.........", "wwwwwwwwwwwwww..wwwwdddwsss..ssssd.........",
        "w.w.w.w.w.wtwttttttttttttttwwwdsswwwwwd....", ".tttttttttttttttttttttttttsssdssssssswwwd",
        "ttttttttttttttttttttttttttttsssdssssssssssdbb", "ttttttttttttttttttttttttttttsssdssssssssssdbb"
    )
}

// Sunshine Coast — Big Pineapple
internal object SunshineCoastArt {
    val rows = listOf(
        "t", "t", "t.....t.....b", "t...twb...b", "tt..twb..bb", "tt....tt.twb.bb....bb",
        "tttt...tt.twb.bb...bbbb", "t...ttt.ttttwbbbb.bbb...b", "tttttttwbbbbbbb",
        "ttttt..ttttwbbbb..bbbbb", "tt...tttttttwbbbbbbb...bb", "t......tttttwbbbbb......b", "ttttttbbb",
        "ttttttbbb", "wwwwwwwwwww", "grgggrgrgrrbr", "gggrgrgggrgbrrr", "ggggrgggggrrrrr",
        "rgggrgrgggrgbrrrb", "grgrgggrgrggrbrbr", "gggrgggggrggggrbrrr", "ggrgrgggrgrgggbrbrr",
        "grgggrgrgggrgrrrrbr", "rgggggrgggggrgrrrrb", "grgggrgrgggrgrrrrbr", "ggrgrgggrgrgggbrbrr",
        "gggrgggggrggggrbrrr", "ggrgrgggrgrgggbrbrr", "grgggrgrgggrgrrrrbr", "rgggggrgggggrgrrrrb",
        "grgggrgrgggrgrrrrbr", "ggrgrgggrgrgggbrbrr", "gggrgggggrggggrbrrr", "ggrgrgggrgrgggbrbrr",
        "grgggrgrgggrgrrrrbr", "rgggggrgdddgrgrrrrb", "tttttttrgggrgrdddrgrrrrbttttttt",
        "tttttttgrgrgggdddgggbrbrttttttt", "tttttttggrggggdddggrrbrrttttttt"
    )
}
