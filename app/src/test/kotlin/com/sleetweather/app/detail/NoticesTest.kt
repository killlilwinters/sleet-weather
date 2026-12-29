package com.sleetweather.app.detail

import java.awt.Font
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Licenses & Credits page against what the app really carries. */
class NoticesTest {
    private val root = if (File("src/main").isDirectory) File("..") else File(".")
    private val fonts = File(root, "core/designsystem/src/main/res/font")
    private val raw = File(root, "app/src/main/res/raw")

    /** group:name of everything on the release's runtime classpath, handed in by the build. */
    private val shipped = System.getProperty("sleet.shipped").orEmpty().split(',').filter { it.isNotEmpty() }

    private fun Library.covers(module: String) = modules.any { module.startsWith(it) }

    @Test
    fun everyShippedLibraryHasItsEntry() {
        assertTrue("The build did not hand over the release's libraries", shipped.size > 50)
        val missing = shipped.filter { module -> Libraries.none { it.covers(module) } }
        assertEquals("Add them to Libraries in Notices.kt", emptyList<String>(), missing)
    }

    @Test
    fun noEntryIsLeftOfALibraryThatNoLongerShips() {
        val stale = Libraries.filter { library -> shipped.none { library.covers(it) } }.map { it.name }
        assertEquals(emptyList<String>(), stale)
    }

    /** Two parts of what ships are not under the Apache license of the library around them. */
    @Test
    fun whatLiesInsideAnotherLibraryIsCreditedUnderItsOwnLicense() {
        fun licensesOf(module: String) = Libraries.filter { it.covers(module) }.map { it.license }.toSet()
        assertEquals(setOf(License.APACHE, License.MPL), licensesOf("com.squareup.okhttp3:okhttp"))
        assertEquals(
            setOf(License.APACHE, License.BSD),
            licensesOf("androidx.datastore:datastore-preferences-external-protobuf")
        )
        assertTrue(Libraries.single { it.license == License.MPL }.source!!.startsWith("https://publicsuffix.org/"))
    }

    @Test
    fun everyBundledFontHasItsEntry() {
        val files = fonts.listFiles().orEmpty().map { it.nameWithoutExtension }.toSet()
        assertEquals(files, BundledFonts.mapNotNull { it.file }.toSet())
    }

    /** The OFL asks that each copy keeps the copyright lines and the license. */
    @Test
    fun theCopyrightLinesAreThoseOfTheFontsAndStandInTheLicense() {
        val license = File(raw, "license_ofl_1_1.txt").readText()
        for (font in BundledFonts) assertTrue("${font.name} in the OFL text", font.copyright in license)
        for (font in BundledFonts.filter { it.file != null }) {
            assertTrue(font.name, font.copyright in copyrightOf(File(fonts, "${font.file}.ttf")))
        }
        // Its letters are in the extended DotGothic16, whose own record has to name it too
        val unifont = BundledFonts.single { it.name == "GNU Unifont" }
        assertTrue(unifont.copyright in copyrightOf(File(fonts, "dotgothic16_regular.ttf")))
        assertEquals(license, File(root, "core/designsystem/src/main/OFL.txt").readText())
    }

    /** The BSD license asks that the copyright line goes along with the stars, which are data and no library. */
    @Test
    fun theStarsAreCredited() {
        assertTrue(File(root, "core/shaders/src/main/resources/sleet/stars.bin").isFile)
        assertTrue(DataSources.any { it.name == "d3-celestial" })
        val license = File(raw, "license_bsd_d3_celestial.txt").readText()
        assertTrue("Copyright (c) 2015, Olaf Frohn" in license)
        assertEquals("BSD 3-Clause License (d3-celestial)", License.BSD_STARS.title)
    }

    @Test
    fun sleetsOwnLicenseIsTheRepositorys() =
        assertEquals(File(root, "LICENSE").readText(), File(raw, "license_mit.txt").readText())

    @Test
    fun aLicenseTextLosesNoWordWhenItsLinesAreJoined() {
        fun words(text: String) = text.split(Regex("\\s+")).filterNot { it.isEmpty() || it.all { c -> c in "-=*" } }
        for (file in raw.listFiles().orEmpty()) {
            val paragraphs = licenseParagraphs(file.readText())
            assertEquals(file.name, words(file.readText()), words(paragraphs.joinToString(" ")))
        }
    }

    @Test
    fun linesBrokenForTheWidthAreJoinedAndOthersAreNot() {
        val text = """
            |                                 Apache License
            |                           Version 2.0, January 2004
            |
            |   1. You may reproduce and distribute copies of the Work or Derivative
            |      Works thereof in any medium.
            |      (a) You must give any other recipients a copy of this License; and
            |************************************************************************
            |*                                                                      *
            |*  6. Disclaimer of Warranty                                           *
        """.trimMargin()
        assertEquals(
            listOf(
                "Apache License",
                "Version 2.0, January 2004",
                "1. You may reproduce and distribute copies of the Work or Derivative Works thereof in any medium.",
                "(a) You must give any other recipients a copy of this License; and",
                "6. Disclaimer of Warranty"
            ),
            licenseParagraphs(text)
        )
    }

    /** What it lacks would come from the phone's smooth font. */
    @Test
    fun thePixelFontHasEveryLetterOfTheNotices() {
        val font = Font.createFont(Font.TRUETYPE_FONT, File(fonts, "dotgothic16_regular.ttf"))
        val text = buildString {
            Libraries.forEach { append(it.name, it.by, it.license.title) }
            BundledFonts.forEach { append(it.name, it.copyright) }
            DataSources.forEach { append(it.name) }
            raw.listFiles().orEmpty().forEach { append(it.readText()) }
        }
        val missing = text.toSet().filterNot { it.isWhitespace() || font.canDisplay(it) }
        assertEquals("", missing.joinToString(""))
    }

    /** Name ID 0 of the font's name table, as Windows would read it. */
    private fun copyrightOf(font: File): String {
        val data = ByteBuffer.wrap(font.readBytes())
        val tables = data.getShort(4).toInt()
        val at = (0 until tables).map { 12 + it * 16 }
            .first { record -> String(ByteArray(4) { data.get(record + it) }) == "name" }
        val name = data.getInt(at + 8)
        val strings = name + data.getShort(name + 4)
        for (record in 0 until data.getShort(name + 2)) {
            val entry = name + 6 + record * 12
            if (data.getShort(entry).toInt() != 3 || data.getShort(entry + 6).toInt() != 0) continue
            val bytes = ByteArray(data.getShort(entry + 8).toInt() and 0xFFFF)
            val start = strings + (data.getShort(entry + 10).toInt() and 0xFFFF)
            for (i in bytes.indices) bytes[i] = data.get(start + i)
            return String(bytes, Charsets.UTF_16BE)
        }
        error("${font.name} has no copyright")
    }
}
