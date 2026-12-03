package com.handsfree.exec

import com.handsfree.core.parse.ScreenClass

data class SessionLogEntry(
    val timestampMs: Long,
    val flowId: String,
    val entryCode: String,
    val screenClass: String,
    val matchedLabel: String? = null,
    val typedKey: String? = null,
    val haltReason: String? = null,
) {
    fun formatLine(): String = buildString {
        append("[$timestampMs] flow=$flowId entry=$entryCode class=$screenClass")
        if (matchedLabel != null) append(" option=\"$matchedLabel\"")
        if (typedKey != null) append(" key=$typedKey")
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
        typedKey: String? = null,
        haltReason: String? = null,
    ) {
        _entries += SessionLogEntry(
            timestampMs = timestampMs,
            flowId = flowId,
            entryCode = entryCode,
            screenClass = screenClass.toString(),
            matchedLabel = matchedLabel,
            typedKey = typedKey,
            haltReason = haltReason,
        )
    }

    fun clear() {
        _entries.clear()
    }
}
