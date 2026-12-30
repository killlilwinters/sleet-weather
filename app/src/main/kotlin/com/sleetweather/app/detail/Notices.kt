package com.sleetweather.app.detail

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.sleetweather.app.R

/*
 * What Sleet is made of and whom it owes, as the Licenses & Credits page lists it. Names, copyright
 * lines and license texts are legal notices and stay as their owners wrote them, in every language.
 * The license texts are in res/raw. A new dependency, font or data source belongs here: NoticesTest
 * holds the libraries of a release and the bundled fonts against this list.
 */

/** A license whose full text the app carries, or one that covers data and is read on the web. */
internal enum class License(val title: String, @param:RawRes val text: Int? = null, val url: String? = null) {
    MIT("MIT License", R.raw.license_mit),
    APACHE("Apache License 2.0", R.raw.license_apache_2),
    MPL("Mozilla Public License 2.0", R.raw.license_mpl_2),
    BSD("BSD 3-Clause License", R.raw.license_bsd_protobuf),

    /** The same words with another owner, whose line belongs to them. */
    BSD_STARS("BSD 3-Clause License (d3-celestial)", R.raw.license_bsd_d3_celestial),
    OFL("SIL Open Font License 1.1", R.raw.license_ofl_1_1),
    CC_BY("Creative Commons BY 4.0", url = "https://creativecommons.org/licenses/by/4.0/"),
    ODBL("Open Database License 1.0", url = "https://opendatacommons.org/licenses/odbl/1-0/")
}

internal const val AUTHOR = "killlilwinters"
internal const val AUTHOR_URL = "https://github.com/killlilwinters"
internal const val CONTRIBUTOR = "kirillserebrykov"
internal const val CONTRIBUTOR_URL = "https://github.com/kirillserebrykov"

/** Where the forecasts, maps and places come from. */
internal class DataSource(val name: String, @param:StringRes val note: Int, val url: String)

internal val DataSources = listOf(
    DataSource("Open-Meteo", R.string.licenses_data_open_meteo, "https://open-meteo.com/"),
    // Open-Meteo asks that the providers of its models are named
    DataSource("ECMWF", R.string.licenses_data_ecmwf, "https://www.ecmwf.int/en/forecasts/datasets/open-data"),
    DataSource("OpenFreeMap", R.string.licenses_data_openfreemap, "https://openfreemap.org/"),
    DataSource("OpenMapTiles", R.string.licenses_data_openmaptiles, "https://openmaptiles.org/"),
    DataSource("OpenStreetMap", R.string.licenses_data_osm, "https://www.openstreetmap.org/copyright"),
    DataSource("GeoNames", R.string.licenses_data_geonames, "https://www.geonames.org/"),
    DataSource("OurAirports", R.string.licenses_data_ourairports, "https://ourairports.com/data/"),
    DataSource("SunCalc", R.string.licenses_data_suncalc, "https://github.com/shred/commons-suncalc"),
    // Packed into the app by tools/build_stars.py
    DataSource("d3-celestial", R.string.licenses_data_stars, "https://github.com/ofrohn/d3-celestial")
)

/** A font in the app, by its resource file. */
internal class BundledFont(val name: String, val copyright: String, val file: String?, @param:StringRes val note: Int? = null)

internal val BundledFonts = listOf(
    BundledFont(
        "DotGothic16",
        "Copyright 2020 The DotGothic16 Project Authors (https://github.com/fontworks-fonts/DotGothic16/)",
        file = "dotgothic16_regular",
        note = R.string.licenses_font_extended
    ),
    // Not a file of its own: its Korean and Chinese letters are in the extended DotGothic16
    BundledFont(
        "GNU Unifont",
        "Copyright © 1998-2026 Roman Czyborra, Paul Hardy, Qianqian Fang, Andrew Miller, Johnnie Weaver, " +
            "David Corbett, Ælla Chiana Moskopp, Rebecca Bettencourt, Ho-Seok Ee, et al.",
        file = null
    ),
    BundledFont("Inter", "Copyright 2016 The Inter Project Authors (https://github.com/rsms/inter)", file = "inter_var"),
    BundledFont(
        "Silkscreen",
        "Copyright 2001 The Silkscreen Project Authors (https://github.com/googlefonts/silkscreen)",
        file = "silkscreen_regular"
    )
)

/**
 * A project whose code is in the app. [modules] are the beginnings of the Gradle coordinates, group:name,
 * that it stands for. [source] is where the covered source can be had, which the MPL asks to be told.
 */
internal class Library(
    val name: String,
    val by: String,
    val license: License,
    val modules: List<String>,
    val source: String? = null
)

internal val Libraries = listOf(
    Library(
        "AndroidX and Jetpack Compose",
        "The Android Open Source Project",
        License.APACHE,
        listOf("androidx.")
    ),
    Library(
        "Kotlin, kotlinx.coroutines, kotlinx.serialization",
        "JetBrains s.r.o.",
        License.APACHE,
        listOf("org.jetbrains:", "org.jetbrains.kotlin:", "org.jetbrains.kotlinx:")
    ),
    Library("OkHttp and Okio", "Square, Inc.", License.APACHE, listOf("com.squareup.okhttp3:", "com.squareup.okio:")),
    Library("Guava ListenableFuture", "The Guava Authors", License.APACHE, listOf("com.google.guava:listenablefuture")),
    Library("JSpecify", "The JSpecify Authors", License.APACHE, listOf("org.jspecify:")),
    Library("commons-suncalc", "Richard Körber", License.APACHE, listOf("org.shredzone.commons:")),
    // Inside OkHttp
    Library(
        "Public Suffix List",
        "Mozilla Foundation",
        License.MPL,
        listOf("com.squareup.okhttp3:okhttp"),
        source = "https://publicsuffix.org/list/public_suffix_list.dat"
    ),
    // Inside DataStore
    Library(
        "Protocol Buffers",
        "Google Inc.",
        License.BSD,
        listOf("androidx.datastore:datastore-preferences-external-protobuf")
    )
)
