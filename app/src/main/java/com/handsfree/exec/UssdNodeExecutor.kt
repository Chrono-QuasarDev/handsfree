package com.handsfree.exec

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ParseNode
import com.handsfree.core.parse.ScreenParser

/**
 * Live Android [NodeDriver] backed by [rootProvider].
 * Re-acquires and refreshes the active window root between SET_TEXT, read-back verification,
 * and clicking Send so re-rendered USSD dialogs never fail on stale node handles.
 */
class AndroidNodeDriver(
    private val rootProvider: () -> AccessibilityNodeInfo?,
) : NodeDriver {

    private fun freshRoot(): AccessibilityNodeInfo? =
        rootProvider()?.also { it.refresh() }

    override fun isPasswordField(): Boolean {
        val root = freshRoot() ?: return true
        val input = findEditable(root) ?: return false
        input.refresh()
        return input.isPassword
    }

    override fun setText(value: String): Boolean {
        val root = freshRoot() ?: return false
        val input = findEditable(root) ?: return false
        input.refresh()
        if (input.isPassword) return false

        // Samsung OneUI USSD dialogs may leave the EditText unfocused until explicitly focused/clicked.
        if (!input.isFocused) {
            input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            input.refresh()
            if (input.isPassword) return false
            if (!input.isFocused && input.isClickable) {
                input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                input.refresh()
                if (input.isPassword) return false
            }
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        val setOk = input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        input.refresh()
        return setOk
    }

    override fun readText(): String? {
        val root = freshRoot() ?: return null
        val input = findEditable(root) ?: return null
        input.refresh()
        if (input.isPassword) return null
        return input.text?.toString()
    }

    override fun clickSend(): Boolean {
        val root = freshRoot() ?: return false
        return clickButton(root, "Send")
    }

    override fun clickCancel(): Boolean {
        val root = freshRoot() ?: return false
        return clickButton(root, "Cancel")
    }

    override fun clickOk(): Boolean {
        val root = freshRoot() ?: return false
        return clickButton(root, "OK")
    }

    override fun diagnosticSummary(): String {
        val root = freshRoot() ?: return "root=null"
        val input = findEditable(root) ?: return "input=null"
        input.refresh()
        if (input.isPassword) return "input=password"
        val supportsSetText = input.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
        return "len=${input.text?.length ?: "null"},focused=${input.isFocused},editable=${input.isEditable},setTextAction=$supportsSetText"
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findEditable(node, requireVisible = true) ?: findEditable(node, requireVisible = false)

    private fun findEditable(node: AccessibilityNodeInfo, requireVisible: Boolean): AccessibilityNodeInfo? {
        val matchesType = node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true
        if (matchesType && (!requireVisible || node.isVisibleToUser)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child, requireVisible)?.let { return it }
        }
        return null
    }

    private fun clickButton(node: AccessibilityNodeInfo, targetLabel: String): Boolean {
        val cls = node.className?.toString().orEmpty()
        if (cls.contains("Button", ignoreCase = true) &&
            node.text?.toString()?.trim().equals(targetLabel, ignoreCase = true)
        ) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (clickButton(child, targetLabel)) return true
        }
        return false
    }
}

object UssdNodeExecutor {

    fun execute(rootProvider: () -> AccessibilityNodeInfo?, step: ExecutorStep): ExecutorStep =
        StepExecutor.execute(step, AndroidNodeDriver(rootProvider))

    fun driver(rootProvider: () -> AccessibilityNodeInfo?): NodeDriver =
        AndroidNodeDriver(rootProvider)

    /**
     * Dismisses the currently visible USSD dialog on completion or explicit user stop.
     * Re-parses the live active window root and delegates to [StepExecutor.dismiss] so
     * Error, PinGate / password, Unknown, and Transient dialogs are never clicked.
     */
    fun cancelOnUserStop(
        screen: ClassifiedScreen,
        rootProvider: () -> AccessibilityNodeInfo?,
    ): Boolean {
        val liveRoot = rootProvider() ?: return false
        val liveScreen = ScreenParser.parse(toParseNode(liveRoot), screen.sourcePackage)
        return StepExecutor.dismiss(liveScreen, AndroidNodeDriver(rootProvider))
    }

    internal fun toParseNode(node: AccessibilityNodeInfo): ParseNode {
        val children = buildList {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                add(toParseNode(child))
            }
        }
        return ParseNode(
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
