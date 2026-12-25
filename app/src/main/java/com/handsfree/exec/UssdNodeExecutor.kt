package com.handsfree.exec

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ParseNode
import com.handsfree.core.parse.ScreenParser

/**
 * Live Android [NodeDriver] backed by [rootProvider].
 * Re-acquires the active window root between SET_TEXT, read-back verification, and clicking Send
 * so re-rendered USSD dialogs never fail on stale node handles.
 */
class AndroidNodeDriver(
    private val rootProvider: () -> AccessibilityNodeInfo?,
) : NodeDriver {

    private var lastSetTextResult: Boolean? = null

    override fun isPasswordField(): Boolean {
        val root = rootProvider() ?: return true
        root.refresh()
        val input = findEditable(root) ?: return false
        input.refresh()
        return input.isPassword
    }

    override fun setText(value: String): Boolean {
        val root = rootProvider() ?: return false
        root.refresh()
        val input = findEditable(root) ?: return false
        input.refresh()
        if (input.isPassword) return false
        if (!input.isFocused) {
            input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            input.refresh()
            if (!input.isFocused && !input.isPassword) {
                input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                input.refresh()
            }
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args).also {
            lastSetTextResult = it
        }
    }

    override fun readText(): String? {
        val root = rootProvider() ?: return null
        root.refresh()
        val input = findEditable(root) ?: return null
        input.refresh()
        if (input.isPassword) return null
        return input.text?.toString()
    }

    override fun diagnosticSummary(): String {
        val root = rootProvider() ?: return "root=null"
        root.refresh()
        val input = findEditable(root) ?: return "edit=null"
        input.refresh()
        val len = if (input.isPassword) -1 else (input.text?.length ?: -1)
        return "len=$len,focused=${input.isFocused},editable=${input.isEditable},setText=$lastSetTextResult"
    }

    override fun clickSend(): Boolean {
        val root = rootProvider() ?: return false
        root.refresh()
        return clickButton(root, "Send")
    }

    override fun clickCancel(): Boolean {
        val root = rootProvider() ?: return false
        root.refresh()
        return clickButton(root, "Cancel")
    }

    override fun clickOk(): Boolean {
        val root = rootProvider() ?: return false
        root.refresh()
        return clickButton(root, "OK")
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child)?.let { return it }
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

    fun driver(rootProvider: () -> AccessibilityNodeInfo?): NodeDriver =
        AndroidNodeDriver(rootProvider)

    fun execute(rootProvider: () -> AccessibilityNodeInfo?, step: ExecutorStep): ExecutorStep =
        StepExecutor.execute(step, AndroidNodeDriver(rootProvider))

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
