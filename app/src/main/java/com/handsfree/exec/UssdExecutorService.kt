package com.handsfree.exec

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.ScreenParser

class UssdExecutorService : AccessibilityService() {

    private var lastActionAtMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingStepRunnable: Runnable? = null
    private var pendingVerificationRunnable: Runnable? = null
    private var watchdogRunnable: Runnable? = null
    private var watchedRunner: ActiveFlowRunner? = null

    private val serviceDismissHandler: (ClassifiedScreen) -> Boolean = { screen ->
        cancelPendingActions()
        UssdNodeExecutor.cancelOnUserStop(screen) { activeDialogRoot(null) }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        FlowCoordinator.registerDismissHandler(serviceDismissHandler)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownService("Accessibility service disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownService("Accessibility service stopped")
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()
        val runner = activeRunner ?: run {
            cancelPendingActions()
            cancelWatchdog()
            if (FlowCoordinator.isAwaitingPinResult(now) &&
                event?.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            ) {
                val pkg = event?.packageName?.toString().orEmpty()
                if (pkg in OemTelephonyPackages.ALLOWED) {
                    val root = activeDialogRoot(event)
                    val rootPkg = root?.packageName?.toString().orEmpty()
                    if (root != null && OemTelephonyPackages.isAllowed(rootPkg)) {
                        val screen = ScreenParser.parse(UssdNodeExecutor.toParseNode(root), sourcePackage = rootPkg)
                        FlowCoordinator.onPostPinScreen(screen, now)
                    }
                }
            }
            return
        }
        armWatchdogIfNeeded(runner)
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in OemTelephonyPackages.ALLOWED) return

        FlowCoordinator.registerDismissHandler(serviceDismissHandler)

        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            return
        }

        if ((pendingVerificationRunnable != null || pendingStepRunnable != null) &&
            event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            now - lastActionAtMs < SELF_EVENT_DEBOUNCE_MS
        ) {
            return
        }

        val root = activeDialogRoot(event) ?: run {
            Log.d(TAG, "Ignoring event from $pkg: no allowed telephony root")
            return
        }
        val rootPkg = root.packageName?.toString().orEmpty()
        if (!OemTelephonyPackages.isAllowed(rootPkg)) {
            Log.d(TAG, "Ignoring event from $pkg: root belongs to $rootPkg")
            return
        }
        val parseNode = UssdNodeExecutor.toParseNode(root)
        val screen = ScreenParser.parse(parseNode, sourcePackage = rootPkg)

        if (pendingVerificationRunnable != null || pendingStepRunnable != null) {
            val screenClass = screen.screenClass
            if ((screenClass is ScreenClass.Input && screenClass.isPassword) ||
                screenClass == ScreenClass.Error
            ) {
                // Immediately yield to PinGate / Error detection if the dialog changed mid-typing.
                cancelPendingActions()
            } else {
                return
            }
        }

        val step = FlowCoordinator.onScreen(screen, now)

        when (step) {
            is ExecutorStep.TypeKey,
            is ExecutorStep.TypeText -> scheduleTypingStep(runner, screen, step, now)
            is ExecutorStep.PressSend -> {
                lastActionAtMs = now
                val result = UssdNodeExecutor.execute({ activeDialogRoot(null) }, step)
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
        teardownService("Accessibility service interrupted")
    }

    private fun teardownService(reason: String) {
        cancelPendingActions()
        cancelWatchdog()
        FlowCoordinator.registerDismissHandler(null)
        if (activeRunner != null) {
            FlowCoordinator.stop(reason, allowDismiss = false)
        }
    }

    private fun armWatchdogIfNeeded(runner: ActiveFlowRunner) {
        if (watchedRunner === runner && watchdogRunnable != null) return
        cancelWatchdog()
        watchedRunner = runner
        val watchdog = Runnable {
            watchdogRunnable = null
            if (activeRunner === runner) {
                cancelPendingActions()
                FlowCoordinator.stop("Session timed out (90s safety limit)", allowDismiss = false)
            }
            watchedRunner = null
        }
        watchdogRunnable = watchdog
        mainHandler.postDelayed(watchdog, MAX_SESSION_WATCHDOG_MS)
    }

    private fun cancelWatchdog() {
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
        watchedRunner = null
    }

    private fun activeDialogRoot(event: AccessibilityEvent?): AccessibilityNodeInfo? {
        rootInActiveWindow?.takeIf { isAllowedTelephonyNode(it) }?.let { return it }

        val eventPkg = event?.packageName?.toString()
        val eventSourceRoot = event?.source?.let { source ->
            var node = source
            var depth = 0
            while (depth < 12) {
                val parent = node.parent ?: break
                node = parent
                depth++
            }
            node
        }?.takeIf { isAllowedTelephonyNode(it) }
        if (eventSourceRoot != null) return eventSourceRoot

        // Fallback for overlay/dialog telephony windows when Handsfree still holds active focus.
        return runCatching {
            val candidates = windows
            if (!eventPkg.isNullOrBlank()) {
                candidates.firstOrNull { win ->
                    val root = win.root ?: return@firstOrNull false
                    root.packageName?.toString() == eventPkg && isAllowedTelephonyNode(root)
                }?.root
            } else {
                candidates.firstOrNull { win ->
                    (win.isFocused || win.isActive) &&
                        win.root?.let(::isAllowedTelephonyNode) == true
                }?.root
            }
        }.getOrNull()
    }

    private fun isAllowedTelephonyNode(node: AccessibilityNodeInfo): Boolean =
        OemTelephonyPackages.isAllowed(node.packageName?.toString())

    private fun scheduleTypingStep(
        runner: ActiveFlowRunner,
        screen: ClassifiedScreen,
        step: ExecutorStep,
        plannedAtMs: Long,
    ) {
        cancelPendingActions()
        val delayMs = stepDelayMs.coerceIn(0L, 5_000L)
        if (delayMs == 0L) {
            startTypingWithRetry(runner, screen, step, plannedAtMs)
            return
        }
        lastActionAtMs = plannedAtMs
        val delayed = Runnable {
            pendingStepRunnable = null
            if (activeRunner !== runner) return@Runnable
            startTypingWithRetry(runner, screen, step, System.currentTimeMillis())
        }
        pendingStepRunnable = delayed
        mainHandler.postDelayed(delayed, delayMs)
    }

    private fun startTypingWithRetry(
        runner: ActiveFlowRunner,
        screen: ClassifiedScreen,
        step: ExecutorStep,
        actionTimeMs: Long,
    ) {
        cancelPendingVerification()
        val session = StepExecutor.beginTyping(step) ?: return
        val driver = UssdNodeExecutor.driver { activeDialogRoot(null) }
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

    private fun cancelPendingActions() {
        pendingStepRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStepRunnable = null
        cancelPendingVerification()
    }

    private fun cancelPendingVerification() {
        pendingVerificationRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingVerificationRunnable = null
    }

    companion object {
        private const val TAG = "UssdExecutorService"
        private const val SELF_EVENT_DEBOUNCE_MS = 250L
        private const val VERIFY_POLL_INTERVAL_MS = 45L
        private const val MAX_SESSION_WATCHDOG_MS = 90_000L

        @Volatile
        var stepDelayMs: Long = 0L

        @Volatile
        var activeRunner: ActiveFlowRunner? = null
    }
}
