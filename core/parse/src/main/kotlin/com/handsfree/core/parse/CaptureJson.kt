package com.handsfree.core.parse

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ParseNode(
    val className: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val hintText: String? = null,
    val isPassword: Boolean = false,
    val isEditable: Boolean = false,
    val isClickable: Boolean = false,
    val children: List<ParseNode> = emptyList(),
)

@Serializable
data class ParsedCaptureFrame(
    val elapsedMs: Long = 0L,
    val repeat: Int = 1,
    val lastElapsedMs: Long? = null,
    val nodeCount: Int = 0,
    val root: ParseNode,
    val selectedOptionKey: String? = null,
    val userInput: String? = null,
)

@Serializable
data class ParsedCaptureDump(
    val capturedAt: String = "",
    val deviceModel: String = "",
    val androidVersion: String = "",
    val sourcePackage: String = "",
    val windowClassName: String = "",
    val nodeCount: Int = 0,
    val armWindowMs: Long = 60_000L,
    val truncated: Boolean = false,
    val entryCode: String? = null,
    val root: ParseNode,
    val frames: List<ParsedCaptureFrame>? = null,
) {
    fun effectiveFrames(): List<ParsedCaptureFrame> =
        frames ?: listOf(ParsedCaptureFrame(elapsedMs = 0L, nodeCount = nodeCount, root = root))
}

object CaptureJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(raw: String): ParsedCaptureDump = json.decodeFromString(raw)
}
