package com.handsfree.exec

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.handsfree.core.parse.ParseNode
import com.handsfree.core.parse.ScreenParser

class UssdExecutorService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val runner = activeRunner ?: return
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in ALLOWED_PACKAGES) return

        val root = rootInActiveWindow ?: return
        val parseNode = toParseNode(root)
        val screen = ScreenParser.parse(parseNode, sourcePackage = pkg)
        val step = runner.onScreen(screen, System.currentTimeMillis())

        when (step) {
            is ExecutorStep.TypeKey,
            is ExecutorStep.TypeText,
            is ExecutorStep.PressSend -> UssdNodeExecutor.execute(root, step)
            is ExecutorStep.Halt -> Log.w(TAG, "Executor halted: ${step.reason}")
            is ExecutorStep.NoOp -> Unit
        }
    }

    override fun onInterrupt() = Unit

    private fun toParseNode(node: AccessibilityNodeInfo): ParseNode {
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

    companion object {
        private const val TAG = "UssdExecutorService"
        private val ALLOWED_PACKAGES = setOf("com.android.phone", "com.android.telephony")

        // S3 ships with no real goal enabled; S4 wires the first flow.
        @Volatile
        var activeRunner: FlowRunner? = null
    }
}
