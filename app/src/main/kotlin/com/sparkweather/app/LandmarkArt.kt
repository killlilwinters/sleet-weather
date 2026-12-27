package com.sparkweather.app

import com.sparkweather.app.map.mapBayer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Match the city centre, not the translated name or the position of a particular building. */
internal enum class Landmark(val latitude: Double, val longitude: Double, val radiusKm: Int) {
    TOKYO_TOWER(35.69, 139.69, 18),
    EIFFEL_TOWER(48.86, 2.35, 10),
    ELIZABETH_TOWER(51.51, -0.13, 14),
    EMPIRE_STATE(40.71, -74.01, 16),
    GRIFFITH_OBSERVATORY(34.05, -118.24, 18),
    VARNA_CATHEDRAL(43.21, 27.92, 7),
    SAINT_SOPHIA(50.45, 30.52, 14),
    HALLGRIMSKIRKJA(64.15, -21.94, 8),
    ANNUNCIATION_CATHEDRAL(49.994, 36.230, 12),
    LVIV_TOWN_HALL(49.839, 24.030, 8),
    ODESA_OPERA(46.482, 30.724, 10),
    ROYAL_CASTLE(52.230, 21.012, 12),
    FERNSEHTURM(52.520, 13.405, 14),
    NOTRE_DAME_DE_LA_GARDE(43.297, 5.381, 10),
    SCOTT_MONUMENT(55.953, -3.189, 8),
    GOLDEN_GATE(37.775, -122.419, 8),
    SYDNEY_OPERA_HOUSE(-33.869, 151.209, 13),
    OSAKA_CASTLE(34.694, 135.502, 12),
    ORIENTAL_PEARL(31.230, 121.474, 15),
    CHRIST_THE_REDEEMER(-22.907, -43.173, 11),
    N_SEOUL_TOWER(37.566, 126.978, 12),
    KRAKOW(50.061, 19.937, 10),
    WROCLAW(51.103, 17.03, 9),
    LODZ(51.771, 19.474, 10),
    POZNAN(52.407, 16.93, 9),
    GDANSK(54.352, 18.649, 8),
    BYDGOSZCZ(53.123, 18.008, 7),
    LUBLIN(51.251, 22.57, 7),
    SZCZECIN(53.429, 14.553, 7),
    KATOWICE(50.26, 19.022, 10),
    BIALYSTOK(53.133, 23.164, 7),
    GDYNIA(54.519, 18.532, 7),
    CZESTOCHOWA(50.796, 19.124, 7),
    RADOM(51.403, 21.147, 7),
    TORUN(53.014, 18.598, 7),
    RZESZOW(50.041, 21.999, 7),
    KIELCE(50.87, 20.628, 7),
    OLSZTYN(53.784, 20.493, 7),
    OPOLE(50.671, 17.926, 7),
    ZIELONA_GORA(51.935, 15.506, 7),
    GORZOW_WIELKOPOLSKI(52.734, 15.225, 7),
    HAMBURG(53.551, 9.993, 10),
    MUNICH(48.137, 11.575, 10),
    COLOGNE(50.933, 6.95, 10),
    FRANKFURT_AM_MAIN(50.116, 8.684, 12),
    STUTTGART(48.782, 9.177, 7),
    DUSSELDORF(51.223, 6.779, 10),
    LEIPZIG(51.34, 12.371, 10),
    DORTMUND(51.515, 7.466, 6),
    ESSEN(51.457, 7.012, 6),
    BREMEN(53.076, 8.807, 7),
    DRESDEN(51.051, 13.738, 7),
    HANOVER(52.371, 9.733, 7),
    NUREMBERG(49.454, 11.078, 7),
    DUISBURG(51.432, 6.765, 7),
    BOCHUM(51.482, 7.216, 6),
    LYON(45.749, 4.848, 10),
    TOULOUSE(43.604, 1.444, 7),
    NICE(43.703, 7.266, 7),
    NANTES(47.217, -1.553, 7),
    MONTPELLIER(43.611, 3.876, 7),
    STRASBOURG(48.584, 7.746, 7),
    BORDEAUX(44.841, -0.58, 7),
    LILLE(50.634, 3.055, 7),
    RENNES(48.111, -1.674, 7),
    REIMS(49.265, 4.029, 7),
    DNIPRO(48.467, 35.041, 10),
    DONETSK(48.023, 37.802, 5),
    ZAPORIZHZHIA(47.852, 35.117, 8),
    KRYVYI_RIH(47.906, 33.394, 8),
    SEVASTOPOL(44.608, 33.521, 8),
    MYKOLAIV(46.976, 31.993, 8),
    MARIUPOL(47.095, 37.541, 8),
    LUHANSK(48.568, 39.306, 9),
    VINNYTSIA(49.232, 28.469, 8),
    MAKIIVKA(48.048, 37.926, 4),
    SIMFEROPOL(44.957, 34.111, 8),
    KHERSON(46.637, 32.615, 8),
    POLTAVA(49.589, 34.554, 8),
    CHERNIHIV(51.505, 31.287, 7),
    CHERKASY(49.445, 32.057, 7),
    KHMELNYTSKYI(49.418, 26.979, 7),
    ZHYTOMYR(50.262, 28.679, 7),
    CHERNIVTSI(48.29, 25.932, 8),
    SUMY(50.917, 34.799, 7),
    RIVNE(50.62, 26.237, 7),
    HORLIVKA(48.3, 38.017, 7),
    IVANOFRANKIVSK(48.923, 24.712, 7),
    KAMIANSKE(48.517, 34.606, 7),
    TERNOPIL(49.554, 25.591, 7),
    KROPYVNYTSKYI(48.508, 32.266, 7),
    LUTSK(50.758, 25.35, 7),
    KREMENCHUK(49.063, 33.405, 7),
    BILA_TSERKVA(49.799, 30.116, 7),
    UZHHOROD(48.624, 22.295, 7),
    BELFAST(54.597, -5.925, 8),
    BIRMINGHAM(52.481, -1.9, 10),
    BRISTOL(51.455, -2.597, 9),
    CARDIFF(51.48, -3.18, 8),
    GLASGOW(55.865, -4.258, 9),
    LEEDS(53.796, -1.548, 9),
    LIVERPOOL(53.411, -2.978, 10),
    MANCHESTER(53.481, -2.237, 10),
    NEWCASTLE_UPON_TYNE(54.973, -1.614, 9),
    NOTTINGHAM(52.954, -1.15, 9),
    SHEFFIELD(53.383, -1.466, 8),
    CHICAGO(41.85, -87.65, 12),
    DALLAS(32.783, -96.807, 12),
    HOUSTON(29.763, -95.363, 12),
    WASHINGTON_DC(38.895, -77.036, 8),
    PHILADELPHIA(39.952, -75.164, 11),
    MIAMI(25.774, -80.194, 10),
    ATLANTA(33.749, -84.388, 11),
    PHOENIX(33.448, -112.074, 9),
    BOSTON(42.358, -71.06, 11),
    RIVERSIDE(33.953, -117.396, 8),
    DETROIT(42.331, -83.046, 11),
    SEATTLE(47.606, -122.332, 12),
    MINNEAPOLIS(44.98, -93.264, 11),
    SAN_DIEGO(32.716, -117.165, 9),
    TAMPA(27.948, -82.458, 8),
    DENVER(39.739, -104.985, 9),
    ST_LOUIS(38.627, -90.198, 12),
    BALTIMORE(39.29, -76.612, 10),
    ORLANDO(28.538, -81.379, 9),
    CHARLOTTE(35.227, -80.843, 11),
    SAN_ANTONIO(29.424, -98.494, 10),
    PORTLAND(45.523, -122.676, 10),
    MELBOURNE(-37.814, 144.963, 10),
    BRISBANE(-27.468, 153.028, 10),
    PERTH(-31.952, 115.861, 10),
    ADELAIDE(-34.929, 138.599, 8),
    CANBERRA(-35.283, 149.128, 9),
    HOBART(-42.879, 147.329, 8),
    DARWIN(-12.461, 130.842, 8),
    GOLD_COAST(-28.0, 153.431, 12),
    NEWCASTLE(-32.93, 151.78, 8),
    WOLLONGONG(-34.424, 150.893, 8),
    SUNSHINE_COAST(-26.657, 153.08, 7),
    YOKOHAMA(35.433, 139.65, 9),
    NAGOYA(35.181, 136.906, 10),
    SAPPORO(43.067, 141.35, 9),
    FUKUOKA(33.6, 130.417, 10),
    KOBE(34.691, 135.183, 9),
    KAWASAKI(35.521, 139.717, 0),
    KYOTO(35.021, 135.754, 10),
    SAITAMA(35.908, 139.657, 6),
    HIROSHIMA(34.4, 132.45, 9),
    SENDAI(38.267, 140.867, 10),
    CHIBA(35.6, 140.117, 8),
    KITAKYUSHU(33.852, 130.85, 9),
    SAGAMIHARA(35.572, 139.373, 7),
    NIIGATA(37.923, 139.041, 9),
    HAMAMATSU(34.7, 137.733, 10),
    OKAYAMA(34.65, 133.933, 9),
    SHIZUOKA(34.983, 138.383, 9),
    KUMAMOTO(32.806, 130.692, 9),
    SAKAI(34.582, 135.467, 0),
    BEIJING(39.907, 116.397, 9),
    TIANJIN(39.142, 117.177, 9),
    CHONGQING(29.56, 106.558, 10),
    GUANGZHOU(23.117, 113.25, 12),
    SHENZHEN(22.546, 114.068, 10),
    HARBIN(45.75, 126.65, 8),
    CHANGCHUN(43.88, 125.323, 9),
    SHENYANG(41.792, 123.433, 9),
    DALIAN(38.912, 121.602, 9),
    JINAN(36.668, 116.997, 8),
    QINGDAO(36.065, 120.38, 8),
    NANJING(32.062, 118.778, 11),
    HANGZHOU(30.294, 120.161, 9),
    NINGBO(29.878, 121.549, 8),
    XIAMEN(24.48, 118.082, 9),
    WUHAN(30.583, 114.267, 10),
    CHENGDU(30.667, 104.067, 9),
    XIAN(34.258, 108.929, 9),
    HONG_KONG(22.278, 114.175, 10),
    MACAO(22.201, 113.546, 9),
    SAO_PAULO(-23.547, -46.636, 14),
    BRASILIA(-15.78, -47.93, 10),
    SALVADOR(-12.976, -38.491, 10),
    FORTALEZA(-3.717, -38.543, 9),
    BELO_HORIZONTE(-19.921, -43.938, 10),
    MANAUS(-3.102, -60.025, 9),
    CURITIBA(-25.428, -49.273, 10),
    RECIFE(-8.054, -34.881, 9),
    BELEM(-1.456, -48.504, 10),
    GOIANIA(-16.679, -49.254, 9),
    PORTO_ALEGRE(-30.033, -51.23, 10),
    SAO_LUIS(-2.53, -44.303, 9),
    MACEIO(-9.666, -35.735, 9),
    NATAL(-5.795, -35.209, 10),
    JOAO_PESSOA(-7.115, -34.863, 9),
    TERESINA(-5.089, -42.802, 9),
    CAMPO_GRANDE(-20.443, -54.646, 10),
    CUIABA(-15.596, -56.097, 9),
    FLORIANOPOLIS(-27.597, -48.549, 9),
    RIO_BRANCO(-9.975, -67.81, 9),
    PORTO_VELHO(-8.762, -63.904, 9),
    MACAPA(0.039, -51.066, 9),
    BOA_VISTA(2.82, -60.673, 9),
    PALMAS(-10.167, -48.328, 10),
    ARACAJU(-10.911, -37.072, 9),
    VITORIA(-20.319, -40.338, 9),
    BUSAN(35.102, 129.03, 10),
    INCHEON(37.456, 126.705, 7),
    DAEGU(35.871, 128.601, 10),
    DAEJEON(36.35, 127.385, 9),
    GWANGJU(35.155, 126.916, 9),
    ULSAN(35.539, 129.312, 10),
    SEJONG(36.48, 127.289, 6),
    SUWON(37.278, 127.032, 7),
    CHUNCHEON(37.883, 127.729, 9),
    CHEONGJU(36.637, 127.49, 8),
    JEONJU(35.825, 127.148, 8),
    ANDONG(36.568, 128.73, 9),
    CHANGWON(35.228, 128.681, 9),
    JEJU_CITY(33.51, 126.522, 9),
    HONGSEONG(36.602, 126.661, 8),
    MUAN(34.99, 126.479, 9),
    YONGIN(37.241, 127.178, 6),
    GOYANG(37.656, 126.835, 4),
    HWASEONG(37.207, 126.817, 6);

    companion object {
        // A saved city's coordinates mark its centre, not an arbitrary GPS fix in its suburbs.
        private const val CENTRE_KM = 4

        fun near(lat: Double, lon: Double, current: Boolean): Landmark? {
            var nearest: Landmark? = null
            var bestKm = Double.POSITIVE_INFINITY
            val longitudeScale = cos(Math.toRadians(lat))
            for (place in entries) {
                val limit = if (current) place.radiusKm else CENTRE_KM
                val north = (lat - place.latitude) * 111.2
                if (abs(north) > limit) continue
                val east = (lon - place.longitude) * 111.2 * longitudeScale
                val km = hypot(north, east)
                if (km <= limit && km < bestKm) {
                    nearest = place
                    bestKm = km
                }
            }
            return nearest
        }
    }
}

/** Each row is centred on the spire. Dots leave the sky (or the more distant roofs) showing. */
internal val Landmark.rows: List<String> get() = when (this) {
    Landmark.TOKYO_TOWER -> listOf(
        "*", "r", "w", "w", "r", "r", "w", "w", "r", "rrs", "rrs", "wws", "wws",
        "ggrrs", "rddds", "rrs", "rrs", "w.w", "w.w", "r.r", "rrs", "r.r", "rr.rs",
        "ww.ws", "w.w.w", "wwwwwws", "g*******s", "sddddddds", "rr.r.rs", "r.r.r.s",
        "rr..r..rs", "r.rr.rr.s", "rr.r...r.rs", "rrrrrrrrrrs", "rrrs.....rrrs",
        "rrs.........rrs", "rrs.........rrs", "rrs...........rrs", "rrs.............rrs"
    )
    Landmark.EIFFEL_TOWER -> listOf(
        "*", "b", "b", "gbd", "gdd", "bbb", "b.b", "b.b", "b.b", "bbb", "b.b",
        "b.b", "bb.bd", "b.b.d", "b.b.d", "bb.bd", "b.b.d", "b.b.d", "bb...bd", "b.b.b.d",
        "bb.b.bd", "b.b.b.d", "bb.....bd", "b.b...b.d", "g*g*g*g*g*d", "bdddddddddb",
        "gbd.....bbd", "gbb.......bbd", "bb.b.....b.bd", "gb.b.......b.bd", "bb.b.......b.bd",
        "gbbb.........bbbd", "g*g*g*g*g*g*g*g*g*d", "bbbbbbbbbbbbbbbbbbd", "gbbbdd.......bbbbdd",
        "gbbbd...........bbbbd", "gbbbd.............bbbbd", "gbbbd...............bbbbd", "gbbbd.................bbbbd"
    )
    Landmark.ELIZABETH_TOWER -> listOf(
        "*", "b", "b", "gbs", "t", "tts", "tts", "gttts", "gttts", "gttttts", "bgggggs",
        "bwbwbws", "bbbbbbd", "t.ggg.t", "gttttttts", "gtgttttts", "bgggggggggd", "bgggggggggd",
        "bgbb***bbgd", "bgb**b**bgd", "bg***b***gd", "bg***bbb*gd", "bg*******gd", "bgb*****bgd",
        "bgbb***bbgd", "bgggggggggd", "bdddddddddb", "gwgwgwgbs", "gbgbgbgbs", "gbgbgbgbs",
        "gbgbgbgbs", "gbgbgbgbs", "bgggggggb", "gbgbgbgbs", "gbgbgbgbs", "gbgbgbgbs", "gbgbgbgbs", "gbgbgbgbs"
    )
    Landmark.EMPIRE_STATE -> listOf(
        "*", "s", "s", "w", "s", "s", "w", "w", "wws", "gws", "gws", "gws", "gws", "ggggs",
        "w***s", "g***s", "gwwwwws", "wbsbsbs", "wbsbsbs", "wbsbsbs", "gwwwwwwss", "wbsbsbsds", "wbsbsbsds",
        "wbs*sbsds", "wbsbsbsds", "wbsbsbsds", "wbsbs*sds", "gwwwwwwwsss", "wbsbsbsbsds", "wbsbsbsbsds",
        "wbsbsbsbsds", "wbsbsbsbsds", "wbsbs*sbsds", "gwwwwwwwwwsss", "wbsbsbsbsdsds", "wbsbsbsbsdsds",
        "wbs*sbsbsdsds", "wbsbsbsbsdsds", "wbsbsbsbsdsds"
    )
    Landmark.GRIFFITH_OBSERVATORY -> listOf(
        "ggttttt", "ggtttttttss", "gttttttttssss", "gtttttttttsssss", "gtttstttttsssssss",
        "gtttstttttsssssss", "gtttstttttssssssssd", "gtttstttttssssssssd", "sssssssssssssssssss",
        "wwwwwwwwwwwwwwwwwss", "wggwggwggwggwggwbbs", "wwwwwwwwwwwwwwwwwss",
        "ggttt........wwwwwwwwwwwwwwwwwss........ggttt", "gttttss.......gggggggggggggggggbs.......gttttss",
        "gttttssss......wbbbbbbbbbbbbbbbs......gttttssss", "tttttssss......wwwwwwwwwwwwwwwss......tttttssss",
        "sssssssss......wbswbswbswbswbsbs......sssssssss", "wwwwwwwwwwwwwwwwwbswbswbswbswbsbswwwwwwwwwwwwwwww",
        "wbswbswbswbswbswwbswbswbswbswbsbswwbswbswbswbswbs", "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss",
        "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbd"
    )
    Landmark.SAINT_SOPHIA -> listOf(
        "g", "ggg", "g", "g", "gwg", "gwggb", "ggggb", "bbb", "wws", "wbs", "wws", "gwb",
        "g.......ggwgb.......g", "ggg.....ggwwwgb.....ggg", "g......ggwwwgb......g",
        "gtg....ggwwwggbb....gtg", "gtttb...gggggggbb...gtttb", "ttttb...gggggggbb...ttttb",
        "ttttttb..bbbbbbbbb..ttttttb", "bbbbbbb..wwwwwwwws..bbbbbbb", "wwwwwss..wbwbwbwbs..wwwwwss",
        "g....wbwbwbs..wbwbwbwbs..wbwbwbs....g", "gtg...wbwbwbs..wbwbwbwbs..wbwbwbs...gtg",
        "gtttb..wwwwwss..wwwwwwwws..wwwwwss..gtttb", "ttttttbttttttttttttgggttttttttttttttttttb",
        "ttttttttttttttttttwwwwwtttttttttttttttttt", "bbbbbbbbbbbbbbbbbwwwwwwwbbbbbbbbbbbbbbbbb",
        "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwss", "wbwbwbwwbwbwbwwbbwwoowwbbwwbwbwbwwbwbwbss",
        "wbwbwbwwbwbwbwwbbwwbbwwbbwwbwbwbwwbwbwbss", "wwwwwwwwwwwwwwwwwwwbbwwwwwwwwwwwwwwwwwwss",
        "wwbbwwwbbwwwbbwwwbbddbbwwwbbwwwbbwwwbbws", "wwbbwwwbbwwwbbwwwbbddbbwwwbbwwwbbwwwbbws",
        "wwbbwwwbbwwwbbwwwbbddbbwwwbbwwwbbwwwbbws"
    )
    Landmark.HALLGRIMSKIRKJA -> listOf(
        "w", "www", "w", "w", "wws", "wws", "wwwss", "wwwss", "wwwwwss", "wwwwwss", "wwwwwwwss",
        "wwbwbwbss", "wwbwbwbss", "wwbwbwbss", "wwwwwwwss", "wwwbobwss", "wwwbbbwss", "wwwwwwwss",
        "wswwwwwwwss", "wswwwwwwwss", "wswwwwwwwss", "wswwwwwwwss", "wswswwwwwssws", "wswswwwwwssws",
        "wswswwwwwssws", "wswswswwwsswsws", "wswswswwwsswsws", "wswswswwwwwsswsws", "wswswswwwwwsswsws",
        "wswswswswwwwwsswswsws", "wswswswswwwwwsswswsws", "wswswswswswwwwwsswswswsws",
        "wswswswswswwbbbwwsswswswsws", "wswswswswswswbbbbbwswswswswswsws",
        "wswswswswswswswbbbbbwswswswswswswsws", "wswswswswswswswbdddbwswswswswswswsws",
        "wswswswswswswswbdddbwswswswswswswsws"
    )
    Landmark.VARNA_CATHEDRAL -> listOf(
        "g", "ggg", "g", "g", "gwg", "gwg", "gwg", "bbb", "ggggg", "gwggggb", "gwwgggggb",
        "gwwgggggb", "gwwggggggbb", "gwgggggggbb", "gggggggggbb", "bbbbbbbbbbb", "wwwwwwwwwws", "wbwbwbwbwbs",
        "g......wbwbwbwbwbs......g", "ggg.....wbwbwbwbwbs.....ggg", "g......wbwbwbwbwbs......g",
        "gwg.....wwwwwgwwwws.....gwg", "gwggb....bbbgwwwgbbb....gwggb", "gwwgggb....bgwwwwwgb....gwwgggb",
        "gwwgggb...bgwwwwwwwgb...gwwgggb", "gggggbb..bgwwwbbbwwwgb..gggggbb", "bbbbbbb.bgwwwb***bwwwgb.bbbbbbb",
        "wwwwwwsbgwwwbb***bbwwwgbwwwwwws", "wbwbwbswwwwwwb***bwwwwwswbwbwbs", "wbwbwbswwwwwwwbbbwwwwwwswbwbwbs",
        "wbwbwbswbbwbbwbbbwbbwbbssbwbwbs", "wwwwwwswbbwbbwbdbwbbwbbsswwwwws", "wbbbbbwwwwwwwbdddbwwwwwwwbbbbbs",
        "wbbbbbwwbbbbbbdddbbbbbbwwbbbbbs", "wbbbbbwwbbbbbbdddbbbbbbwwbbbbbs"
    )
    Landmark.ANNUNCIATION_CATHEDRAL -> annunciationCathedralRows
    Landmark.LVIV_TOWN_HALL -> lvivTownHallRows
    Landmark.ODESA_OPERA -> odesaOperaRows
    Landmark.ROYAL_CASTLE -> royalCastleRows
    Landmark.FERNSEHTURM -> fernsehturmRows
    Landmark.NOTRE_DAME_DE_LA_GARDE -> notreDameDeLaGardeRows
    Landmark.SCOTT_MONUMENT -> scottMonumentRows
    Landmark.GOLDEN_GATE -> goldenGateRows
    Landmark.SYDNEY_OPERA_HOUSE -> sydneyOperaHouseRows
    Landmark.OSAKA_CASTLE -> osakaCastleRows
    Landmark.ORIENTAL_PEARL -> orientalPearlRows
    Landmark.CHRIST_THE_REDEEMER -> christTheRedeemerRows
    Landmark.N_SEOUL_TOWER -> nSeoulTowerRows
    Landmark.KRAKOW -> KrakowArt.rows
    Landmark.WROCLAW -> WroclawArt.rows
    Landmark.LODZ -> LodzArt.rows
    Landmark.POZNAN -> PoznanArt.rows
    Landmark.GDANSK -> GdanskArt.rows
    Landmark.BYDGOSZCZ -> BydgoszczArt.rows
    Landmark.LUBLIN -> LublinArt.rows
    Landmark.SZCZECIN -> SzczecinArt.rows
    Landmark.KATOWICE -> KatowiceArt.rows
    Landmark.BIALYSTOK -> BialystokArt.rows
    Landmark.GDYNIA -> GdyniaArt.rows
    Landmark.CZESTOCHOWA -> CzestochowaArt.rows
    Landmark.RADOM -> RadomArt.rows
    Landmark.TORUN -> TorunArt.rows
    Landmark.RZESZOW -> RzeszowArt.rows
    Landmark.KIELCE -> KielceArt.rows
    Landmark.OLSZTYN -> OlsztynArt.rows
    Landmark.OPOLE -> OpoleArt.rows
    Landmark.ZIELONA_GORA -> ZielonaGoraArt.rows
    Landmark.GORZOW_WIELKOPOLSKI -> GorzowWielkopolskiArt.rows
    Landmark.HAMBURG -> HamburgArt.rows
    Landmark.MUNICH -> MunichArt.rows
    Landmark.COLOGNE -> CologneArt.rows
    Landmark.FRANKFURT_AM_MAIN -> FrankfurtamMainArt.rows
    Landmark.STUTTGART -> StuttgartArt.rows
    Landmark.DUSSELDORF -> DusseldorfArt.rows
    Landmark.LEIPZIG -> LeipzigArt.rows
    Landmark.DORTMUND -> DortmundArt.rows
    Landmark.ESSEN -> EssenArt.rows
    Landmark.BREMEN -> BremenArt.rows
    Landmark.DRESDEN -> DresdenArt.rows
    Landmark.HANOVER -> HanoverArt.rows
    Landmark.NUREMBERG -> NurembergArt.rows
    Landmark.DUISBURG -> DuisburgArt.rows
    Landmark.BOCHUM -> BochumArt.rows
    Landmark.LYON -> LyonArt.rows
    Landmark.TOULOUSE -> ToulouseArt.rows
    Landmark.NICE -> NiceArt.rows
    Landmark.NANTES -> NantesArt.rows
    Landmark.MONTPELLIER -> MontpellierArt.rows
    Landmark.STRASBOURG -> StrasbourgArt.rows
    Landmark.BORDEAUX -> BordeauxArt.rows
    Landmark.LILLE -> LilleArt.rows
    Landmark.RENNES -> RennesArt.rows
    Landmark.REIMS -> ReimsArt.rows
    Landmark.DNIPRO -> DniproArt.rows
    Landmark.DONETSK -> DonetskArt.rows
    Landmark.ZAPORIZHZHIA -> ZaporizhzhiaArt.rows
    Landmark.KRYVYI_RIH -> KryvyiRihArt.rows
    Landmark.SEVASTOPOL -> SevastopolArt.rows
    Landmark.MYKOLAIV -> MykolaivArt.rows
    Landmark.MARIUPOL -> MariupolArt.rows
    Landmark.LUHANSK -> LuhanskArt.rows
    Landmark.VINNYTSIA -> VinnytsiaArt.rows
    Landmark.MAKIIVKA -> MakiivkaArt.rows
    Landmark.SIMFEROPOL -> SimferopolArt.rows
    Landmark.KHERSON -> KhersonArt.rows
    Landmark.POLTAVA -> PoltavaArt.rows
    Landmark.CHERNIHIV -> ChernihivArt.rows
    Landmark.CHERKASY -> CherkasyArt.rows
    Landmark.KHMELNYTSKYI -> KhmelnytskyiArt.rows
    Landmark.ZHYTOMYR -> ZhytomyrArt.rows
    Landmark.CHERNIVTSI -> ChernivtsiArt.rows
    Landmark.SUMY -> SumyArt.rows
    Landmark.RIVNE -> RivneArt.rows
    Landmark.HORLIVKA -> HorlivkaArt.rows
    Landmark.IVANOFRANKIVSK -> IvanoFrankivskArt.rows
    Landmark.KAMIANSKE -> KamianskeArt.rows
    Landmark.TERNOPIL -> TernopilArt.rows
    Landmark.KROPYVNYTSKYI -> KropyvnytskyiArt.rows
    Landmark.LUTSK -> LutskArt.rows
    Landmark.KREMENCHUK -> KremenchukArt.rows
    Landmark.BILA_TSERKVA -> BilaTserkvaArt.rows
    Landmark.UZHHOROD -> UzhhorodArt.rows
    Landmark.BELFAST -> BelfastArt.rows
    Landmark.BIRMINGHAM -> BirminghamArt.rows
    Landmark.BRISTOL -> BristolArt.rows
    Landmark.CARDIFF -> CardiffArt.rows
    Landmark.GLASGOW -> GlasgowArt.rows
    Landmark.LEEDS -> LeedsArt.rows
    Landmark.LIVERPOOL -> LiverpoolArt.rows
    Landmark.MANCHESTER -> ManchesterArt.rows
    Landmark.NEWCASTLE_UPON_TYNE -> NewcastleuponTyneArt.rows
    Landmark.NOTTINGHAM -> NottinghamArt.rows
    Landmark.SHEFFIELD -> SheffieldArt.rows
    Landmark.CHICAGO -> ChicagoArt.rows
    Landmark.DALLAS -> DallasArt.rows
    Landmark.HOUSTON -> HoustonArt.rows
    Landmark.WASHINGTON_DC -> WashingtonDCArt.rows
    Landmark.PHILADELPHIA -> PhiladelphiaArt.rows
    Landmark.MIAMI -> MiamiArt.rows
    Landmark.ATLANTA -> AtlantaArt.rows
    Landmark.PHOENIX -> PhoenixArt.rows
    Landmark.BOSTON -> BostonArt.rows
    Landmark.RIVERSIDE -> RiversideArt.rows
    Landmark.DETROIT -> DetroitArt.rows
    Landmark.SEATTLE -> SeattleArt.rows
    Landmark.MINNEAPOLIS -> MinneapolisArt.rows
    Landmark.SAN_DIEGO -> SanDiegoArt.rows
    Landmark.TAMPA -> TampaArt.rows
    Landmark.DENVER -> DenverArt.rows
    Landmark.ST_LOUIS -> StLouisArt.rows
    Landmark.BALTIMORE -> BaltimoreArt.rows
    Landmark.ORLANDO -> OrlandoArt.rows
    Landmark.CHARLOTTE -> CharlotteArt.rows
    Landmark.SAN_ANTONIO -> SanAntonioArt.rows
    Landmark.PORTLAND -> PortlandArt.rows
    Landmark.MELBOURNE -> MelbourneArt.rows
    Landmark.BRISBANE -> BrisbaneArt.rows
    Landmark.PERTH -> PerthArt.rows
    Landmark.ADELAIDE -> AdelaideArt.rows
    Landmark.CANBERRA -> CanberraArt.rows
    Landmark.HOBART -> HobartArt.rows
    Landmark.DARWIN -> DarwinArt.rows
    Landmark.GOLD_COAST -> GoldCoastArt.rows
    Landmark.NEWCASTLE -> NewcastleArt.rows
    Landmark.WOLLONGONG -> WollongongArt.rows
    Landmark.SUNSHINE_COAST -> SunshineCoastArt.rows
    Landmark.YOKOHAMA -> YokohamaArt.rows
    Landmark.NAGOYA -> NagoyaArt.rows
    Landmark.SAPPORO -> SapporoArt.rows
    Landmark.FUKUOKA -> FukuokaArt.rows
    Landmark.KOBE -> KobeArt.rows
    Landmark.KAWASAKI -> KawasakiArt.rows
    Landmark.KYOTO -> KyotoArt.rows
    Landmark.SAITAMA -> SaitamaArt.rows
    Landmark.HIROSHIMA -> HiroshimaArt.rows
    Landmark.SENDAI -> SendaiArt.rows
    Landmark.CHIBA -> ChibaArt.rows
    Landmark.KITAKYUSHU -> KitakyushuArt.rows
    Landmark.SAGAMIHARA -> SagamiharaArt.rows
    Landmark.NIIGATA -> NiigataArt.rows
    Landmark.HAMAMATSU -> HamamatsuArt.rows
    Landmark.OKAYAMA -> OkayamaArt.rows
    Landmark.SHIZUOKA -> ShizuokaArt.rows
    Landmark.KUMAMOTO -> KumamotoArt.rows
    Landmark.SAKAI -> SakaiArt.rows
    Landmark.BEIJING -> BeijingArt.rows
    Landmark.TIANJIN -> TianjinArt.rows
    Landmark.CHONGQING -> ChongqingArt.rows
    Landmark.GUANGZHOU -> GuangzhouArt.rows
    Landmark.SHENZHEN -> ShenzhenArt.rows
    Landmark.HARBIN -> HarbinArt.rows
    Landmark.CHANGCHUN -> ChangchunArt.rows
    Landmark.SHENYANG -> ShenyangArt.rows
    Landmark.DALIAN -> DalianArt.rows
    Landmark.JINAN -> JinanArt.rows
    Landmark.QINGDAO -> QingdaoArt.rows
    Landmark.NANJING -> NanjingArt.rows
    Landmark.HANGZHOU -> HangzhouArt.rows
    Landmark.NINGBO -> NingboArt.rows
    Landmark.XIAMEN -> XiamenArt.rows
    Landmark.WUHAN -> WuhanArt.rows
    Landmark.CHENGDU -> ChengduArt.rows
    Landmark.XIAN -> XianArt.rows
    Landmark.HONG_KONG -> HongKongArt.rows
    Landmark.MACAO -> MacaoArt.rows
    Landmark.SAO_PAULO -> SaoPauloArt.rows
    Landmark.BRASILIA -> BrasiliaArt.rows
    Landmark.SALVADOR -> SalvadorArt.rows
    Landmark.FORTALEZA -> FortalezaArt.rows
    Landmark.BELO_HORIZONTE -> BeloHorizonteArt.rows
    Landmark.MANAUS -> ManausArt.rows
    Landmark.CURITIBA -> CuritibaArt.rows
    Landmark.RECIFE -> RecifeArt.rows
    Landmark.BELEM -> BelemArt.rows
    Landmark.GOIANIA -> GoianiaArt.rows
    Landmark.PORTO_ALEGRE -> PortoAlegreArt.rows
    Landmark.SAO_LUIS -> SaoLuisArt.rows
    Landmark.MACEIO -> MaceioArt.rows
    Landmark.NATAL -> NatalArt.rows
    Landmark.JOAO_PESSOA -> JoaoPessoaArt.rows
    Landmark.TERESINA -> TeresinaArt.rows
    Landmark.CAMPO_GRANDE -> CampoGrandeArt.rows
    Landmark.CUIABA -> CuiabaArt.rows
    Landmark.FLORIANOPOLIS -> FlorianopolisArt.rows
    Landmark.RIO_BRANCO -> RioBrancoArt.rows
    Landmark.PORTO_VELHO -> PortoVelhoArt.rows
    Landmark.MACAPA -> MacapaArt.rows
    Landmark.BOA_VISTA -> BoaVistaArt.rows
    Landmark.PALMAS -> PalmasArt.rows
    Landmark.ARACAJU -> AracajuArt.rows
    Landmark.VITORIA -> VitoriaArt.rows
    Landmark.BUSAN -> BusanArt.rows
    Landmark.INCHEON -> IncheonArt.rows
    Landmark.DAEGU -> DaeguArt.rows
    Landmark.DAEJEON -> DaejeonArt.rows
    Landmark.GWANGJU -> GwangjuArt.rows
    Landmark.ULSAN -> UlsanArt.rows
    Landmark.SEJONG -> SejongArt.rows
    Landmark.SUWON -> SuwonArt.rows
    Landmark.CHUNCHEON -> ChuncheonArt.rows
    Landmark.CHEONGJU -> CheongjuArt.rows
    Landmark.JEONJU -> JeonjuArt.rows
    Landmark.ANDONG -> AndongArt.rows
    Landmark.CHANGWON -> ChangwonArt.rows
    Landmark.JEJU_CITY -> JejuCityArt.rows
    Landmark.HONGSEONG -> HongseongArt.rows
    Landmark.MUAN -> MuanArt.rows
    Landmark.YONGIN -> YonginArt.rows
    Landmark.GOYANG -> GoyangArt.rows
    Landmark.HWASEONG -> HwaseongArt.rows
}

/** Backlit stone, copper and windows. Distant buildings pick up some of the real sky behind them. */
internal enum class LandmarkLight(
    val far: Int, val roof: Int, val shade: Int, val ink: Int, val stone: Int, val gold: Int,
    val copper: Int, val red: Int, val lamp: Int
) {
    DAY(0x643E6995, 0xC8406992.toInt(), 0xEB25496D.toInt(), 0xFF183956.toInt(), 0xFFCEE0E4.toInt(),
        0xFFFFCB73.toInt(), 0xFF4F9897.toInt(), 0xFFF06443.toInt(), 0xFFFFF3CF.toInt()),
    DUSK(0x78695276, 0xD3594569.toInt(), 0xF0363157.toInt(), 0xFF252547.toInt(), 0xFFEAAB8D.toInt(),
        0xFFFFCB6C.toInt(), 0xFF786286.toInt(), 0xFFFF7948.toInt(), 0xFFFFEDA3.toInt()),
    NIGHT(0x9044598A.toInt(), 0xEB253863.toInt(), 0xFF142444.toInt(), 0xFF09132E.toInt(), 0xFF7984AC.toInt(),
        0xFFFFB459.toInt(), 0xFF3B5882.toInt(), 0xFFFF6931.toInt(), 0xFFFFE799.toInt());

    companion object {
        fun at(elevation: Float) = when {
            elevation < -4f -> NIGHT
            elevation < 8f -> DUSK
            else -> DAY
        }
    }
}

/** Let the actual sky come through the haze. Near trees keep their contrast longer than far roofs. */
internal enum class LandmarkWeather {
    CLEAR, FOG, SNOW, RAIN;

    fun through(x: Int, y: Int, color: Int, depth: Int): Int {
        if (this == CLEAR || this == SNOW) return color
        val mist = if (this == FOG) 1f else 0.4f
        val loss = (0.12f + 0.16f * depth + 0.32f * y / LandmarkArt.HEIGHT) * mist
        val steps = (loss * 8 + mapBayer(x, y)).toInt()
        val alpha = (color ushr 24) * (8 - steps) / 8
        return (alpha shl 24) or (color and 0xFFFFFF)
    }
}

/** Leave both ends free for the low sun; the main building stands one third of the way in. */
internal object LandmarkArt {
    const val WIDTH = 144
    const val HEIGHT = 40

    /** Sample relative to the spire, not the left edge: even a one-cell mast must survive at 4×. */
    fun raster(
        skyline: CitySkyline, light: LandmarkLight, width: Int, height: Int,
        weather: LandmarkWeather = LandmarkWeather.CLEAR
    ): IntArray {
        val pivot = if (skyline.onRight) WIDTH * 2 / 3 else WIDTH / 3
        val art = paint(skyline, light, pivot, weather)
        // Fit each side to its own edge so rounding the spire never clips the last tree.
        val column = (pivot.toFloat() * (width - 1) / (WIDTH - 1)).roundToInt()
        val sourceX = IntArray(width) { x ->
            when {
                // The Eiffel Tower's upper lattice is two thin rails with sky between them.
                width < WIDTH && abs(x - column) <= 1 -> pivot + (x - column)
                x <= column -> (x.toFloat() * pivot / column).roundToInt()
                else -> pivot + ((x - column).toFloat() * (WIDTH - 1 - pivot) / (width - 1 - column)).roundToInt()
            }
        }
        return IntArray(width * height) { i ->
            val y = ((i / width + 0.5f) * HEIGHT / height).toInt()
            art[y * WIDTH + sourceX[i % width]]
        }
    }

    private fun paint(skyline: CitySkyline, light: LandmarkLight, centre: Int, weather: LandmarkWeather): IntArray = with(light) {
        val pixels = IntArray(WIDTH * HEIGHT)
        val place = skyline.landmark
        val tall = skyline.highRise
        val backdrop = java.util.Random(skyline.seed.toLong())
        val hill = place == Landmark.GRIFFITH_OBSERVATORY
        val lamps = light != LandmarkLight.DAY
        val snowing = weather == LandmarkWeather.SNOW
        val snow = when (light) {
            LandmarkLight.DAY -> 0xFFF2FAFF.toInt()
            LandmarkLight.DUSK -> 0xFFFFE6E0.toInt()
            LandmarkLight.NIGHT -> 0xFFA8BFEA.toInt()
        }
        fun dot(x: Int, y: Int, color: Int, depth: Int) {
            pixels[y * WIDTH + x] = weather.through(x, y, color, depth)
        }

        // Two receding rows of roofs, lower towards the edges of the card. The windows are fixed,
        // even at dusk when they light up. Never use a fresh random seed on a redraw.
        for (row in 0..1) {
            var left = 2 + row * 3
            while (left < WIDTH - 5) {
                val seed = if (place != null) (left * 37 + row * 13 + place.ordinal * 17) % 71 else backdrop.nextInt(71)
                val width = minOf(4 + seed % 7, WIDTH - 2 - left)
                val edge = minOf(left, WIDTH - left - width)
                val height = if (row == 0) {
                    if (tall) 8 + seed % 16 else 5 + seed % 9
                } else {
                    if (tall) 5 + seed % 10 else 4 + seed % 6
                }
                val top = HEIGHT - minOf(edge, height)
                val face = if (row == 0) far else roof
                val depth = 3 - row
                val raised = width >= 6 && seed % 3 != 0
                if (raised) {
                    for (u in 2 until width - 2) dot(left + u, top - 1, if (snowing) snow else face, depth)
                    if (tall && seed % 2 == 0) {
                        dot(left + 2, top - 2, face, depth)
                        dot(left + 2, top - 3, face, depth)
                    }
                }
                for (u in 0 until width) {
                    val x = left + u
                    for (y in top until HEIGHT) {
                        val window = u % 2 == 1 && u < width - 1 && (y - top) % 3 == 1 && (seed + u * y) % 7 < 3
                        dot(x, y, when {
                            snowing && y == top && (!raised || u < 2 || u >= width - 2) -> snow
                            row == 0 -> if (window && lamps) stone else far
                            window && lamps -> if ((x + y) % 4 == 0) lamp else gold
                            u >= width - 2 -> shade
                            else -> roof
                        }, depth)
                    }
                }
                left += width + 1
            }
        }

        val rows = place?.rows ?: skyline.townRows()
        val base = HEIGHT - if (hill) 11 else 1
        for ((y, row) in rows.withIndex()) {
            for (x in row.indices) {
                val color = when (row[x]) {
                    'g' -> gold
                    'b' -> if (lamps && place == Landmark.EIFFEL_TOWER) gold else shade
                    's' -> roof
                    'd' -> ink
                    'w' -> stone
                    't' -> copper
                    'r' -> red
                    'o' -> if (lamps) lamp else shade
                    '*' -> lamp
                    else -> continue
                }
                // A ledge needs a run of stone with open sky above it, not just an antenna.
                val above = rows.getOrNull(y - 1)
                val ledge = snowing && row[x] != '*' && x in 1 until row.lastIndex &&
                    row[x - 1] != '.' && row[x + 1] != '.' &&
                    (above == null || (above.getOrNull(x - row.length / 2 + above.length / 2) ?: '.') == '.')
                dot(centre - row.length / 2 + x, base - rows.size + y, if (ledge) snow else color, 1)
            }
        }

        // A stepped, dithered tree line ties the miniature to the top of the glass.
        for (x in 0 until WIDTH) {
            val distance = abs(centre - x)
            val hump = if (hill) (12 - (distance - 21).coerceAtLeast(0) / 4).coerceAtLeast(0) else 0
            val crown = if (distance < 14) 2 else 4 - abs(x % 9 - 4) / 2 + (x / 9 * 7) % 3
            val height = minOf(x, WIDTH - 1 - x, maxOf(hump, crown))
            for (dy in 0 until height) {
                val y = HEIGHT - 1 - dy
                val sunlit = mapBayer(x, y) < (dy + 1f) / height
                val color = when {
                    snowing && dy == height - 1 -> snow
                    !sunlit -> ink
                    lamps -> shade
                    else -> copper
                }
                dot(x, y, color, 0)
            }
        }
        pixels
    }
}
