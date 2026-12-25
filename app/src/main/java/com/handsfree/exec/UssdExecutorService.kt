package com.handsfree.exec

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenParser

class UssdExecutorService : AccessibilityService() {

    private var lastActionAtMs: Long = 0L
    private val serviceDismissHandler: (ClassifiedScreen) -> Boolean = { screen ->
        UssdNodeExecutor.cancelOnUserStop(screen) { rootInActiveWindow }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        FlowCoordinator.registerDismissHandler(serviceDismissHandler)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        FlowCoordinator.registerDismissHandler(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        FlowCoordinator.registerDismissHandler(null)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (activeRunner == null) return
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in ALLOWED_PACKAGES) return

        FlowCoordinator.registerDismissHandler(serviceDismissHandler)

        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            return
        }

        val now = System.currentTimeMillis()
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            now - lastActionAtMs < SELF_EVENT_DEBOUNCE_MS
        ) {
            return
        }

        val root = rootInActiveWindow ?: return
        val parseNode = UssdNodeExecutor.toParseNode(root)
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
        FlowCoordinator.stop("Accessibility service interrupted", allowDismiss = false)
    }

    companion object {
        private const val TAG = "UssdExecutorService"
        private const val SELF_EVENT_DEBOUNCE_MS = 250L
        private val ALLOWED_PACKAGES = setOf("com.android.phone", "com.android.telephony")

        @Volatile
        var activeRunner: ActiveFlowRunner? = null
    }
}
