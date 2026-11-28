package com.handsfree.core.parse

data class ExtractedOptions(
    val title: String,
    val options: List<ParsedOption>,
)

object OptionExtractor {

    private val OPTION_LINE_REGEX = Regex(
        "^\\s*(#|\\*|[0-9]{1,2})(?:[.):](?=\\s|\\D|$)|(?=\\s))\\s*(.*)$"
    )

    fun extract(rawText: String): ExtractedOptions {
        if (rawText.isBlank()) return ExtractedOptions(title = "", options = emptyList())

        val lines = rawText.lines()
        val titleLines = mutableListOf<String>()
        val options = mutableListOf<ParsedOption>()
        var seenOption = false

        for (line in lines) {
            val match = OPTION_LINE_REGEX.matchEntire(line)
            if (match != null) {
                val key = match.groupValues[1]
                val label = match.groupValues[2].trim()
                if (label.isNotEmpty()) {
                    seenOption = true
                    options += ParsedOption(key = key, label = label)
                }
                continue
            }
            if (!seenOption && line.isNotBlank()) {
                titleLines += line.trim()
            }
        }

        val title = if (seenOption) {
            titleLines.joinToString("\n")
        } else {
            rawText.trim()
        }
        return ExtractedOptions(title = title, options = options)
    }
}
