package com.handsfree.capture

import kotlinx.serialization.Serializable

@Serializable
data class CaptureFrame(
    val elapsedMs: Long,
    val repeat: Int = 1,
    val lastElapsedMs: Long? = null,
    val nodeCount: Int,
    val root: NodeSnapshot,
    val selectedOptionKey: String? = null,
    val userInput: String? = null,
)

@Serializable
data class CaptureDump(
    val capturedAt: String,
    val deviceModel: String,
    val androidVersion: String,
    val sourcePackage: String,
    val windowClassName: String,
    val nodeCount: Int,
    val armWindowMs: Long = 60_000L,
    val truncated: Boolean = false,
    val entryCode: String? = null,
    val root: NodeSnapshot,
    val frames: List<CaptureFrame>? = null,
) {
    fun effectiveFrames(): List<CaptureFrame> =
        frames ?: listOf(CaptureFrame(elapsedMs = 0L, nodeCount = nodeCount, root = root))
}

@Serializable
data class NodeSnapshot(
    val className: String?,
    val text: String?,
    val contentDescription: String?,
    val hintText: String?,
    val isPassword: Boolean,
    val isEditable: Boolean,
    val isClickable: Boolean,
    val children: List<NodeSnapshot> = emptyList(),
)
