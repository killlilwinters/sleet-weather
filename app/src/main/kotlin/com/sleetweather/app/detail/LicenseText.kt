package com.sleetweather.app.detail

/**
 * A license file as paragraphs for a narrow screen. The files break their lines at some 70 characters,
 * which on a phone would leave a ragged column, so lines that only broke for the width are joined again.
 * No word is changed or left out; only the rules and frames drawn with "-", "=" and "*" are dropped.
 */
internal fun licenseParagraphs(text: String): List<String> {
    val paragraphs = mutableListOf<String>()
    val current = StringBuilder()
    var previous = 0

    fun close() {
        if (current.isNotEmpty()) paragraphs.add(current.toString())
        current.clear()
        previous = 0
    }

    for (raw in text.lineSequence()) {
        var line = raw.trim()
        // The Mozilla license frames two of its sections with asterisks
        if (line.length > 1 && line.startsWith("*") && line.endsWith("*")) line = line.trim('*').trim()
        if (line.isEmpty() || RULE.matches(line)) {
            close()
            continue
        }
        // A line that the first word of the next one still fitted on was ended on purpose
        val wasWrapped = previous + 1 + line.substringBefore(' ').length > WRAPPED_AT
        if (!wasWrapped || LIST_ITEM.containsMatchIn(line)) close()
        if (current.isNotEmpty()) current.append(' ')
        current.append(line)
        previous = line.length
    }
    close()
    return paragraphs
}

/** The narrowest width the files were broken at, less the few letters a ragged line may stop short. */
private const val WRAPPED_AT = 62

private val RULE = Regex("[-=*]{3,}")

/** "*", "-", "1.", "1.1.", "(a)" at the start of a line. */
private val LIST_ITEM = Regex("^([*\\-•] |\\d+(\\.\\d+)*\\.\\s|\\d\\) |\\([a-z]\\) )")
