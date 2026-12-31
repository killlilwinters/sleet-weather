package com.sleetweather.app.wear

import com.sleetweather.core.designsystem.pixelTinyIconGrid
/**
 * Clothes for the card "What to Wear" as string grids, in the style of `PixelWeatherIcons`: no outlines,
 * two to four tones each, light from the top left. Approved artwork: correct it in place, never redraw it.
 *
 * The first nine colors are those of the weather icons. The others are three steps each of coral and teal,
 * the deep blue of the wave badge and a shade for yellow.
 */
internal object GarmentIcons {
    val Palette: Map<Char, Int> = mapOf(
        'W' to 0xFFF6FAFF, 'L' to 0xFFD2DFEC, 'M' to 0xFF93A8BD, 'D' to 0xFF566B7F, 'S' to 0xFF2C3B4A,
        'B' to 0xFF64CBFF, 'C' to 0xFFBDEEFF, 'N' to 0xFF2688DA,
        'Y' to 0xFFFFDE6B, 'O' to 0xFFF2AA4C, 'K' to 0xFFC27A33,
        'Q' to 0xFFFF9E8A, 'R' to 0xFFF0705F, 'P' to 0xFFB9434A,
        'J' to 0xFF9DEBD3, 'G' to 0xFF4FC7A8, 'H' to 0xFF2C8C7C
    ).mapValues { it.value.toInt() }

    private fun grid(vararg rows: String): List<String> = rows.toList()

    val TankTop = grid(
        "..JGH....JGH..",
        "..JGH....JGH..",
        "..JGH....JGH..",
        "..JGGH..HGGH..",
        "..JGGH..HGGH..",
        "..JGGGHHGGGH..",
        ".JGGGGGGGGGGH.",
        "JGGGGGGGGGGGGH",
        "JGGGGGGGGGGGGH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGGHH",
        "JGGGGGGGGGGHHH",
        "JGGGGGGGGGHHHH",
        "HHHHHHHHHHHHHH",
        "JGGGGGGGGGGHHH"
    )

    val TShirt = grid(
        ".......LMMMMMML.......",
        ".....WWWLMMMMLWWL.....",
        "...WWWWWWLLLLWWWWWL...",
        "..WWWWWWWWWWWWWWWWWL..",
        ".WWWWWWWWWWWWWWWWWWLL.",
        "WWWWWWWWWWWWWWWWWWWWLL",
        "WWWWWWWWWWWWWWWWWLWLLL",
        "LWWWWMWWWWWWWWWWWMLLLM",
        ".LWWMWWWWWWWWWWWLLMLM.",
        "..LM.WWWWWWWWWWWLL.M..",
        ".....WWWWWWWWWWWLL....",
        ".....WWWWWWWWWWWLL....",
        ".....WWWWWWWWWWWLL....",
        ".....WWWWWWWWWWWLL....",
        ".....WWWWWWWWWWLLL....",
        ".....WWWWWWWWWLLLL....",
        ".....LLLLLLLLLLLLM....",
        ".....MMMMMMMMMMMM....."
    )

    val LongSleeves = grid(
        ".......LMMMMMML.......",
        "......WWLMMMMLWW......",
        "....WWWWWLLLLWWWWL....",
        "...WWWWWWWWWWWWWWWL...",
        "..WNNNNNNNNNNNNNNNNL..",
        "..WWWWWWWWWWWWWWWWWL..",
        "..WWWMWWWWWWWWWWMWLL..",
        ".WNNNMNNNNNNNNNNMNNNL.",
        ".WWWLMWWWWWWWWWWMWWLL.",
        ".WWWLMWWWWWWWWWWMWWLL.",
        ".NNNL.NNNNNNNNNN.NNNL.",
        ".WWWL.WWWWWWWWWL.WWLL.",
        "WWWL..WWWWWWWWWL..WWLL",
        "NNNL..NNNNNNNNNN..NNNL",
        "WWWL..WWWWWWWWWL..WWLL",
        "WWWL..WWWWWWWWWL..WWLL",
        "NNNL..NNNNNNNNNN..NNNL",
        "WWL...WWWWWWWWLL...WWL",
        "MMM...WWWWWWWLLL...MMM",
        "......MMMMMMMMMM......"
    )

    val Hoodie = grid(
        "........MMMMMD........",
        "......MMMMMMMMDD......",
        ".....MMMDSSSSDMDD.....",
        ".....MMDSSSSSSDMD.....",
        ".....MMDSLLLLSDMD.....",
        "....MMMMDLLLLDMMDD....",
        "...MMMMMMDWWDMMMMDD...",
        "..MMMMMMMDWWDMMMMMDD..",
        "..MMMMMMMDWWDMMMMMMD..",
        ".MMMMMMMMDWWWDMMMMMDD.",
        ".MMMDMMMWDWWWDWMMDMMD.",
        ".MMMDMMMWDWWWDWMMDMMD.",
        ".MMDMMMMWDWWWDWMMMDMD.",
        "MMMDMMMMMDWWWWDMMMDMMD",
        "MMMDMMMMMDWWWWDMMMDMMD",
        "MMMDMDDDMDWWWWDDDDDMMD",
        "MMMDMDMMDDWWWWDDMMDMMD",
        "DDD.MDMMMDWWWWDMMMD.DD",
        "MMD.DDDDDDWWWWDDDDD.MM",
        "....MDMDMDLLLLDMDMD..."
    )

    val Sweater = grid(
        ".......PRRRRRRP.......",
        "......QRPPPPPPRR......",
        "....QQRRRPPPPRRRRR....",
        "...QQRRRRRRRRRRRRRR...",
        "..QQRRRRRRRRRRRRRRRR..",
        "..QRRRRRRRRRRRRRRRRP..",
        ".QRRRWWWWWWWWWWWWRRRP.",
        ".QRRPRRRRRRRRRRRRPRRP.",
        ".QRRPRRRWWRRRWWRRPRRP.",
        ".QRRPWRWWWWRWWWWRPRRP.",
        "QRRPQRWWRRWWWRRWWRPRRP",
        "QRRPQRRRRRRWRRRRRRPRRP",
        "QRRPQRRRRRRRRRRRRRPRRP",
        "QRRPQWWWWWWWWWWWWWPRRP",
        "QRRPQRRRRRRRRRRRRRPRRP",
        "WWL.QRRRRRRRRRRRRP.WWL",
        "WLM.QRRRRRRRRRRRRP.WLM",
        "....WLWLWLWLWLWLWL....",
        "....LMLMLMLMLMLMLM...."
    )

    val LightJacket = grid(
        ".......NSSSSSSN.......",
        "......BNSSSSSSNB......",
        "....BBBBNSSSSNBBBN....",
        "...BBNBBBNSSNBBBNNN...",
        "..BBNNNBBBNNBBBNNNNN..",
        "..BNNNNNBBYSBBNNNNNS..",
        ".BNNNNNNNNNSNNNNNNNNS.",
        ".BNNNCCCCCNSCCCCCNNNS.",
        ".BNNSNBBBNYSNBBBNSNNS.",
        ".BNNSNNBNNNSNNBNNSNNS.",
        ".BNNSNNNNNNSNNNNNSNNS.",
        "BNNSBNNNNNYSNNNNNNSNNS",
        "BNNSBNNCNNNSNNNCNNSNNS",
        "BNNSBNNCNNNSNNNCNNSNNS",
        "BNNSBNNNCNYSNNCNNNSNNS",
        "BNNSBNNNCNNSNNCNNNSNNS",
        "CCN.BNNNCNNSNNCNNS.CCN",
        "BNS.SSSSSSSSSSSSSS.BNS",
        "....BNNNNNYSNNNNNS...."
    )

    val Jacket = grid(
        "......GGHHHHHHGG......",
        ".....JGGGHHHHGGGG.....",
        "...JJGHGGGHHGGGHGGG...",
        "..JJGGGHGGWMGGHGGGGG..",
        "..JGGGGGHGWMGHGGGGGH..",
        ".JGGGGGGGHWMHGGGGGGGH.",
        ".JGGGGGGGGWMGGGGGGGGH.",
        ".JGGHGGGGGWMGGGGGHGGH.",
        ".JGGHGGGGGWMGGGGGHGGH.",
        ".JGGHJGGGGWMGHHHGHGGH.",
        "JGGHJGGGGGWMGGGGGGHGGH",
        "JGGHJGGGGGWMGGGGGGHGGH",
        "JGGHJGGGGGWMGGGGGGHGGH",
        "JGGHJGHGGGWMGGGHGGHGGH",
        "JGGHJGHGGGWMGGGHGGHGGH",
        "HHH.JGHGGGWMGGGHGH.HHH",
        "GGH.JGGGGGWMGGGGGH.GGH",
        "....HHHHHHWMHHHHHH....",
        "....GHGHGHWMHGHGHH...."
    )

    val RainJacket = grid(
        "........YYYYYO........",
        "......YYYYYYYYOO......",
        ".....YYYOKKKKOYOO.....",
        ".....YYOKKKKKKOYO.....",
        ".....YYOKKKKKKOYO.....",
        "....YYYYOKKKKOYYOO....",
        "...YYYYYYOKKOYYYYOO...",
        "..YYYYYYYYOOYYYYYYOO..",
        "..YYYYYYYYOYYYYYYYYO..",
        ".YYYYYYYYYOYYYYYYYYOO.",
        ".YYYOYYYYYOWYYYYYOYYO.",
        ".YYYOYYYYYOYYYYYYOYYO.",
        ".YYOYYYYYYOYYYYYYYOYO.",
        "YYYOYYYYYYOWYYYYYYOYYO",
        "YYYOYYYYYYOYYYYYYYOYYO",
        "YYYOYOOOOYOYOOOOYOOYYO",
        "YYYOYYYYYYOWYYYYYOOYYO",
        "OOO.YYYYYYOYYYYYYO.OOO",
        "....YYYYYYOYYYYYYO....",
        "....YYYYYYOYYYYYOO....",
        "....OOOOOOOOOOOOOO...."
    )

    val WinterCoat = grid(
        "........LWWWWL........",
        "......LWWWWWWWWL......",
        ".....WWWLSSSSLWWL.....",
        ".....WWLSSSSSSLWL.....",
        ".....WWLSSSSSSLWL.....",
        "....CWWWLSSSSLWWLB....",
        "...CBBWWWLSSLWWLBBB...",
        "..CBBBBWWWLLWWLBBBBB..",
        ".CBBBBBBBWWWLBBBBBBBN.",
        ".CBBBBBBBBNCBBBBBBBBN.",
        ".CBBBNNNNNNCNNNNNBBBN.",
        ".NNNNBCCCCBNCCCBBNNNN.",
        "CBBBNBBBBBBNBBBBBNBBBN",
        "CBBBNBBBBBBNBBBBBNBBBN",
        "CBBBNNNNNNNCNNNNNNBBBN",
        "NNNNBCCCCBBNCCCBBBNNNN",
        "CBBNBBBBBBBNBBBBBBNBBN",
        "CBBNBBBBBBBNBBBBBBNBBN",
        "WWL.NNNNNNNCNNNNNN.WWL",
        "....BCCCCBBNCCCBBN....",
        "....BBBBBBBNBBBBBN....",
        "....BBBBBBBNBBBBBN....",
        "....NNNNNNNNNNNNNN...."
    )

    val Parka = grid(
        "........LWWWWL........",
        "......LWWWWWWWWL......",
        ".....WWWLSSSSLWWL.....",
        ".....WWLSSSSSSLWL.....",
        ".....WWLSSSSSSLWL.....",
        "....OWWWLSSSSLWWLK....",
        "...OKKWWWLSSLWWLKKK...",
        "..OKKKKWWWLLWWLKKKKP..",
        ".OKKKKKKWWWWLKKKKKKKP.",
        ".OKKKKKKKKPOKKKKKKKKP.",
        ".OKKKPKKKKPYKKKKPKKKP.",
        ".OKKKPKKKKPOKKKKPKKKP.",
        "OKKKPOKKKKPOKKKKKPKKKP",
        "OKKKPOKKKKPYKKKKKPKKKP",
        "OKKKPSSSSSSSSSSSSPKKKP",
        "OKKKPOKKKKPOKKKKKPKKKP",
        "OKKKPOPPPKPYKPPPKPKKKP",
        "OKKKPOOOKKPOKOOKKPKKKP",
        "WWWL.OKKKKPOKKKKP.WWWL",
        "LMLM.OKKKKPYKKKKP.LMLM",
        ".....OKKKKPOKKKKP.....",
        ".....OKKKKPOKKKKP.....",
        ".....OKKKKPYKKKKP.....",
        ".....OKKKKPOKKKKP.....",
        ".....OKKKKPOKKKKP.....",
        ".....PPPPPPPPPPPP....."
    )

    val Trousers = grid(
        "..MMMMMMMMMMMM..",
        "..LLLLLLSLLLLM..",
        "..LLLLLLMLLLLM..",
        "..LMMLLLMLLMMM..",
        "..MLLLLLMLLLLM..",
        "..LLLLLLMLLLLM..",
        ".LLLLLLLMLLLLMM.",
        ".LLLLLLLMLLLLMM.",
        ".LLLLLLMMLLLLMM.",
        ".LLLLLLM.LLLLMM.",
        ".LLLLLM..LLLLMM.",
        ".LLLLLM..LLLLMM.",
        ".LLLLLM..LLLLMM.",
        ".LLLLLM..LLLLMM.",
        ".LLLLLM...LLLMM.",
        ".LLLLLM...LLLMM.",
        ".LLLLM....LLLMM.",
        ".LLLLM....LLLMM.",
        ".LLLLM....LLLMM.",
        ".LLLLM....LLLMM.",
        ".MMMMM....MMMMM.",
        ".LLLLM....LLLMM."
    )

    val WarmPants = grid(
        "..SSSSSSSSSSSSSS..",
        "..MDDDDDSDDDDDDS..",
        "..MDDDDDSDDDDDDS..",
        "..MSSDDDSDDDSSDS..",
        ".MDDDDDDSDDDDDDDS.",
        ".MDDDDDDSDDDDDDDS.",
        ".MDDDDDDSDDDDDDDS.",
        ".MDDDDDDSDDDDDDDS.",
        ".MDDDDDSSDDDDDDDS.",
        ".MMMDDDS.MMMDDDDS.",
        ".SSSSSSS.SSSSSSSS.",
        ".MMDDDDS.MMDDDDDS.",
        ".MDDDDDS.MDDDDDDS.",
        ".SSSSSSS.SSSSSSSS.",
        ".MMDDDS..MMDDDDSS.",
        ".MDDDDS...MDDDDDS.",
        ".MDDDDS...MDDDDDS.",
        ".MDDDDS...MDDDDDS.",
        ".MDDDDS...MDDDDDS.",
        "WWLWWLW..WWLWWLWWL",
        "WWLWWLW..WWLWWLWWL",
        ".MLMMLM..MLMMLMML."
    )

    val Shorts = grid(
        "...OOOOOOOOOOOO...",
        "...YYYYYWWYYYYO...",
        "...YYYYYWWYYYYO...",
        "..YYOYYYWYWYYOYO..",
        "..YOYYYYWYWYYYOO..",
        "..YYYYYYYOYYYYYO..",
        ".YYYYYYYYOYYYYYOO.",
        ".YYYYYYYYOYYYYYOO.",
        ".YYYYYYYOOYYYYYYO.",
        ".YYYYYYYO.YYYYYYO.",
        "YYYYYYYO..YYYYYYOO",
        "YYYYYYYO...YYYYYOO",
        "YYYYYYYO...YYYYYYO",
        "OOOOOOOO...OOOOOOO"
    )

    val Umbrella = grid(
        "...........W............",
        "...........L............",
        ".......QQRRRRRP.........",
        ".....QQRRRRRRRRPPP......",
        "...QQRRRPRRRRPRRRPPP....",
        "..QRRRRPRRRRRRPRRRRPP...",
        ".QRRRRRPRRRRRRPRRRRRPP..",
        ".QRRRRPRRRRRRRRPRRRRRP..",
        "QRRRRRPRRRRRRRRPRRRRRPP.",
        "QRRRRRPRRRRRRRRPRRRRRPP.",
        "QRRRRRPRRRRRRRRPRRRRRPP.",
        "RP..PRP..PRRP..PRP..PRP.",
        "...........L............",
        "...........L............",
        "...........L............",
        "...........L............",
        "...........L............",
        "...........L............",
        "...........L............",
        "...........L...O........",
        "...........O...O........",
        "...........OO.OK........",
        "............OOK........."
    )

    val Beanie = grid(
        ".......WWWW.......",
        "......WWWWWL......",
        "......WWWWLL......",
        ".......LLLL.......",
        ".....QQRRRRRR.....",
        "...QQRRRRRRRRRP...",
        "..QQRRRRRRRRRRRP..",
        "..QRRRRRRRRRRRRP..",
        ".QQRRRRRRRRRRRRPP.",
        ".WLWLWLWLWLWLWLWL.",
        ".QRRRRRRRRRRRRRPP.",
        ".QRRRRRRRRRRRRRPP.",
        "WWLWWLWWLWWLWWLWWL",
        "WWLWWLWWLWWLWWLWWL",
        "WWLWWLWWLWWLWWLWWL",
        ".LMLLMLLMLLMLLMLL."
    )

    val SunHat = grid(
        "........YYYYYYO.........",
        "......YYYYYYYYYYO.......",
        ".....YYYYYYYYYYYOO......",
        ".....YYYYYYYYYYYYO......",
        "....YYYYYYYYYYYYYOO.....",
        "....YYYYYYYYYYYYYOO.....",
        "....RRRRRRRRRRRRRPP.....",
        "....RRRRRRRRRRRRPPP.....",
        "..YYYYOOOOOOOOOOOYYYYO..",
        "YYYYYYYYYYYYYYYYYYYYYYOO",
        "OYYYYYYYYYYYYYYYYYYYYYOO",
        "..OOOYYYYYYYYYYYYYYOOO..",
        "......KKKKKKKKKKKKK....."
    )

    val Sunglasses = grid(
        "OYYYYYYYYYY..YYYYYYYYYYO",
        "OSSSSSSSSSYYYSSSSSSSSSYO",
        ".YSCCSSSSSYYYSCCSSSSSSO.",
        ".YCCSSSSSSO.YCCSSSSSSSO.",
        ".YCSSSSSSDO.YCSSSSSSSDO.",
        ".YSSSSSSDDO.YSSSSSSSDDO.",
        "..YSSSSDDO...YSSSSSDDO..",
        "...OOOOOO.....OOOOOOO..."
    )

    val Gloves = grid(
        "....QQQR.......QRRR.....",
        "...QRRRRR.....QRRRRP....",
        "...QRRRRRP...QRRRRRP....",
        "..QRRRRRRP...QRRRRRRP...",
        "..QRRRRRRP...QRRRRRRP...",
        "..QRRRRRRP...QRRRRRRP...",
        "..QRRRRRRP...QRRRRRRP...",
        "QR.RRRRRRP...QRRRRRR.QR.",
        "QRRPRRRRRP...QRRRRRPQRRP",
        "QRRPRRRRRP...QRRRRRPQRRP",
        ".QRRRRRRRP...QRRRRRRRRP.",
        "..PRRRRRP.....QRRRRRRP..",
        "...RRRRRP.....QRRRRRP...",
        "...WWWWWL.....WWWWWL....",
        "...WLWLWL.....WLWLWL....",
        "...WLWLWL.....WLWLWL....",
        "...LMLMLM.....LMLMLM...."
    )

    val Scarf = grid(
        ".....QQQRRRRRR......",
        "...QQRRRRRRRRRRR....",
        "..QRRRPPPPPPPPRRR...",
        ".QRRPPPPPPPPPPPPRRP.",
        ".QRRPPPPPPPPPPPPRRP.",
        ".QRRRPPPPPPPPPPRRRP.",
        ".QRRRRRPPPPPPQRRRRP.",
        ".QRRRRRRRRRQRRRRRRP.",
        ".PRRRPRRRRQRRRRRRPP.",
        "..PRRRPPPQRRRRRRPP..",
        "...PPRRRRPRRRRPPP...",
        ".....PPPPQRRRRPRR...",
        ".........QRRRRPRRP..",
        "........QRRRRP.RRP..",
        "........WWWWWL.WWL..",
        "........QRRRRP.QRRP.",
        "........WWWWWL.WWWL.",
        ".......QRRRRP..QRRP.",
        ".......QRRRRP..QRRP.",
        ".......WWWWWL..W.WL.",
        ".......Q.RR.P..Q.R..",
        ".......Q.RR.P......."
    )

    val Sandals = grid(
        "..OOOO......OOOO..",
        ".OOOOOK....OOOOOK.",
        "OOOOOOOK..OOOOOOOK",
        "OOOQROOK..OOOQROOK",
        "OOQRRPOK..OOQRRPOK",
        "OQRPQRPK..OQRPQRPK",
        "QRPOOQRP..QRPOOQRP",
        "QROOOOQP..QROOOOQP",
        "RPOOOOKP..RPOOOOKP",
        ".OOOOOK....OOOOOK.",
        ".OOOOOK....OOOOOK.",
        ".OOOOOK....OOOOOK.",
        ".OOOOOK....OOOOOK.",
        ".OOOOKK....OOOOKK.",
        "..KKKK......KKKK.."
    )

    val SnowBoots = grid(
        ".WWWWWWWL.WWWWWWWL.......",
        ".WLWLWLWM.WLWLWLWM.......",
        "..OOKKKK...OOKKKK........",
        "..OKKKWW...OKKKWW........",
        "..OKKKKKK..OKKKKKK.......",
        "..OKKKWWK..OKKKWWK.......",
        "..OKKKKKKK.OKKKKKKKK.....",
        "..OKKKKWWKDOKKKKWWKKKK...",
        ".OOKKKKKKKDOKKKKKKKKKKK..",
        ".OKKKKKKKKDOKKKKKKKKKKK..",
        ".OKKKKKKKKDOKKKKKKKKKKK..",
        ".WWWWWWWWLDWWWWWWWWWWWL..",
        ".MMDMMDMMDDMMDMMDMMDMMD.."
    )

    val RainBoots = grid(
        ".JGGGGGH...JGGGGGH.......",
        ".WWWWWWL...WWWWWWL.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGH...JGGGGGH.......",
        ".JGGGGGGH..JGGGGGGH......",
        ".JGGGGGGGH.JGGGGGGGHH....",
        ".JGGGGGWWGHJGGGGGWWGGH...",
        ".JGGGGGGGGHJGGGGGGGGGH...",
        ".HGGGGGGGGHHGGGGGGGGGH...",
        ".WWWWWWWWLHWWWWWWWWWWL..."
    )

    /** For the head of the card, in one color, and larger where nothing is known. */
    val Hanger: List<String> = pixelTinyIconGrid("hanger")

    // Somebody to dress, for the direction that was not chosen. Anchored to the 22 columns of the tops

    val FigureHead = grid(
        "...LLLLM....",
        ".LLLLLLLMM..",
        ".LLLLLLLLM..",
        "LLLLLLLLLMM.",
        "LLLLLLLLLMM.",
        "LLLLLLLLLMM.",
        "LLLLLLLLLMM.",
        ".LLLLLLLMM..",
        "..LLLLLMM...",
        "....MMMD....",
        "....MMDD...."
    )

    val FigureArms = grid(
        ".LLM..............LLM.",
        ".LLM..............LLM.",
        ".LLM..............LLM.",
        "LLM................LLM",
        "LLM................LLM",
        "LLM................LLM",
        "LLM................LLM",
        ".LM................LM."
    )

    val FigureLegs = grid(
        "..LLLLM.LLLLM.",
        "..LLLLM.LLLLM.",
        "..LLLLM.LLLLM.",
        "..LLLM...LLLM.",
        "..LLLM...LLLM.",
        "..LLLM...LLLM.",
        "..LLLM...LLLM.",
        "..LLLM...LLLM."
    )

    val FigureTrousers = grid(
        "NNNNNNNNNNNNNN",
        "BNNNNNNNNNNNND",
        "BNNNNNNNNNNNND",
        "BNNNNNNNNNNNND",
        "BNNNNNDDNNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND",
        ".BNNNND.BNNNND"
    )

    val FigureShorts = grid(
        "YYYYYYYYYYYYYO",
        "YYYYYYYYYYYYYO",
        "YYYYYYYOYYYYYO",
        "YYYYYYYOYYYYYO",
        "YYYYYYO.YYYYYO",
        "YYYYYYO.YYYYYO",
        "OOOOOOO.OOOOOO"
    )

    val FigureShoes = grid(
        ".WWWWL..WWWWL.",
        "WWWWWL.WWWWWL.",
        "MMMMMM.MMMMMM."
    )

    val FigureBoots = grid(
        ".WWWWL..WWWWL.",
        ".OKKKK..OKKKK.",
        ".OKKKK..OKKKK.",
        "OOKKKK.OOKKKK.",
        "SSSSSS.SSSSSS."
    )

    val FigureRainBoots = grid(
        ".JGGGH..JGGGH.",
        ".JGGGH..JGGGH.",
        ".JGGGH..JGGGH.",
        "JJGGGH.JJGGGH.",
        "WWWWWW.WWWWWW."
    )

    val FigureBeanie = grid(
        ".....WWW......",
        ".....WWL......",
        "...QRRRRRP....",
        "..QRRRRRRRP...",
        ".QRRRRRRRRPP..",
        ".QRRRRRRRRPP..",
        ".WLWLWLWLWLW..",
        ".WLWLWLWLWLW.."
    )

    val FigureSunHat = grid(
        "......YYYYO.......",
        "....YYYYYYYYO.....",
        "...YYYYYYYYYOO....",
        "...RRRRRRRRRPP....",
        "YYYYYYYYYYYYYYYYO.",
        ".OOOOOOOOOOOOOOO.."
    )

    val FigureGlasses = grid(
        "SSSSSSSSSS",
        "SCSSSSCSSS",
        ".SSS..SSS."
    )

    val FigureScarf = grid(
        ".QRRRRRRRRP.",
        ".QRWWRRWWRP.",
        "..PPRRPPPP..",
        ".....QRRP...",
        ".....WWWL...",
        ".....QRRP...",
        ".....QRRP..."
    )

    val FigureMittens = grid(
        "QRR................RRP",
        "QRR................RRP",
        ".RP................RP."
    )
}
