package com.handsfree.exec

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Executes [ExecutorStep]s against a live USSD dialog node tree.
 *
 * Real USSD dialogs have no clickable option nodes; option selection is always performed by
 * setting text into the single editable reply field and clicking the "Send" button.
 */
object UssdNodeExecutor {

    fun execute(root: AccessibilityNodeInfo, step: ExecutorStep): Boolean = when (step) {
        is ExecutorStep.TypeKey -> typeAndSend(root, step.key)
        is ExecutorStep.TypeText -> typeAndSend(root, step.value)
        is ExecutorStep.PressSend -> clickButton(root, "Send")
        is ExecutorStep.Halt,
        is ExecutorStep.NoOp -> false
    }

    fun cancelOnUserStop(root: AccessibilityNodeInfo): Boolean = clickButton(root, "Cancel")

    private fun typeAndSend(root: AccessibilityNodeInfo, text: String): Boolean {
        val input = findEditable(root) ?: return false
        if (input.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val typed = input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) return false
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
