package com.sleetweather.app

// San Francisco
internal val goldenGateRows by lazy {
    listOf(
        "grrrrrrrg", "grrrrrrrb", "rrb...rrb", "rgrb...rrbr", "r.grb...rrbr.", "r..grb...rrb.r.",
        "r...grrrrrrrb.r..", "r....rrrrrrrrb..r..", "r..r..rrb...rrb...r..", "r...r..rrb...rrb..r....",
        "rr...r..rrb...rrb...r....", "rr.r...r..rrb...rrb...r......", "rr...r...r..rrb...rrb...r........",
        "rr.r...r...r..rrrrrrrrb...r..........", "rr...r...r...r..rrrrrrrrb...rr...........",
        "rrr.r...r...r...r..rrb...rrb...r.r.............",
        "r...r...r...r...r..rrb...rrb...r.r.............",
        "r...r...r...r...r..rrb...rrb...r..r........rrrs",
        "r...r...r...r...r..rrb...rrb...r..r.......rr.bs",
        "r...r...r...r...r..rrb...rrb...r..rr.....r.r.bs",
        "r...r...r...r...r..rrrrrrrrb...r..r.r...r..rrrs",
        "r...r...r...r...r..rrrrrrrrb...r..r..rrr...r.bs",
        "r...r...r...r...r..rrb...rrb...r..r..r..r..r.bs",
        "r...r...r...r...r..rrb...rrb...r..r..r..r..rrrs",
        "r...r...r...r...r..rrb...rrb...r..r..r..r..r.bs",
        "r...r...r...r...r..rrb...rrb...r..r..r..r..r.bs",
        "ggggggggggggggggggggggggggggggggr..r..r..r..rrrs.",
        "rrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrgggggggggr..r.bs.",
        "bbbbbbbbbbbbbbbbbbbbrrrrrrrrbbbbrrrrrrrrrgggggggg",
        "....................rrb...rrb...bbbbbbbbbrrrrrrrr",
        "....................rrb...rrb............bbbr.bbb",
        "...................rrb...rrb...............r.bs",
        "...................rrb...rrb...............r.bs",
        "...................rrb...rrb...............wwss", "wwwwwwwwwss", "bbbbbbbbbbd"
    )
}

// Chicago — Willis Tower
internal object ChicagoArt {
    val rows = listOf(
        "w", "w", "w.w..", "w.w..", "w.w..", "w.w..", "s.s..", "dddddd.", "wsdbdb.", "wsdbdb.", "dddddd.",
        "wsdbdb.", "wsdbdb.", "wsdbdb.", "wsdbdb.", "wsdbdb.", "..ddddddddddd", "..wsbsbsbbdbb",
        "..wsbsbsbbdbb", "..wsbsbsbbdbb", "..wsbsbsbbdbb", "..wsbsbsbbdbb", "..wsbsbsbbdbb",
        "..wsbsbsbbdbb", "ddddddddddddd", "wsbsbsbsbbdbb", "wsbsbsbsbbdbb", "wsbsbsbsbbdbb",
        "wsbsbsbsbbdbb", "wsbsbsbsbbdbb", "wsbsbsbsbbdbb", "wsbsbsbsbbdbb", "wsbsbsbsbbdbb",
        "wsbsbsbsbbdbb", "wsbsbsbsbbdbb", "ddddddddddddd", "wsbsbsbsbbdbb", "wwwwwwwwwwwwwwwwwww",
        "wwwwwwwwwwwwwwwwwww"
    )
}

// Dallas — Reunion Tower
internal object DallasArt {
    val rows = listOf(
        "r", "wswb*", "wsssssbbb", "w*sss*sbb*b", "wsssssssbbbbb", "wsss*sss*bbb*", "wsssssssssbbbbb",
        "wss*sss*ssb*bbb", "wsssssssssbbbbb", "w*sss*sss*bbb*b", "wwwwwwwwwwsssss", "ws*sss*sbb*bb",
        "wsssssssbbbbb", "ggggggggggg", "swwwwwwwb", "sssbb", "wdwds", "wdwds", "wdwds", "wdwds", "wdwds",
        "wdwds", "wssss", "wdwds", "wdwds", "wdwds", "wdwds", "wdwds", "wssss", "wdwds", "wdwds", "wdwds",
        "wdwds", "wdwds", "wdwds", "wwwwwwwwwssss", "wwwwwwwwwwwssssss"
    )
}

// Houston — Williams Tower
internal object HoustonArt {
    val rows = listOf(
        "*", "*", "wwwss", "wswdb", "wwwwsss", "wsswbbd", "wsswbbd", "wwwwwwsssss", "wsswswdbbdb",
        "wsswswdbbdb", "wsswswdbbdb", "wwwwwwwssssss", "wsswsswbbdbbd", "wsswsswbbdbbd", "wsswsswbbdbbd",
        "wsswsswbbdbbd", "wsswsswbbdbbd", "wwwwwwwwsssssss", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb",
        "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb",
        "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb", "wsswsswwbdbbdbb",
        "wsswsswwbdbbdbb", "wsswsswwsdbbdbb", "wsswswwdwsbbdbb", "wsswwwdddwsbdbb", "wsswwdddddwsdbb",
        "wsswwdddddwsdbb", "wsswwdddddwsdbb", "wsswwdddddwsdbb"
    )
}

// Washington, DC — US Capitol
internal object WashingtonDCArt {
    val rows = listOf(
        "s", "s", "s", "www", "wbw", "ggg", "wwwws", "wwwwsws", "wwswwswwb", "wwswwswwb", "wwwswwswwwb",
        "wwwswwswwwb", "wwwwwwwwwss", "wbwbwbwbwbs", "ggggggggggggggg", "wwwwwwwwwwwss", "wbwbwbwbwbwbs",
        "wbwbwbwbwbwbs", "wbwbwbwbwbwbs", "wbwbwbwbwbwbs", "wwwwwwwwwwwwwss", "wwwwwws",
        "wwws.............wwwwwwwwwws.............wwws",
        "wwwwws.........ggggggggggggggggg.........wwwwws",
        "ggggggggwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwgggggggg",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwws",
        "wbwbwbwwwwbwbwbwwwbwbwbwbwbwbwbwwwbwbwbwwwbwbwbws",
        "wbwbwbwwwwbwbwbwwwbwbwbwbwbwbwbwwwbwbwbwwwbwbwbws",
        "wbwbwbwwwwwwwwwwwwbwbwbwbwbwbwbwwwwwwwwwwwbwbwbws",
        "wbwbwbwwwwbwbwbwwwbwbwbwbwbwbwbwwwbwbwbwwwbwbwbws",
        "wwwwwwwwwwbwbwbwwwwwwwwwwwwwwwwwwwbwbwbwwwwwwwwws",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwws",
        "ssssssssssssssssssswwwwwwwwwwwsssssssssssssssssss"
    )
}

// Philadelphia — One Liberty Place
internal object PhiladelphiaArt {
    val rows = listOf(
        "w", "w", "w", "w", "w", "w", "swb", "swb", "twb", "ttb", "ttwbb", "ttwtsbb", "ttwtttsbb",
        "ttwttttbsbb", "twtttttbbsb", "ttttttwttbbbb", "tttttwtstbbbb", "tttttwtttsbbbbb",
        "ttttwtttttsbbbb", "ttttwttttttbsbbbb", "tttwtttttttbbsbbb", "ttwtttttwttbbbsbb",
        "ttwttttwgstbbbsbb", "ttwtttwgggsbbbsbb", "ttwttwgggggsbbsbb", "ttwtwtttsttbsbsbb",
        "ttwtwtttsttbsbsbb", "ttwtwtststdbsbsbb", "wwwtwtststdbsbsss", "ttwtwtststdbsbsbb",
        "ttwtwtststdbsbsbb", "ttwtwtststdbsbsbb", "ttwtwtststdbsbsbb", "ttwtwtststdbsbsbb",
        "wwwtwtststdbsbsss", "ttwtwtststdbsbsbb", "ttwtwtststdbsbsbb", "ttwtwtststdbsbsbb",
        "ttwtwtststdbsbsbb"
    )
}

// Miami — Freedom Tower
internal object MiamiArt {
    val rows = listOf(
        "g", "t", "t", "ggg", "wwwws", "w.wwbws.s", "ggggggggg", "wwwwwwwss", "wwbwbwbss", "wwbwbwbss",
        "wwwwbwbwbssss", "wwwwwwwwwwwww", "gggggggggss", "gggggggggss", "ggbggbgbgss", "ggbggbgbgss",
        "gggggggggss", "ggbggbgbgss", "ggbggbgbgss", "gggggggggss", "ggbggbgbgss", "ggbggbgbgss",
        "gggggggggss", "ggbggbgbgss", "ggbggbgbgss", "gggggggggss", "wwwwwwwwwwwww",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww", "gggggggggggggggggggggggggggggss",
        "ggggggggggggwwwwwwwggggggggggss", "ggbbggbbggbbwwbbbwwbggbbggbbgss",
        "ggbbggbbggbbwwbbbwwbggbbggbbgss", "ggggggggggggwwbbbwwggggggggggss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwww", "ggggggggggggwwdddwwggggggggggss",
        "ggbbggbbggbbwwdddwwbggbbggbbgss", "ggbbggbbggbbwwdddwwbggbbggbbgss",
        "ggbbggbbggbbwwdddwwbggbbggbbgss"
    )
}

// Atlanta — Bank of America Plaza
internal object AtlantaArt {
    val rows = listOf(
        "g", "g", "*", "g", "*", "ggr", "ggggg", "g.g.r", "g..g..r", "ggggggggg", "g..rgb..r",
        "g..r.g.b..r", "ggggggggggggg", "grrrrrrrrbbbb", "grrrrrrrrbbrb", "grrrrrrrrbbrb",
        "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb",
        "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb",
        "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb",
        "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb", "grrrrddrrbbrb",
        "grrrrddrrbbrb", "wwwwwwwwwwwwwwwww", "wwwwwwwwwwwwwwwww"
    )
}

// Phoenix — Tovrea Castle
internal object PhoenixArt {
    val rows = listOf(
        "g", "g", "g", "tttbb", "ttwttbb", "tttwttbbb", "wwwwwwwww", "wwwwwss", "wwbwbss",
        "w.w.wwbwbss.s.s", "ggggggggggggggg", "wwwwwwwwwwwss", "wwbbwbbwwbbss", "wwbbwbbwwbbss",
        "wwbbwbbwwbbss", "wwwwwwwwwwwss", "w.w.w.wwwwwwwwwwwss.w.s.s", "ggggggwwwwwwwwwwwssgggggg",
        "wwwwwwwwwwwwwwwwwwwwwss", "wwwbbwwwbbwwwbbwwwbbwss", "wwwbbwwwbbwwwbbwwwbbwss",
        "wwwbbwwwbbwwwbbwwwbbwss", "t........wwwwwwwwwwwwwwwwwwwwwss.........",
        "tb.w.w.w.wwwwwwwwwwwwwwwwwwwwwss.w.s.s...", "tb.ggggggwwwwwwwwwwwwwwwwwwwwwssgggggg...",
        "t.tb..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss......", "t.tb..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss...t..",
        "t.tb.bwwwbbwwwbbwwwbbwwwbbwwwbbwwbbwwss...tb.", "tttb.bwwwbbwwwbbwwwbbwwwbbwwwbbwwbbwwss...tb.",
        ".tbbbwwwbbwwwbbwwwbbwwwbbwwwbbwwbbwwss.t.tb", ".tb..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss.t.tb",
        "...tb..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss.t.tb.b",
        "...tb..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss.tttb.b",
        "...tbggggggggggggggggggggggggggggggsssssssstbbb",
        "ggtbggggggggggggggggggggggggggggggggsssssstbs",
        "ggggggggggggggggggggggggggggggggggggggggsssssssss"
    )
}

// Boston — Prudential Tower
internal object BostonArt {
    val rows = listOf(
        "r", "w", "w", "w", "w..w...", "sssssbbbb", "sssssbbbb", "wwwwwwwwwssssss", "wwwwwwwwwssssss",
        "ddddddddddddd", "ddddddddddddd", "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss",
        "wbwbwbwbsbsbs", "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss", "wbwbwbwbsbsbs",
        "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss",
        "bbbbbbbbbbbbb", "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss", "wbwbwbwbsbsbs",
        "wwwwwwwwsssss", "wbwbwbwbsbsbs", "wwwwwwwwsssss", "wbwbwbwbsbsbs",
        "ggggggggswwwwwwwwsssss.........", ".ggggggggswbwbwbwbsbsbsggggggggss",
        ".gbgbgbggswwwwwwwwsssssggggggggss", ".gbgbgbggsbbbbbbbbbbbbbgbgbgbggss",
        ".ggggggggsbbbbbbbbbbbbbgbgbgbggss", ".ggggggggsbbbbbbbbbbbbbggggggggss"
    )
}

// Riverside — Mission Inn
internal object RiversideArt {
    val rows = listOf(
        "g", "w", "www", "rrrbb", "rrrrrbb", "rrgrrrbbb", "rrgrrrbbb", "rrrgrrrbbbb", "wrrrgrrrbbbbw",
        "wrrrgrrrbbbbw", "w....w....w.ggggggggggggggg............",
        "w....w....w..wwwwwwwwwwwss.............", "www..www..www.wwbbwbbwbbwss..rrrrrrrrrr..",
        "rrr..rrr..rrr.wwbbwbbwbbwss...ggs..ggs...", "rrr..rrr..rrr.wwbbwbbwbbwss...ggg..ggg...",
        "rrrssrrrssrrrswwwwwwwwwwwsssssgggssgggsss", ".rrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrbbbbbbbbbbbbb",
        "rrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrrbbbbbbbbbbbbb", "gggggggggggggggggggggggggggggggggggggggggss",
        "gggbggggbggggbggggbggggbggggbggggbggggbggss", "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss", "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww", "gggdggggdggggdggggdggggdggggdggggdggggdggss",
        "ggdddggdddggdddggdddggdddggdddggdddggdddgss", "ggdddggdddggdddggdddggdddggdddggdddggdddgss",
        "ggdddggdddggdddggdddggdddggdddggdddggdddgss", "ggdddggdddggdddggdddggdddggdddggdddggdddgss",
        "gwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss", "gggbggggbggggbggggbggggbggggbggggbggggbggss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss", "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss",
        "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss", "ggbbbggbbbggbbbggbbbggbbbggbbbggbbbggbbbgss",
        "gggggggggggggggggggggggggggggggggggggggggss"
    )
}

// Detroit — Renaissance Center
internal object DetroitArt {
    val rows = listOf(
        "w", "wwsssbb", "swwsssbbb", "ddddddddd", "ddddddddd", "ggggggggg", "swssbsbbb", "swssbsbbb",
        "swssbsbbb", "ws.swssbsbbbws.", "ws.swssbsbbbws.", "sssssssssssswssbsbbbsssssssssss",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "bbsbsbbdwsdswssbsbbbwssbsbbdddd", "bbsbsbbdwsdswssbsbbbwssbsbbdddd",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss",
        "wwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbwbbss", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss"
    )
}

// Seattle — Space Needle
internal object SeattleArt {
    val rows = listOf(
        "r", "w", "w", "wwwwwww", "bbbbbbbbb", "wwwwwwwwwwwwsssss", "ggggggggggggggggggggg",
        "bbbbbbbbbbbbbbbbbbb", "sssssssssss", "ww..b..wb", "ww.b.wb", "ww.s.wb", "ww.b.wb", "wwbwb",
        "wwswb", "wwbwb", "wwbwb", "wwswb", "wwbwb", "wwbwb", "wwswb", "wwbwb", "wwbwb", "wwswb", "wwbwb",
        "wwbwb", "ww.s.wb", "ww.b.wb", "ww.b.wb", "ww.s.wb", "ggggggggggg", "wwwwwwsss", "ww..s..wb",
        "ww..b..wb", "ww...b...wb", "ww...s...wb", "ww...b...wb", "ww....b....wb", "wwwwwwwwwwwwwwwww"
    )
}

// Minneapolis — IDS Center
internal object MinneapolisArt {
    val rows = listOf(
        "r", "w", "w", "w....w.....", "w....w.....", "w....w.....", "w....w.....", "w....s.....",
        "wwwwwwwwwwwwwbbsbbb", "wdddddddddddddddddd", "wdddddddddddddddddd", "wdddddddddddddddddd",
        "wsswsssssssssbbsbbb", "wsswsssssssssbbsbbb", "wbbwbbbbbbbbsddsddd", "wsswsssssssssbbsbbb",
        "wsswsssssssssbbsbbb", "wsswsssssssssbbsbbb", "wbbwbbbbbbbbsddsddd", "wsswsssssssssbbsbbb",
        "wsswsssssssssbbsbbb", "wsswsssssssssbbsbbb", "wbbwbbbbbbbbsddsddd", "wsswsssssssssbbsbbb",
        "wsswsssssssssbbsbbb", "wsswsssssssssbbsbbb", "wbbwbbbbbbbbsddsddd", "wsswsssssssssbbsbbb",
        "wsswsssssssssbbsbbb", "wsswsssssssssbbsbbb", "wwwwwssbbwbbbbbbbbsddsddd......",
        "wwwwwsssswsssssssssbbsbbb......", "wbwbwsssswsssssssssbbsbbb......",
        "wbwbwsssswsssssssssbbsbbb......", "wwwwwssbbwbbbbbbbbsddsddd......",
        "wbwbwsssswsssssssssbbsbbb......", "wbwbwsssswsssssssssbbsbbb......",
        "wwwwwsssswsssssssssbbsbbb......", "wwwwwsssswsssssssssbbsbbb......"
    )
}

// San Diego — California Tower
internal object SanDiegoArt {
    val rows = listOf(
        "g", "t", "ttt", "wws", "wbs", "ggggggg", "wwwwwss", "wwbbbss", "wwbbbss",
        "g.........gwwbbbsss..........", "g........ggggggggggg.........", "g.........wwwwwwwss..........",
        "ttttgbb......wwbbwbbss.............", "ttgttgbbb.....wwbbwbbss..............",
        "tttgttgbbbb....wwbbwbbss...............", "ttttgttgtbbbb...wwbbwbbss................",
        "ttttgttgtbbbb.ggggggggggggg..............", "ttttgttgtbbbb..wwwwwwwwwss...............",
        "ggggggggggggggg.wwwwwwwwwss................", "wwwwwwwwwwwss..wwwwwwwwwss...............",
        "wwbwwbwwbwwss..wwwwwwwwwss...............", "wwbwwbwwbwwss..wwwwwwwwwss...............",
        "wwbwwwwwsswss..wwwwwwwwwss...............", "wwwwgggggwsss..wwwwwwwwwss...............",
        "wwwwgggggwwss..wwwwbbwwwss...............", "wwwgggggggwss..wwwwbbwwwss...............",
        "wwwwwggbbbggwwwwwwwwwbbwwwss.................", "wwwwwggbbbggwwwwwwwwwwwwwwss.................",
        "wwwwwgwbbbwgwwwwwwwwwwwwwwss.................", "wwwwwggbbbggwwwwwwwwwwwwwwsrrrrrrrrrrrrrrrrrr",
        "wwwwwgggggggwwwwwwwwwbbwwwsswwwwwwwwwwwwwwss.", "wwwwwwwwwwwwwwwwwwwwwbbwwwsswwwwwwwwwwwwwwss.",
        "wwwwwgggdgggwwwwwwwwwbbwwwsswwwwwwwwwwwwwwss.", "wwwwwggdddggwwwwwwwwwwwwwwsswwbbwwbbwwbbwwss.",
        "wwwwwggdddggwwwwwwwwwwwwwwsswwbbwwbbwwbbwwss.", "wwwwwggdddggwwwwwwwwwwwwwwsswwbbwwbbwwbbwwss.",
        "wwwwwggdddggwwwwwwwwwwwwwwsswwbbwwbbwwbbwwss.", "wwwwwggdddggwwwwwwwwwwwwwwsswwbbwwbbwwbbwwss."
    )
}

// Tampa — Florida Aquarium
internal object TampaArt {
    val rows = listOf(
        "wwwwwwwww", "wwwwwwwwwwwwwww", "............wwtwwtwttwttwtwwbww.........ttt",
        "............wttwttwtttwtttwttwbbw.......ttttt",
        "............wttwtttwtttwttttwtbwbbw.....tt.t.tt",
        "...........wtttwtttwtttwttttwtbbwbbw....t..t..b",
        "ttt......wssswssswsssswsssswssswsssw......g..",
        "ttttt.....wtttwtttwttttwtttttwbbbwbbbw.....g...",
        "tt.t.tt...wtttwttttwttttwtttttwbbbwbbbw.....g....",
        "t..t..b...wtttwttttwttttwtttttwbbbbwbbbw....g....",
        "g.....wttttwtttwtttttwtttttwbbbbwbbbw....g.", "g.....sssswsssswssssswsssssswssswssssw...g.",
        "..g.....wtttwttttwtttttwttttsssssssssssssssgsss",
        ".g....wttttwttttwtttttwtttttwwwwwwwwwwwwwwgss", ".g....wttttwttttwtttttwtttttwwwwwwwwwwwwwwgss",
        ".g....wttttwttttwtttttwtttttwwbbbbbbbbbbbwgss", ".g....ssssswsssswssssswssssswwbbbbbttttbbwgss",
        ".g....wttttwttttwtttttwtttttwwbbtttbtttbbwgss", ".g....wttttwttttwtttttwtttttwwbtbbbbbbbtbwgss",
        ".g....wttttwttttwtttttwtttttwwbbbbbbbbbbbwgss", ".g....wtttwttttwttttttwtttttwwwwwwwwwwwwwwgss",
        ".g.wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwgss", ".g.wwwwwwwwwwwwwwwwwwwwwwwwwwwwddddddddwwwgss",
        ".g.wwbbwbbwbbwbbwbbwbbwbbwwwwwwddddddddwwwgss", ".g.wwbbwbbwbbwbbwbbwbbwbbwwwwwwddddddddwwwgss",
        ".g.wwwwwwwwwwwwwwwwwwwwwwwwwwwwddddddddwwwgss"
    )
}

// Denver — Union Station
internal object DenverArt {
    val rows = listOf(
        "g", "rrrrrrr", "rrrbrrrrrrrbrrr", "r.rrrb...b...brrr.r", "rrb...b.wwwww.b...brr",
        "rr.b...b.wwdww.b...b.rr", "br..b...b.wwddw.b...b..rb", "ww.b...b...b.wwwww.b...b...b.ww",
        "ww.b...b...b.wwwww.b...b...b.ww", "wwwwwwwwwwwwgggggggwwwwwwwwwwww",
        "ggggggggggggggggggggggggggggggg", "wwwwwwwwwwwwwwwwwwwwwwwwwwwss",
        "wwsswwwwwwwwwwwwwwwwwwwwwssss", "wwsswwwwwwwwwwwwwwwwwwwwwssss", "wwsswwwwwwwwwwwwwwwwwwwwwssss",
        "wwsswwbsbwwwwbsbwwwwbsbwwssss", "wwsswbbsbbwwbbsbbwwbbsbbwssss",
        "wwwwwwwwwwwwsswbbsbbwwbbsbbwwbbsbbwsssswwwwwwwwww",
        "sssssssssswwsswbbsbbwwbbsbbwwbbsbbwssssssssssssss",
        "wwwwwwwwwwwwsswbbsbbwwbbsbbwwbbsbbwsssswwwwwwwwss",
        "wwwwwwwwwwwwsswssssswwssssswwssssswsssswwwwwwwwss",
        "wwbbwwbbwwwwsswbbsbbwwbbsbbwwbbsbbwsssswwbbwwbbss",
        "wwbbwwbbwwwwsswbbsbbwwbbsbbwwbbsbbwsssswwbbwwbbss",
        "wwbbwwbbwwwwsswbbsbbwwbbsbbwwbbsbbwsssswwbbwwbbss",
        "wwwwwwwwwwwwwwwbbsbbwwbbsbbwwbbsbbwwwsswwwwwwwwss",
        "ttttttttttttttttttttttttttttttttttttttttttttttttt",
        "tttttttttttttttttttttttttttttttttttttttbbbbbbbbbb",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwsswwwwwwwwss",
        "wwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwss",
        "wwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwss",
        "wwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwss",
        "wwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwbbbwwss"
    )
}

// St. Louis — Gateway Arch
internal object StLouisArt {
    val rows = listOf(
        "w", "wwwwwwwss", ".wwwwws.ssssswb", "wwww.......sswb", "www...........wbb",
        "www.............wbb", "www...............wbb", "wwww...............wbbb",
        "wws.................wbb", "wws...................wbb", "wws...................wbb",
        "wwws...................wbbb", "wws.....................wbb", "wwws.....................wbbb",
        "wws.......................wbb", "wws.......................wbb",
        "wwws.......................wbbb", "wws.........................wbb",
        "wws.........................wbb", "wwws.........................wbbb",
        "wwws.........................wbbb", "wws...........................wbb",
        "wws...........................wbb", "wwws...........................wbbb",
        "wwws...........................wbbb", "wwws...........................wbbb",
        "wws.............................wbb", "wws.............................wbb",
        "wwws.............................wbbb", "wwws.............................wbbb",
        "wwws.............................wbbb", "wwws.............................wbbb",
        "wws...............................wbb", "wwws...............................wbbb",
        "wwws...............................wbbb", "wwws...............................wbbb"
    )
}

// Baltimore — Bromo Seltzer Tower
internal object BaltimoreArt {
    val rows = listOf(
        "w", "wwwwwws", "wwwws", "wwbws", "r..rwwwwsb..b", "rrrrrrrrrbbbb", "ggggggggggggg",
        "rrrrrrrrbbb", "rrrrwwwrbbb", "rrrwwdwwbbb", "rrwwwdwwwbb", "rrwwwdddwbb", "rrwwwwwwwbb",
        "rrrwwwwwbbb", "rrrrwwwrbbb", "rrrrrrrrbbb", "rdrdrdrdbbb", "ggggggggggg", "rrrrrrrrbbb",
        "rrbrbrbrbbb", "rrbrbrbrbbb", "rrrrrrrrbbb", "rrbrbrbrbbb", "rrbrbrbrbbb", "rrrrrrrrbbb",
        "rrbrbrbrbbb", "rrbrbrbrbbb", "rrrrrrrrbbb", "wwwwwwwwwwwwwwwwwwwwwwwww............",
        "rrrrrrrrrrrrrssssssssbbb.............", "rrrrrrrrrrrrrssssssssbbb.............",
        "rrbrrbrrbrrrrssdssdssdbb.............", "rrbrrbrrbrrrrssdssdssdbb.............",
        "rrrrrrrrrrrrrssssssssbbb.............", "rrbbbrbbbrrrrssdssdssdbb.............",
        "rrbbbrbbbrrrrssdssdssdbb.............", "rrbbbrbbbrrrrssssssssbbb............."
    )
}

// Orlando — The wheel at ICON Park
internal object OrlandoArt {
    val rows = listOf(
        "rrrr*rrrr", "**rr.......rr**", "rr..wgggggggs..rr", "rr.gggw.....sggg.rr",
        "**r..gg..w.....s..gg..r**", "rsgg....w.....s....ggwr", "r.gg.....w.....s.....gg.r",
        "rr.g.s.....w...s.....w.g.rr", "r.g...s....w...s....w...g.r", "**.gg....s...w...s...w....gg.**",
        "r.g......s...w.s...w......g.r", "rrwg.......s..w.s..w.......gsrr",
        "r.gwwww.....s.w.s.w.....ssssg.r", "r.g....www...swwww...sss....g.r",
        "r.g.......wwwwwwwwsss.......g.r", "**.g..........wwgww..........g.**",
        "r.g......sssswwwwwwwww......g.r", "r.g...sss....wwwws....www...g.r",
        "r.gsss......wws.wss......wwwg.r", "rr.g.......wwws.wsss.......g.rr",
        "r.g......w.wws.wss.s......g.r", "**.gg....w..wws.wss..s....gg.**", "r.g...w..wws...wss..s...g.r",
        "rr.g.w...wws...wss...s.g.rr", "r.gg...ww.s...w.ss...gg.r", "rwgg..wws.....wss..ggsr",
        "**r..ggwws.....wssgg..r**", "rr.gggs.....wggg.rr", "rrww.ggggggg.ssrr", "**rr.......rr**",
        "ww.rrrr*rrrr.ss", "ttttttttttttttttttttttttttttttttt", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwss", "wwbbwwbbwwbbwwbbwwbbwwbbwwbbwss",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwss"
    )
}

// Charlotte — Bank of America Corporate Center
internal object CharlotteArt {
    val rows = listOf(
        "*", "*", "*.*.*", "*www*", "*.wwwws.*", "*.wbwds.*", "wwwwwwsss", "*wbwbwbsds*", "*wbwbwbsds*",
        "wwwwwwwssss", "wbwbwwwdsds", "wbwbwwwdsds", "*wbwbwwwdsds*", "*wbwbwwwdsds*", "wwwwwwwwwssss",
        "wbwbwbwbwdsds", "wbwbwbwbwdsds", "wbwbwbwbwdsds", "*wbwbwbwbwdsds*", "*wbwbwbwbwdsds*",
        "wwwwwwwwwwsssss", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds",
        "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds",
        "wbwbwbwwwbsdsds", "wbwbwbwwwbsdsds", "wwwwwwwwwwwwwwwwwwwww", "gggggggggggggggggggss",
        "gggggggggggggggggggss", "ggbbgbbgbbgbbgbbgbbss", "ggbbgbbgbbgbbgbbgbbss",
        "ggbbgbbgbbgbbgbbgbbss"
    )
}

// San Antonio — Tower of the Americas
internal object SanAntonioArt {
    val rows = listOf(
        "r", "w", "w", "w", "w", "sssss", "wwwwwwwssss", "bbbbbbbbbbbbb", "wwwwwwwwwwwssss",
        "ddddddddddddddd", "ggggggggggggggg", "sssssssssbbbb", "sssssssbbbb", "ssssssbbb", "wswsb",
        "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb",
        "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "wswsb", "tttttttttttt.wswsb.............",
        "wwwwwwwwwss.wswsb............", "wwwwwwwwwss.wswsb.gggggggss..", "wwbbwbbwbbs.wswsb.gggggggss..",
        "wwbbwbbwbbs.wswsb.gbbgbbgss..", "wwwwwwwwwss.wswsb.gggggggss.."
    )
}

// Portland — Tilikum Crossing
internal object PortlandArt {
    val rows = listOf(
        "g", "ws.", "ws.", "..wswws", ".wwswws", ".wwssws", "wswssws", "w.sws.ws.", "w.s.wswwsw.",
        "w.s.wwswwsw..", "..............ws.w.wssws.w............wss",
        ".............w.s.wswsswss.w...........wss", "............w.s.w.sws.ws.sw...........w.s",
        "...........w.s.w.s.wswws.s.w..........w.s", "..........w.s.w..s.wswwsw.s.w........swws",
        "..........w..s.w.s.wwswwsw.s.w........swwss", "..........w.s.w.s..wwswws.w.s.w......s.wwss",
        ".........w.s.w..s..wws.ws.w.s..w.....s.w.ss", ".........w.s..w.s..w.ws.wss.w.s.w....s..w.s.s",
        "........w.s..w..s..w.ws.wss.w..s.w...s.ww.s.s", ".......w..s.w..s..w..ws.ws.s.w.s.w..s..ww.s.s",
        "........w.s..w..s..w..ws.ws.s.w..s.w.s..ww.sw.s",
        ".......w.s..w..s...w..wswwswwwwwwwwww..w.w.sw.s",
        "......w.s..w..s..wwwwwwwwwwbbbbbbbbbbwwwwwwww.s",
        "......w..s.w...wwwbbbbbbbbbb..........bbbbwwsw..s",
        ".....w..s..wwwwbbb.....ws.ws..............wbsbwww",
        ".....w.s.wwwbbb........ws.ws..............w.s.bbb", "w.swwbbb...........ws.ws..............w.s",
        "w.wwbb..............ws.ws..............w.s.", "wwwbb................ws.ws..............w.s..",
        "wwbb..................ws.ws..............w.s...",
        "wbb....................sssss..............w.s....",
        "b.....................wwwwwss............wwwww...",
        ".................wwwwwwwssss..........wwwww", "................wwwwwwwwwssss.........wwwww"
    )
}
