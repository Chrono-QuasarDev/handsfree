package com.handsfree.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeTreeBuilderTest {

    private fun node(
        text: String? = null,
        hintText: String? = null,
        isPassword: Boolean = false,
        children: List<RawNode> = emptyList(),
    ) = RawNode(
        className = "android.widget.TextView",
        text = text,
        contentDescription = null,
        hintText = hintText,
        isPassword = isPassword,
        isEditable = isPassword,
        isClickable = false,
        children = children,
    )

    @Test
    fun `password node redacts text to null while keeping hintText`() {
        val root = node(
            children = listOf(
                node(text = "1234", hintText = "Enter PIN", isPassword = true),
                node(text = "Visible label", hintText = null, isPassword = false),
            )
        )

        val built = NodeTreeBuilder.build(root)
        assertNull(built.root.children[0].text)
        assertEquals("Enter PIN", built.root.children[0].hintText)
        assertEquals("Visible label", built.root.children[1].text)
    }

    @Test
    fun `chain deeper than maxDepth is truncated and flagged`() {
        var current = node(text = "leaf")
        repeat(15) { level ->
            current = node(text = "level-$level", children = listOf(current))
        }

        val built = NodeTreeBuilder.build(current, maxDepth = 12, maxNodes = 300)
        assertTrue(built.truncated)
        assertEquals(13, built.nodeCount)
    }

    @Test
    fun `tree exceeding maxNodes is truncated and flagged`() {
        val children = List(350) { i -> node(text = "item-$i") }
        val root = node(text = "root", children = children)

        val built = NodeTreeBuilder.build(root, maxDepth = 12, maxNodes = 300)
        assertTrue(built.truncated)
        assertEquals(300, built.nodeCount)
    }

    @Test
    fun `snapshot json enforces max byte limit and sets truncated`() {
        val hugeText = "x".repeat(300 * 1024)
        val dump = CaptureDump(
            capturedAt = "2026-11-28T12:34:56Z",
            deviceModel = "Test Device",
            androidVersion = "13",
            sourcePackage = "com.android.phone",
            windowClassName = "android.app.AlertDialog",
            nodeCount = 2,
            truncated = false,
            root = NodeSnapshot(
                className = "FrameLayout",
                text = null,
                contentDescription = null,
                hintText = null,
                isPassword = false,
                isEditable = false,
                isClickable = false,
                children = listOf(
                    NodeSnapshot("TextView", hugeText, null, null, false, false, false)
                ),
            ),
        )

        val encoded = SnapshotJson.encode(dump)
        assertTrue(encoded.toByteArray(Charsets.UTF_8).size <= SnapshotJson.MAX_BYTES)
        assertTrue(encoded.contains("\"truncated\":true"))
    }
}
