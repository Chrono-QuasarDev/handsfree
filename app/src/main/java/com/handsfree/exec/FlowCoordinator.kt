package com.handsfree.exec

import com.handsfree.core.engine.ParsedFlow
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.StabilityTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FlowUiState(
    val isRunning: Boolean = false,
    val statusText: String = "Ready",
    val logLines: List<String> = emptyList(),
)

/**
 * Coordinates the single active [FlowRunner] session between the UI, dialer, and
 * [UssdExecutorService]. Owns runner lifecycle so `activeRunner` is cleared on Done,
 * any Halt, user stop, or service interrupt, and dismisses the USSD dialog cleanly on
 * completion or explicit user stop (never on Error, PinGate, Unknown, or halts).
 */
object FlowCoordinator {

    private val _state = MutableStateFlow(FlowUiState())
    val state: StateFlow<FlowUiState> = _state.asStateFlow()

    @Volatile
    private var dismissHandler: ((ClassifiedScreen) -> Boolean)? = null
    private var lastScreen: ClassifiedScreen? = null
    private var sessionGeneration: Long = 0L

    private data class DismissTarget(
        val screen: ClassifiedScreen,
        val runner: FlowRunner,
        val generation: Long,
        val timestampMs: Long,
        val handler: (ClassifiedScreen) -> Boolean,
    )

    @Synchronized
    fun registerDismissHandler(handler: ((ClassifiedScreen) -> Boolean)?) {
        dismissHandler = handler
    }

    fun start(
        flow: ParsedFlow,
        nowMs: Long = System.currentTimeMillis(),
        clock: () -> Long = { System.currentTimeMillis() },
        dialAction: (String) -> Boolean,
    ): Boolean {
        if (UssdExecutorService.activeRunner != null) {
            stop("Superseded by new flow", nowMs = nowMs, allowDismiss = true)
        }

        val log = SessionLog()
        log.recordEvent(
            timestampMs = nowMs,
            flowId = flow.id,
            entryCode = flow.entry,
            eventClass = "DIAL",
            typedKey = LoggedKey.Dial,
        )
        val engine = FlowLoader.createEngine(flow, clock = clock)
        val runner = FlowRunner(
            flowId = flow.id,
            entryCode = flow.entry,
            engine = engine,
            stabilityTracker = StabilityTracker(),
            sessionLog = log,
        )

        synchronized(this) {
            sessionGeneration++
            lastScreen = null
            UssdExecutorService.activeRunner = runner
        }

        val dialed = dialAction(flow.entry)
        if (!dialed) {
            synchronized(this) {
                if (UssdExecutorService.activeRunner === runner) {
                    runner.recordExternalHalt("DialRefused", ScreenClass.Unknown, nowMs)
                    UssdExecutorService.activeRunner = null
                    lastScreen = null
                    _state.value = FlowUiState(
                        isRunning = false,
                        statusText = "Failed to dial ${flow.entry} (check Phone permission)",
                        logLines = log.entries.map { it.formatLine() },
                    )
                }
            }
            return false
        }

        synchronized(this) {
            if (UssdExecutorService.activeRunner === runner) {
                _state.value = FlowUiState(
                    isRunning = true,
                    statusText = "Running ${flow.name} (${flow.entry})…",
                    logLines = log.entries.map { it.formatLine() },
                )
            }
        }
        return true
    }

    fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep {
        val (step, dismissTarget) = synchronized(this) {
            val runner = UssdExecutorService.activeRunner ?: return ExecutorStep.NoOp
            lastScreen = screen
            val planned = runner.onScreen(screen, nowMs)
            if (runner.isFinished) {
                UssdExecutorService.activeRunner = null
                lastScreen = null
                val haltReason = runner.lastHaltReason
                _state.value = FlowUiState(
                    isRunning = false,
                    statusText = if (haltReason == null) {
                        "Done — ${runner.flowId} completed"
                    } else {
                        "Halted: $haltReason"
                    },
                    logLines = runner.sessionLog.entries.map { it.formatLine() },
                )
                val target = if (haltReason == null && StepExecutor.isDismissible(screen)) {
                    dismissHandler?.let { DismissTarget(screen, runner, sessionGeneration, nowMs, it) }
                } else {
                    null
                }
                planned to target
            } else {
                _state.value = _state.value.copy(
                    logLines = runner.sessionLog.entries.map { it.formatLine() },
                )
                planned to null
            }
        }

        performDismiss(dismissTarget)
        return step
    }

    @Synchronized
    fun onNodeHalt(screen: ClassifiedScreen, reason: String, nowMs: Long = System.currentTimeMillis()) {
        val runner = UssdExecutorService.activeRunner ?: return
        runner.recordExternalHalt(reason, screen.screenClass, nowMs)
        UssdExecutorService.activeRunner = null
        lastScreen = null
        _state.value = FlowUiState(
            isRunning = false,
            statusText = "Halted: $reason",
            logLines = runner.sessionLog.entries.map { it.formatLine() },
        )
    }

    fun stop(
        reason: String = "Stopped by user",
        nowMs: Long = System.currentTimeMillis(),
        allowDismiss: Boolean = true,
    ) {
        val dismissTarget = synchronized(this) {
            val runner = UssdExecutorService.activeRunner
            val currentScreen = lastScreen
            if (runner != null) {
                runner.recordManualStop(nowMs)
                UssdExecutorService.activeRunner = null
                lastScreen = null
                _state.value = FlowUiState(
                    isRunning = false,
                    statusText = reason,
                    logLines = runner.sessionLog.entries.map { it.formatLine() },
                )
                if (allowDismiss && currentScreen != null && StepExecutor.isDismissible(currentScreen)) {
                    dismissHandler?.let { DismissTarget(currentScreen, runner, sessionGeneration, nowMs, it) }
                } else {
                    null
                }
            } else {
                lastScreen = null
                _state.value = _state.value.copy(isRunning = false, statusText = reason)
                null
            }
        }

        performDismiss(dismissTarget)
    }

    private fun performDismiss(target: DismissTarget?) {
        if (target == null) return
        if (!target.handler(target.screen)) return
        synchronized(this) {
            target.runner.sessionLog.record(
                timestampMs = target.timestampMs,
                flowId = target.runner.flowId,
                entryCode = target.runner.entryCode,
                screenClass = target.screen.screenClass,
                matchedLabel = "CANCEL",
                typedKey = LoggedKey.Cancel,
            )
            if (target.generation == sessionGeneration) {
                _state.value = _state.value.copy(
                    logLines = target.runner.sessionLog.entries.map { it.formatLine() },
                )
            }
        }
    }
}
