package com.sleetweather.app

import com.sleetweather.core.data.isAwayFrom
import com.sleetweather.core.model.SamePlace
import com.sleetweather.core.model.SavedLocation
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToInt

/** An illustration, not a reconstruction of actual buildings from map data. */
internal data class CitySkyline(val landmark: Landmark?, val seed: Int = 0) {
    // A landmark belongs to the city. Crossing solar noon must not move it across the screen.
    val onRight = when (landmark) {
        Landmark.TOKYO_TOWER, Landmark.GRIFFITH_OBSERVATORY,
        Landmark.LVIV_TOWN_HALL, Landmark.ROYAL_CASTLE, Landmark.FERNSEHTURM,
        Landmark.NOTRE_DAME_DE_LA_GARDE, Landmark.SYDNEY_OPERA_HOUSE, Landmark.ORIENTAL_PEARL,
        Landmark.CHRIST_THE_REDEEMER,
        Landmark.WROCLAW, Landmark.POZNAN, Landmark.BYDGOSZCZ,
        Landmark.SZCZECIN, Landmark.BIALYSTOK, Landmark.CZESTOCHOWA,
        Landmark.TORUN, Landmark.KIELCE, Landmark.OPOLE,
        Landmark.GORZOW_WIELKOPOLSKI, Landmark.HAMBURG, Landmark.COLOGNE,
        Landmark.FRANKFURT_AM_MAIN, Landmark.DUSSELDORF, Landmark.DORTMUND,
        Landmark.BREMEN, Landmark.HANOVER, Landmark.DUISBURG,
        Landmark.LYON, Landmark.NICE, Landmark.MONTPELLIER,
        Landmark.BORDEAUX, Landmark.RENNES, Landmark.DNIPRO,
        Landmark.KRYVYI_RIH, Landmark.MYKOLAIV, Landmark.LUHANSK,
        Landmark.VINNYTSIA, Landmark.POLTAVA, Landmark.CHERKASY,
        Landmark.ZHYTOMYR, Landmark.CHERNIVTSI, Landmark.RIVNE,
        Landmark.IVANOFRANKIVSK, Landmark.KROPYVNYTSKYI, Landmark.KREMENCHUK,
        Landmark.UZHHOROD, Landmark.BELFAST, Landmark.CARDIFF,
        Landmark.LEEDS, Landmark.MANCHESTER, Landmark.NOTTINGHAM,
        Landmark.CHICAGO, Landmark.HOUSTON, Landmark.WASHINGTON_DC,
        Landmark.PHOENIX, Landmark.BOSTON, Landmark.DETROIT,
        Landmark.MINNEAPOLIS, Landmark.TAMPA, Landmark.BALTIMORE,
        Landmark.CHARLOTTE, Landmark.SAN_ANTONIO, Landmark.ADELAIDE,
        Landmark.HOBART, Landmark.NEWCASTLE, Landmark.SUNSHINE_COAST,
        Landmark.NAGOYA, Landmark.KAWASAKI, Landmark.KYOTO,
        Landmark.KITAKYUSHU, Landmark.HAMAMATSU, Landmark.SHIZUOKA,
        Landmark.SAKAI, Landmark.BEIJING, Landmark.CHONGQING,
        Landmark.SHENZHEN, Landmark.CHANGCHUN, Landmark.DALIAN,
        Landmark.QINGDAO, Landmark.HANGZHOU, Landmark.WUHAN,
        Landmark.CHENGDU, Landmark.MACAO, Landmark.SAO_PAULO,
        Landmark.SALVADOR, Landmark.FORTALEZA, Landmark.BELO_HORIZONTE,
        Landmark.RECIFE, Landmark.BELEM, Landmark.GOIANIA,
        Landmark.MACEIO, Landmark.NATAL, Landmark.JOAO_PESSOA,
        Landmark.CAMPO_GRANDE, Landmark.RIO_BRANCO, Landmark.MACAPA,
        Landmark.BOA_VISTA, Landmark.ARACAJU, Landmark.BUSAN,
        Landmark.SUWON, Landmark.CHUNCHEON, Landmark.CHEONGJU,
        Landmark.CHANGWON, Landmark.JEJU_CITY, Landmark.MUAN,
        Landmark.YONGIN, Landmark.HWASEONG,
        Landmark.CALGARY, Landmark.EDMONTON, Landmark.FREDERICTON,
        Landmark.HAMILTON, Landmark.LONDON_ONTARIO, Landmark.MONTREAL,
        Landmark.OSHAWA, Landmark.QUEBEC_CITY, Landmark.SASKATOON,
        Landmark.ST_CATHARINES, Landmark.VICTORIA, Landmark.WINNIPEG,
        Landmark.YELLOWKNIFE -> true
        null -> seed and 2 != 0
        else -> false
    }
    val highRise = when (landmark) {
        Landmark.TOKYO_TOWER, Landmark.EMPIRE_STATE,
        Landmark.ROYAL_CASTLE, Landmark.GOLDEN_GATE, Landmark.SYDNEY_OPERA_HOUSE,
        Landmark.OSAKA_CASTLE, Landmark.ORIENTAL_PEARL, Landmark.CHRIST_THE_REDEEMER,
        Landmark.N_SEOUL_TOWER,
        Landmark.LODZ, Landmark.KATOWICE, Landmark.FRANKFURT_AM_MAIN,
        Landmark.DUSSELDORF, Landmark.LEIPZIG, Landmark.DNIPRO,
        Landmark.DONETSK, Landmark.BIRMINGHAM, Landmark.LIVERPOOL,
        Landmark.MANCHESTER, Landmark.CHICAGO, Landmark.DALLAS,
        Landmark.HOUSTON, Landmark.PHILADELPHIA, Landmark.MIAMI,
        Landmark.ATLANTA, Landmark.BOSTON, Landmark.DETROIT,
        Landmark.SEATTLE, Landmark.MINNEAPOLIS, Landmark.ST_LOUIS,
        Landmark.BALTIMORE, Landmark.CHARLOTTE, Landmark.SAN_ANTONIO,
        Landmark.PORTLAND, Landmark.MELBOURNE, Landmark.BRISBANE,
        Landmark.PERTH, Landmark.GOLD_COAST, Landmark.YOKOHAMA,
        Landmark.NAGOYA, Landmark.FUKUOKA, Landmark.KOBE,
        Landmark.KYOTO, Landmark.SAITAMA, Landmark.SENDAI,
        Landmark.HAMAMATSU, Landmark.CHONGQING, Landmark.GUANGZHOU,
        Landmark.SHENZHEN, Landmark.NANJING, Landmark.WUHAN,
        Landmark.HONG_KONG, Landmark.MACAO, Landmark.SAO_PAULO,
        Landmark.BUSAN, Landmark.DAEGU, Landmark.ULSAN,
        Landmark.CHANGWON, Landmark.MUAN, Landmark.GOYANG,
        Landmark.CALGARY, Landmark.EDMONTON, Landmark.HALIFAX,
        Landmark.HAMILTON, Landmark.KITCHENER, Landmark.LONDON_ONTARIO,
        Landmark.MONTREAL, Landmark.SASKATOON, Landmark.TORONTO,
        Landmark.VANCOUVER, Landmark.WINNIPEG -> true
        null -> seed and 1 == 0
        else -> false
    }
}

/** Not an airport, and not the city that stands in for "My Location" until the phone is located. */
private val SavedLocation.canShowSkyline: Boolean
    get() = isLocated && airportCode.isEmpty() && latitude in -90.0..90.0 && longitude in -180.0..180.0

/** Keep the first fix across small corrections, which could cross the edge of a landmark's area. */
internal fun SavedLocation.skylineAnchor(previous: SavedLocation): SavedLocation =
    if (isCurrentLocation && previous.isCurrentLocation && id == previous.id && canShowSkyline &&
        previous.canShowSkyline && !isAwayFrom(previous) && name == previous.name
    ) previous else this

/**
 * One city, one skyline: its landmark, or a town made up from its name, which a saved city keeps in
 * every language and which "My Location" has too. Without a name only a rough place is left.
 */
internal fun SavedLocation.skyline(): CitySkyline? {
    if (!canShowSkyline) return null
    Landmark.near(latitude, longitude, isCurrentLocation)?.let { return CitySkyline(it) }
    val seed = SamePlace.nameKey(this)?.hashCode()
        ?: ((latitude * 10).roundToInt() * 4001 + (longitude * 10).roundToInt())
    return CitySkyline(null, seed)
}

/** A cluster of stepped towers or gabled houses, in the same alphabet as the hand-drawn art.
 * Windows have fixed places; the palette decides which ones shine after sunset. */
internal fun CitySkyline.townRows(): List<String> {
    val random = Random(seed.toLong())
    val rows = Array(38) { CharArray(51) { '.' } }
    fun put(x: Int, up: Int, material: Char) {
        rows[rows.lastIndex - up][rows[0].size / 2 + x] = material
    }

    fun building(x: Int, half: Int, floors: Int, main: Boolean) {
        val top = floors * 3
        val wall = if (main || random.nextBoolean()) 'w' else 's'
        val trim = if (highRise || random.nextBoolean()) 't' else 'r'
        val setbacks = if (highRise) random.nextInt(3) + 1 else 0
        for (up in 0 until top) {
            val step = if (highRise) (setbacks - (top - up) / 4).coerceAtLeast(0) else 0
            val span = maxOf(2, half - step)
            for (dx in -span..span) {
                val material = when {
                    dx >= span - 1 -> 'b'
                    dx == -span -> wall
                    up % 3 == 2 -> if (highRise) 's' else wall
                    (dx + half) % 2 == 0 -> if (random.nextInt(3) == 0) 'o' else 'b'
                    else -> wall
                }
                put(x + dx, up, material)
            }
        }
        if (highRise) {
            val cap = maxOf(2, half - setbacks)
            for (dx in -cap..cap) put(x + dx, top, if (main) 'g' else 't')
            for (dx in -1..1) put(x + dx, top + 1, 's')
            if (main) {
                for (up in 2..5) put(x, top + up, 'w')
                put(x, top + 6, '*')
            }
        } else {
            for (dx in -half..half) {
                val rise = half - abs(dx)
                for (dy in 0..rise) put(x + dx, top + dy, if (dx > 0) 'b' else trim)
            }
            if (main) {
                put(x, top + half + 1, 'g')
                put(x, top + half + 2, '*')
            }
        }
    }

    for (side in listOf(-1, 1)) {
        building(side * 20, 4 + random.nextInt(2), 3 + random.nextInt(3), false)
        building(side * 11, 5 + random.nextInt(2), 4 + random.nextInt(4), false)
    }
    building(0, 5 + random.nextInt(3), 8 + random.nextInt(2), true)
    return rows.map { it.concatToString() }
}
