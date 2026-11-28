package com.handsfree.capture

import kotlinx.serialization.Serializable

@Serializable
data class CaptureDump(
    val capturedAt: String,
    val deviceModel: String,
    val androidVersion: String,
    val sourcePackage: String,
    val windowClassName: String,
    val nodeCount: Int,
    val truncated: Boolean = false,
    val root: NodeSnapshot,
)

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
