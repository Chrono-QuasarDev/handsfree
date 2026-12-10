package com.handsfree.exec

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.handsfree.core.parse.ParseNode
import com.handsfree.core.parse.ScreenParser

class UssdExecutorService : AccessibilityService() {

    private var lastActionAtMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (activeRunner == null) return
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in ALLOWED_PACKAGES) return

        val now = System.currentTimeMillis()
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            now - lastActionAtMs < SELF_EVENT_DEBOUNCE_MS
        ) {
            return
        }

        val root = rootInActiveWindow ?: return
        val parseNode = toParseNode(root)
        val screen = ScreenParser.parse(parseNode, sourcePackage = pkg)
        val step = FlowCoordinator.onScreen(screen, now)

        when (step) {
            is ExecutorStep.TypeKey,
            is ExecutorStep.TypeText,
            is ExecutorStep.PressSend -> {
                lastActionAtMs = now
                val result = UssdNodeExecutor.execute({ rootInActiveWindow }, step)
                if (result is ExecutorStep.Halt) {
                    Log.w(TAG, "Node execution halted: ${result.reason}")
                    FlowCoordinator.onNodeHalt(screen, result.reason, now)
                }
            }
            is ExecutorStep.Halt -> Log.w(TAG, "Executor halted: ${step.reason}")
            is ExecutorStep.NoOp -> Unit
        }
    }

    override fun onInterrupt() {
        FlowCoordinator.stop("Accessibility service interrupted")
    }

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
        private const val SELF_EVENT_DEBOUNCE_MS = 250L
        private val ALLOWED_PACKAGES = setOf("com.android.phone", "com.android.telephony")

        @Volatile
        var activeRunner: FlowRunner? = null
    }
}
