package com.handsfree.exec

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Live Android [NodeDriver] backed by [rootProvider].
 * Re-acquires the active window root between SET_TEXT, read-back verification, and clicking Send
 * so re-rendered USSD dialogs never fail on stale node handles.
 */
class AndroidNodeDriver(
    private val rootProvider: () -> AccessibilityNodeInfo?,
) : NodeDriver {

    override fun isPasswordField(): Boolean {
        val root = rootProvider() ?: return true
        val input = findEditable(root) ?: return false
        return input.isPassword
    }

    override fun setText(value: String): Boolean {
        val root = rootProvider() ?: return false
        val input = findEditable(root) ?: return false
        if (input.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override fun readText(): String? {
        val root = rootProvider() ?: return null
        val input = findEditable(root) ?: return null
        if (input.isPassword) return null
        return input.text?.toString()
    }

    override fun clickSend(): Boolean {
        val root = rootProvider() ?: return false
        return clickButton(root, "Send")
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

    fun execute(rootProvider: () -> AccessibilityNodeInfo?, step: ExecutorStep): ExecutorStep =
        StepExecutor.execute(step, AndroidNodeDriver(rootProvider))
}
