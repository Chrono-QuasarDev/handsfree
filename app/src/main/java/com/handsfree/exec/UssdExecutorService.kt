package com.handsfree.exec

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.ScreenParser

class UssdExecutorService : AccessibilityService() {

    private var lastActionAtMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingVerificationRunnable: Runnable? = null

    private val serviceDismissHandler: (ClassifiedScreen) -> Boolean = { screen ->
        cancelPendingVerification()
        UssdNodeExecutor.cancelOnUserStop(screen) { rootInActiveWindow }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        FlowCoordinator.registerDismissHandler(serviceDismissHandler)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cancelPendingVerification()
        FlowCoordinator.registerDismissHandler(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cancelPendingVerification()
        FlowCoordinator.registerDismissHandler(null)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val runner = activeRunner ?: run {
            cancelPendingVerification()
            return
        }
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in ALLOWED_PACKAGES) return

        FlowCoordinator.registerDismissHandler(serviceDismissHandler)

        val now = System.currentTimeMillis()
        if (pendingVerificationRunnable != null &&
            event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            // Let in-flight text verification finish without feeding intermediate EditText updates back.
            return
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            now - lastActionAtMs < SELF_EVENT_DEBOUNCE_MS
        ) {
            return
        }

        val root = rootInActiveWindow ?: return
        val parseNode = UssdNodeExecutor.toParseNode(root)
        val screen = ScreenParser.parse(parseNode, sourcePackage = pkg)

        if (pendingVerificationRunnable != null) {
            val screenClass = screen.screenClass
            if ((screenClass is ScreenClass.Input && screenClass.isPassword) ||
                screenClass == ScreenClass.Error
            ) {
                // Immediately yield to PinGate / Error detection if the dialog changed mid-typing.
                cancelPendingVerification()
            } else {
                return
            }
        }

        val step = FlowCoordinator.onScreen(screen, now)

        when (step) {
            is ExecutorStep.TypeKey,
            is ExecutorStep.TypeText -> startTypingWithRetry(runner, screen, step, now)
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
        cancelPendingVerification()
        FlowCoordinator.stop("Accessibility service interrupted", allowDismiss = false)
    }

    private fun startTypingWithRetry(
        runner: FlowRunner,
        screen: ClassifiedScreen,
        step: ExecutorStep,
        actionTimeMs: Long,
    ) {
        cancelPendingVerification()
        val session = StepExecutor.beginTyping(step) ?: return
        val driver = UssdNodeExecutor.driver { rootInActiveWindow }
        lastActionAtMs = actionTimeMs

        when (val initial = session.start(driver)) {
            is StepProgress.Done -> finishTypingStep(screen, initial.step, actionTimeMs)
            is StepProgress.PendingVerification -> {
                val poll = object : Runnable {
                    override fun run() {
                        if (pendingVerificationRunnable !== this || activeRunner !== runner) {
                            return
                        }
                        when (val next = session.pollNext(driver)) {
                            is StepProgress.PendingVerification -> {
                                mainHandler.postDelayed(this, VERIFY_POLL_INTERVAL_MS)
                            }
                            is StepProgress.Done -> {
                                pendingVerificationRunnable = null
                                val now = System.currentTimeMillis()
                                lastActionAtMs = now
                                finishTypingStep(screen, next.step, now)
                            }
                        }
                    }
                }
                pendingVerificationRunnable = poll
                mainHandler.postDelayed(poll, VERIFY_POLL_INTERVAL_MS)
            }
        }
    }

    private fun finishTypingStep(screen: ClassifiedScreen, result: ExecutorStep, timestampMs: Long) {
        if (result is ExecutorStep.Halt) {
            Log.w(TAG, "Node execution halted: ${result.reason}")
            FlowCoordinator.onNodeHalt(screen, result.reason, timestampMs)
        }
    }

    private fun cancelPendingVerification() {
        pendingVerificationRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingVerificationRunnable = null
    }

    companion object {
        private const val TAG = "UssdExecutorService"
        private const val SELF_EVENT_DEBOUNCE_MS = 250L
        private const val VERIFY_POLL_INTERVAL_MS = 45L
        private val ALLOWED_PACKAGES = setOf("com.android.phone", "com.android.telephony")

        @Volatile
        var activeRunner: FlowRunner? = null
    }
}
