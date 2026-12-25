package com.handsfree.exec

import com.handsfree.core.parse.ParsedOption
import com.handsfree.core.parse.ScreenClass

/**
 * Constrained key representation for [SessionLogEntry]. Only parser-verified menu option keys
 * and fixed lifecycle sentinels (`<dial>`, `<cancel>`) are representable; reply text cannot enter.
 */
sealed interface LoggedKey {
    val value: String

    class OptionKey private constructor(override val value: String) : LoggedKey {
        override fun equals(other: Any?): Boolean = other is OptionKey && value == other.value
        override fun hashCode(): Int = value.hashCode()
        override fun toString(): String = value

        companion object {
            fun fromOption(option: ParsedOption): OptionKey {
                require(option.key.isNotBlank()) { "Option key must not be blank" }
                return OptionKey(option.key)
            }
        }
    }

    data object Dial : LoggedKey {
        override val value: String = "<dial>"
        override fun toString(): String = value
    }

    data object Cancel : LoggedKey {
        override val value: String = "<cancel>"
        override fun toString(): String = value
    }
}

data class SessionLogEntry(
    val timestampMs: Long,
    val flowId: String,
    val entryCode: String,
    val screenClass: String,
    val matchedLabel: String? = null,
    val typedKey: LoggedKey? = null,
    val haltReason: String? = null,
) {
    fun formatLine(): String = buildString {
        append("[$timestampMs] flow=$flowId entry=$entryCode class=$screenClass")
        if (matchedLabel != null) {
            val cleanLabel = matchedLabel.replace(Regex("\\s+"), " ").trim()
            append(" option=\"$cleanLabel\"")
        }
        if (typedKey != null) append(" key=${typedKey.value}")
        if (haltReason != null) append(" halt=$haltReason")
    }
}

/**
 * Privacy-preserving local session log. Structurally omits reply-field values, PINs, and
 * full screen text so logs never reveal amounts or recipient phone numbers.
 */
class SessionLog {

    private val _entries = mutableListOf<SessionLogEntry>()
    val entries: List<SessionLogEntry> get() = _entries.toList()

    fun record(
        timestampMs: Long,
        flowId: String,
        entryCode: String,
        screenClass: ScreenClass,
        matchedLabel: String? = null,
        typedKey: LoggedKey? = null,
        haltReason: String? = null,
    ) {
        recordEvent(
            timestampMs = timestampMs,
            flowId = flowId,
            entryCode = entryCode,
            eventClass = screenClass.toString(),
            matchedLabel = matchedLabel,
            typedKey = typedKey,
            haltReason = haltReason,
        )
    }

    fun recordEvent(
        timestampMs: Long,
        flowId: String,
        entryCode: String,
        eventClass: String,
        matchedLabel: String? = null,
        typedKey: LoggedKey? = null,
        haltReason: String? = null,
    ) {
        _entries += SessionLogEntry(
            timestampMs = timestampMs,
            flowId = flowId,
            entryCode = entryCode,
            screenClass = eventClass,
            matchedLabel = matchedLabel,
            typedKey = typedKey,
            haltReason = haltReason,
        )
    }

    fun clear() {
        _entries.clear()
    }
}
