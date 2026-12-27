package com.sparkweather.app

// Berlin
internal val fernsehturmRows by lazy {
    listOf(
        "*", "r", "w", "r", "w", "r", "w", "r", "wws", "bsb", "bsb", "wws", "gwwws", "gwwwwss", "woobobs",
        "wbbbbbs", "wwwwwss", "wwssb", "bsb", "wws", "wws", "wws", "wws", "wws", "wws", "wws", "wws",
        "wws", "wws", "wws", "wws", "wws", "wws", "wws", "wwwss", "wwwss", "wwwss", "wwwss", "wwwss"
    )
}

// Hamburg — Elbphilharmonie
internal object HamburgArt {
    val rows = listOf(
        "wssss", "wssss", "wssss", "wbssbsb", "wbssbsb", "wsssbsssb", "wssswssswsss.",
        "wssbwssbwssbwssb.", "wbsbwbsbwbsbwbsbwbsb.", "wssswssswssswssswssswsss.",
        "wssbwssbwssbwssbwssbwssbwssb.", "wsbwwsbswsbswsbswsbswsbswswswsbs.",
        "wsssbsbswsbswsbswsbswsbswwsbwsbs.", "wwsssbsswssswssswssswsssbsssbsss.",
        "wsbwsbbswsbswsbswsbswsbbssbsbsbs.", "wsbwsbbswsbswsbswsbswsbbssbsbsbs.",
        "wsbwsbsswssswssswssswssbsbsbbsss.", "wsbwsbbswsbswsbswsbswsbbsbsbbsbs.",
        "wsbwsbbswsbswsbswsbswsbbsbsbbsbs.", "sssssssswssswssswssswssbsbsbbsss.",
        "ssssssbswsbswsbswsbswsbbsbsbbsbs.", "wsbswsbswsbswsbswsbswsbbsbsbbsbs.",
        "wssswssswssswssswssswssswssswsss.", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.",
        "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb", "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb",
        "rrbbrrrrbrrrrrrrrbrrrrrrrrbbbbb", "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb",
        "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb", "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb",
        "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb", "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb",
        "rrrrrrrrbrrrrrrrrbrrrrrrrrbbbbb"
    )
}

// Munich — Frauenkirche
internal object MunichArt {
    val rows = listOf(
        "g", "........ttt.......g", "........tttss.....ttt", "........ttttssb...tttss",
        ".........ttttssb..tttssbb", ".........bbbbbbb..tttssbb", ".........wbbwbbs..bbbbbbb",
        ".........wbbwbbs..wbbwbbs", ".........wbbwbbs..wbbwbbs", ".........wbbwbbs..wbbwbbs",
        ".........wwwwwww..wbbwbbs", ".........wbwbwbs..wwwwwws", ".........wbwbwbs..wbwbwbs",
        ".........wwwwwww..wbwbwbs", ".........wbwbwbs..wwwwwws", ".........wbwbwbs..wbwbwbs",
        ".........wwwwwww..wbwbwbs", "..............rrwbrbs..wrrrrrrrrrrr",
        "................rrwbrbs.rrrrrrrrrrrrrrr", "..................rrwbrbrrrrrrrrrrrrrrrrrrr",
        "...................rrwbrrrrrrrrrrrrrrrrrrrrrr",
        "....................rrwbrrrrrrrrrrrrrrrrrrrrrrr",
        "....................rrwbbbbbbbbbbbbbbbbbbbbbbbb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbrwbbrwbbrwbbrwbbrwbbrrb",
        "....................rrwbbbbbbbbbbbbbbbbbbbbbbbb"
    )
}

// Cologne — Cathedral
internal object CologneArt {
    val rows = listOf(
        ".............g............g", ".............b............b", ".............b............b",
        ".............b............b", ".............wbs..........wbs", ".............wbs..........wbs",
        ".............wbs..........wbs", ".............wbsbs........wbsbs",
        ".............wbsbs........wbsbs", ".............wbbbs........wbbbs",
        ".............bwbwbwb......bwbwbwb", ".............bwbwbwb......bwbwbwb",
        ".............bbbbbbb......bbbbbbb", ".............wobwbob......wobwbob",
        ".............wobwbob......wobwbob", ".............wobwbob......wobwbob",
        ".............wobwbob......wobwbob", ".............wobwbob......wobwbob",
        ".............wwwwwww......wwwwwww", "............bwbbbwbb.....bwbbbwbb",
        "............bwbbbwbb.....bwbbbwbb", "............bwbbbwbb.....bwbbbwbb",
        ".............bbbbbbbbb....bbbbbbbbb", ".............wbobbobbw....wbobbobbw",
        ".............wbobbobbw....wbobbobbw", ".............wbobbobbw.w..wbobbobbw",
        ".............wbobbobbwwbb.wbobbobbw", ".............wbobbobbwbbsbwbobbobbw",
        ".............wbobbobwbbbsbbbobbobbw", ".............wbobbobwbbowbbbobbobbw",
        ".............bbbbbbbwbbowbbbbbbbbbb", ".............wbbwdwbbbbbbbbbbwdwbbw",
        ".............wbbwdwbwbdddbwbbwdwbbw", ".............wbbwdwbwbdddbwbbwdwbbw",
        ".............wbbwdwbwbdddbwbbwdwbbw", ".............wbbwdwbwbdddbwbbwdwbbw",
        ".............wbbwdwbwbdddbwbbwdwbbw"
    )
}

// Frankfurt am Main — Commerzbank Tower
internal object FrankfurtamMainArt {
    val rows = listOf(
        "w", "w", "w", "w", "w", "wwss", "wwbs", "wwbs", "wwbs", "wwbsbwss", "wwbsbwss", "wwbsbwss",
        "wsssbwss", "wsssbwss", "wsssbwss", "wwbsbwss", "wwbsbwss", "wwbsbwss", "wbssbwsss", "wbssbwsss",
        "wwbsbwssbsb", "wwbsbwssbsb", "wwbsbwssbsb", "wwbsbwssbsb", "wwbsbwssbsb", "wwbsbwssbws",
        "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbsb", "wwbsbwssbsb", "wwbsbwssbsb",
        "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbws", "wwbsbwssbws"
    )
}

// Stuttgart — Mercedes-Benz Museum
internal object StuttgartArt {
    val rows = listOf(
        "wwwwwwwwwwwwss", "wwwwwwwwwwwwwwwwwwwwwsss", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwbbbb",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwbbbbb", "wwwwwwwwwwwwwwwwwwwwsssssssssssssssbbb",
        "ssssssssssobbbobbbobbbobbbobbbobbbobbbss", "booboobooboobooboobooboobooboobbbbbbbb",
        "obboobboobboobboobboobboobbobssssssssss", "ssssssssssssswwwwwwwwwwwwwwwwwwwwwwwww",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwbbbbb", "wwwwwwwwwwwwwwwwwwwssssssssssssssbbbbb",
        "sssssssssbobobobobobobobobobobobobobb", "bobbobbobbobbobbobbobbobbobbobbsssssss",
        "bbbbbbbbbbbbbbbbbbbbsssssssssssswwwww", "sssssssssswwwwwwwwwwwwwwwwwwwwwwwwwww",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwssssssssbbb", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwbbbbb",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwbbbbb", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
        "wbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbw", "wbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbw",
        "wbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbwbbbw"
    )
}

// Düsseldorf — Rheinturm
internal object DusseldorfArt {
    val rows = listOf(
        "g", "w", "w", "w", "r", "r", "w", "w", "bbbbb", "wwwwwwwsbb", "boobobb", "boobobb", "bbbbbbbbb",
        "wwwwwss", "wssbs", "wss", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb",
        "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wsb", "wssbb", "wssbb", "wssbb", "wssbb",
        "wssbb"
    )
}

// Leipzig — City-Hochhaus
internal object LeipzigArt {
    val rows = listOf(
        "w", "ws", "ws", "wss", "wsss", "wssbs", "wssbsb", "wssbssb", "wssbsbssb", "wssbsbssbb",
        "wsbbssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsssssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsbbssbsbb",
        "wsssssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsssssbsbb", "wsbbssbsbb", "wsbbssbsbb",
        "wsbbssbsbb", "wsssssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsbbssbsbb", "wsssssbsbb", "wsbbssbsbb",
        "wsbbssbsbb", "wsbbssbsbb", "wsssssbsbb", "wssbsbbbbs", "wssbsbbbbs", "wssbsbbbbs", "wssbsbbbbs"
    )
}

// Dortmund — Dortmunder U
internal object DortmundArt {
    val rows = listOf(
        "....ggg..ggg", "....ggb..ggb", "....ggb..ggb", "....ggb..ggb", "....ggb..ggb", "....ggb..ggb",
        "....ggb..ggb", "....gggbbggg", "....gggggssb", "....gggggbb", "bbbbbbbbb", "wwwwwwwwwwwbb",
        "wbbwbbwbbwbbs", "wbbwbbwbbwbbs", "wwwwwwwwwwwww", "wbbwbbwbbwbbs", "wbbwbbwbbwbbs",
        "bbbbbbbbbbbbb", "wwwwwwwwwwwwwwwwwwwwwwwwwss", "wobwobwobwobwobwobwobwobwss",
        "wobwobwobwobwobwobwobwobwss", "wobwobwobwobwobwobwobwobwss", "wobwobwobwobwobwobwobwobwss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwww", "bbbbbbbbbbbbbbbbbbbbbbbbbbb", "rbrrbrrbrrbrrbrrbrrbrrbrrbr",
        "rbrrbrrbrrbrrbrrbrrbrrbrrbr", "rbrrbrrbrrbrrbrrbrrbrrbrrbr", "rbrrbrrbrrbrrbrrbrrbrrbrrbr",
        "rbrrbrrbrrbrrbrrbrrbrrbrrbr", "rbrrbrrbrrbrrbrrbrrbrrbrrbr"
    )
}

// Essen — Zollverein Shaft XII
internal object EssenArt {
    val rows = listOf(
        "rrrrrrrrrrrrrrrrrrr", "rrbbbr...rbbbrr", "rrbbbr...rbbbrr", "rrrrrrrrrrrrrrrrr", "r...r",
        "r...r", "rrrrrrrrrrrrr", "rr...r...rr", "rrr...r...rrr", "rrrrrrrrrrrrrrrrr",
        "rrr.....b.....rrr", "rrr......b......rrr", "rrr.rrrrrrrrrrrrr.rrr", "rrr..brbrbrbrbrbrb..rrr",
        "rrr...brbrbrbrbrbrb...rrr", "rrr....brbrbrbrbrbrb....rrr", "rrr.....rrrrrrrrrrrrr.....rrr",
        "rrr......rorororororor......rrr", "rrr.......rorororororor.......rrr",
        "rrr........rorororororor........rrr", "rrr.........rrrrrrrrrrrrr.........rrr",
        "rrr..........rrrrrrrrrrrrr..........rrr", "rrr...........rrrrrrrrrrrrr...........rrr",
        "rrr............rrrrrrrrrrrrr............rrr", "rrr.............rrrrrrrrrrrrr.............rrr",
        "rrr..............rrrrrrrrrrrrr..............rrr"
    )
}

// Bremen — Town Hall
internal object BremenArt {
    val rows = listOf(
        "g", "ggg", "ggggg", "gbgbgbg", "ggggggggg", "ttttttttttttttttttttttttt",
        "tttttttttttttgttttttttttttt", "tttttttttttttgggttttttttttttt", "tttgtttttttttgbobgtttttttttgttt",
        "ttgbgbgttttttgggggggttttttgbgbgtt", "ttgbgbgbgtttttgbbgbbgtttttgbgbgbgtt",
        "ttgggggggggtttgggggggggtttgggggggggtt", "bbbgbgbgbgbgbbgbbgbbgbbgbbbgbgbgbgbgbbb",
        "gbbgbgbgbgbggbgbbgbbgbbggbbgbgbgbgbggbb", "gbbgbgbgbgbggbgbbgbbgbbggbbgbgbgbgbggbb",
        "gbbgbbgbbgbbgbgbbgbbgbbggbbgbbgbbgbbgbb", "gbbgbbgbbgbbgbgggggggggggbbgbbgbbgbbgbb",
        "gbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbb", "ggggggggggggggggggggggggggggggggggggggg",
        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "gbgbgbgbgbgbgbgbgbgbgbgbgbgbgbgbgbgbgbgbg",
        "gbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbg", "gbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbgbbbg",
        "gbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbg", "gbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbg",
        "gbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbg", "gbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbgbdbg"
    )
}

// Dresden — Frauenkirche
internal object DresdenArt {
    val rows = listOf(
        "g", "b", "ggg", "gttsb", "bbbbbbb", "gobobbg", "gobobbg", "gobobbg", "ggggggggg", "ggggggggggg",
        "ggggggggggggg", "ggggggggggggggg", "ggggggggggggggssb", "ggggggggggggggssb", "ggbbgggwbwgggbbgb",
        "ggbbgggwbwgggbbgb", "ggbbgggwbwgggbbgb", "gggggggggggggggggss", "gggggggggggggggggggbb",
        "gggggggggggggggggggbb", "ggggggggggggggggggggggg", "gbbwgbbwgbbwgbbwgbbwgbbwg",
        "gbbwgbbwgbbwgbbwgbbwgbbwg", "gbbwgbbwgbbwgbbwgbbwgbbwg", "ggggggggggggggggggggggggggg",
        "wbbgwbbgwbbgwbbgwbbgwbbgwbbgw", "wbbgwbbgwbbgwbbgwbbgwbbgwbbgw", "wbbgwbbgwbbgwbbgwbbgwbbgwbbgw",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwww", "gbbggbbggbbggbbggbbggbbggbbgg", "gbbggbbggbbggbbggbbggbbggbbgg",
        "gbbggbbggbbggbbggbbggbbggbbgg", "gbbggbbggbbggbbggbbggbbggbbgg", "gbbggbbggbbggbbggbbggbbggbbgg"
    )
}

// Hanover — New Town Hall
internal object HanoverArt {
    val rows = listOf(
        "g", "t", "ttt", "ttttt", "ttttttt", "tttttttss", "tttttttttss", "ttwbwbtsssb", "ttwbwbtsssb",
        "ggggggggggg", "gbwbgwgbwbg", "gbwbgwgbwbg", "gbwbgwgbwbg", "g........gbwbgwgbwbg........g",
        "t.......bbbbbbbbbbbbb.......t", "t..rrrrrrrrrrrrrrrrrrrrrrr..t",
        "gtttbrrrrrrrrrrrrrrrrrrrrrrrgtttb", "bbbbbrrrrrrrrrrrrrrrrrrrrrrrbbbbb",
        "bgbobgbbbbbbbbbbbbbbbbbbbbbbbgbobgb", "gbgbobgbbgbbgbbgbbgbbgbbgbbgbbgbobgbg",
        "gbgbobgbbgbbgbbgbbgbbgbbgbbgbbgbobgbg", "ggggggggbgbbgbbgbbgbbgbbgbbgbgggggggg",
        "wgwbwbwgwwwwwwwwwwwwwwwwwwwwwgwbwbwgw", "ggwbwbwgbgbbgbbgbbgbbgbbgbbgbgwbwbwgg",
        "gbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbg", "gbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbg",
        "gbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbgbbg", "ggggggggggggggggggggggggggggggggggggg",
        "wbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbw.", "wbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbw.",
        "wbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbw.", "wbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbw.",
        "wbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbw."
    )
}

// Nuremberg — Imperial Castle
internal object NurembergArt {
    val rows = listOf(
        "b", "bbb", "bbbbb", "bbbbbbb", "bbbbbbbbb", "gboggbg", "gboggbg", "gboggbg", "gggggss",
        "gggggss", "gggggss", "................gggggss...............r",
        ".................gggggss..............rrr", "...r..............gggggss.............rrrrr",
        "...rrr.............gggggss............rrrrrrr",
        "...rrrrr............gggggss...........bbbbbbbbb",
        "..bbbbbbb......rrrrrrrrrrrrrrrrr......gwbwbwgsb",
        "..gbgbgbb....rrrrrrrrrrrrrrrrrrrrr....gwbwbwgsb",
        "..gbgbgbb..rrrrrrrrrrrrrrrrrrrrrrrrr..ggggggssb",
        "..gbgbgbb.bbbbbbbbbbbbbbbbbbbbbbbbbbb.ggggggssb",
        "..gggggss.gbbgbbgbbgbbgbbgbbgbbgbbgbb.ggggggssb",
        "..gggggss.gbbgbbgbbgbbgbbgbbgbbgbbgbb.ggggggssb",
        "..gggggss.gbbgbbgbbgbbgbbgbbgbbgbbgbb.ggggggssb",
        "..gggggss.gbbgbbgbbgbbgbbgbbgbbgbbgbb.ggggggssb",
        "..gggggss.ggggggggggggggggggggggggggg.ggggggssb",
        "..gggggssrwbrwbrwbrwbrwbrwbrwbrwbrwbrwggggggssb",
        "..gggggssrwbrwbrwbrwbrwbrwbrwbrwbrwbrwggggggssb",
        "..gggggssrwbrwbrwbrwbrwbrwbrwbrwbrwbrwggggggssb",
        "..gggggssrwbrwbrwbrwbrwbrwbrwbrwbrwbrwggggggssb",
        "..gggggssrwbrwbrwbrwbrwbrwbrwbrwbrwbrwggggggssb",
        "..gggggssgggggggggggggggggggggggggggggggggggssb"
    )
}

// Duisburg — Tiger and Turtle
internal object DuisburgArt {
    val rows = listOf(
        "wwwwwww", "www...s...www", "ww.....s.....ww", "ww......s......ww", "ww.......s.......ww",
        "ww........s........ww", "wwwwww.ww.........w.........ww.wwwwww",
        "wwbbwwww.........w.........wwwwbbww", "ww..bwww.........w.........wwwb..ww",
        "b.....bww........w........wwb.....b", "b.....wwbww......w......wwbww.....b",
        "b.....ww..bww....w....wwb..ww.....b", "b.....ww....bww..w..wwb....ww.....b",
        "b.......ww....bwwwwwwwb....ww.......b", "b......bww.....b.b.b.....wwb......b",
        "b......b.ww....b.b.b....ww.b......b", "b......b..www..b.b.b..www..b......b",
        "b......b.....wwbwbwbww.....b......b", "b......b.......b.b.b.......b......b",
        "b......b.......b.b.b.......b......b", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    )
}

// Bochum — Mining Museum
internal object BochumArt {
    val rows = listOf(
        "wwwwwwwwwwwwwwwww", "wsbbbswwsbbbsws", "wwwwwwwwwwwwwww", "t...t", "t...t", "ttt...ttt",
        "tt...t...tt", "ttttttttttttt", "tt.....t.....tt", "tt......t......tt", "ttttttttttttttttttt",
        "tt........t........tt", "tt.........t.........tt", "tt..........t..........tt",
        "tt...........t...........tt", "tt............t............tt",
        "rrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrr", "rbrrbrrbrrbrrbrrbrrbrrbrrbrrbrrbrrbrrbrrbr.",
        "rbrrbrrbrrbrrbrrrrrrrrrrrrrrrrrbrrbrrbrrbr.", "rbrrbrrbrrbrrbbrbrbrbrbrbrbrbrrbrrbrrbrrbr.",
        "rrrrrrrrrrrrrrbrbrbrbrbrbrbrbrrrrrrrrrrrrrr", "rbrrbrrbrrbrrbbrbrbrbrbrbrbrbrrbrrbrrbrrbr.",
        "rbrrbrrbrrbrrbbrbrbrbrbrbrbrbrrbrrbrrbrrbr.", "rbrrbrrbrrbrrbrrrrrrrrrrrrrrrrrbrrbrrbrrbr.",
        "rrrrrrrrrrrrrrrrrbbbbbbbbbrrrrrrrrrrrrrrrrr", "rbrrbrrbrrbrrbrrrbbbbbbbbbrrrrrbrrbrrbrrbr.",
        "rbrrbrrbrrbrrbrrrbbbbbbbbbrrrrrbrrbrrbrrbr.", "rbrrbrrbrrbrrbrrrbbbbbbbbbrrrrrbrrbrrbrrbr.",
        "rbrrbrrbrrbrrbrrrbbbbbbbbbrrrrrbrrbrrbrrbr.", "rbrrbrrbrrbrrbrrrbbbbbbbbbrrrrrbrrbrrbrrbr."
    )
}
