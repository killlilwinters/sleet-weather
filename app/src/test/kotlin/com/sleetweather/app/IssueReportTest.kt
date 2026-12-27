package com.sleetweather.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

class IssueReportTest {
    private val details = issueDetails("Sleet", "1.5.2", "16", "Google", "Pixel 11 Pro")

    // With the locale of the folder, since the other tests share these texts
    private fun texts(folder: String) = TestAppStrings.forFolder(
        folder,
        if (folder == "values") Locale.US else Locale.forLanguageTag(folder.removePrefix("values-"))
    )

    @Test
    fun `a report is recognized in the inbox whatever language it is written in`() {
        val subjects = listOf("values", "values-uk", "values-ja").map { issueMail(texts(it), details).subject }.distinct()
        assertEquals(listOf("[Sleet User Issue Report]"), subjects)
    }

    @Test
    fun `the text asks and then names the versions and the phone`() {
        val body = issueMail(texts("values"), details).body
        assertTrue(body.startsWith("What happened?\n\n\n"))
        assertTrue(body.trimEnd().endsWith("Sleet 1.5.2\nAndroid 16\nGoogle Pixel 11 Pro"))
    }

    @Test
    fun `a maker is not named twice`() {
        assertTrue(issueDetails("Sleet", "1", "13", "nothing", "Nothing A1").endsWith("\nNothing A1"))
    }

    @Test
    fun `the address of the mail survives letters of every language`() {
        val mail = issueMail(texts("values-ja"), details)
        val uri = URI(mail.uri { URLEncoder.encode(it, "UTF-8").replace("+", "%20") })
        assertEquals("mailto", uri.scheme)
        assertEquals("$ISSUE_ADDRESS?subject=${mail.subject}&body=${mail.body}", uri.schemeSpecificPart)
    }
}
