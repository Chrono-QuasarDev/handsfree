package com.handsfree.capture

import android.view.accessibility.AccessibilityNodeInfo

data class RawNode(
    val className: String?,
    val text: String?,
    val contentDescription: String?,
    val hintText: String?,
    val isPassword: Boolean,
    val isEditable: Boolean,
    val isClickable: Boolean,
    val children: List<RawNode> = emptyList(),
)

data class BuildResult(
    val root: NodeSnapshot,
    val nodeCount: Int,
    val truncated: Boolean,
)

object NodeTreeBuilder {

    const val DEFAULT_MAX_DEPTH = 12
    const val DEFAULT_MAX_NODES = 300

    fun build(
        root: RawNode,
        maxDepth: Int = DEFAULT_MAX_DEPTH,
        maxNodes: Int = DEFAULT_MAX_NODES,
    ): BuildResult {
        var count = 0
        var truncated = false

        fun walk(node: RawNode, depth: Int): NodeSnapshot {
            count++
            // Non-negotiable: never record text from a password field; hintText stays intact.
            val safeText = if (node.isPassword) null else node.text
            val builtChildren = if (depth >= maxDepth) {
                if (node.children.isNotEmpty()) truncated = true
                emptyList()
            } else {
                buildList {
                    for (child in node.children) {
                        if (count >= maxNodes) {
                            truncated = true
                            break
                        }
                        add(walk(child, depth + 1))
                    }
                }
            }
            return NodeSnapshot(
                className = node.className,
                text = safeText,
                contentDescription = node.contentDescription,
                hintText = node.hintText,
                isPassword = node.isPassword,
                isEditable = node.isEditable,
                isClickable = node.isClickable,
                children = builtChildren,
            )
        }

        val rootSnapshot = walk(root, depth = 0)
        return BuildResult(root = rootSnapshot, nodeCount = count, truncated = truncated)
    }

    fun fromAccessibilityNode(node: AccessibilityNodeInfo): RawNode {
        val children = buildList {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                add(fromAccessibilityNode(child))
            }
        }
        return RawNode(
            className = node.className?.toString(),
            text = if (node.isPassword) null else node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            hintText = node.hintText?.toString(),
            isPassword = node.isPassword,
            isEditable = node.isEditable,
            isClickable = node.isClickable,
            children = children,
        )
    }
}
