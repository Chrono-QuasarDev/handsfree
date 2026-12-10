package com.handsfree.exec

import com.handsfree.core.engine.ParsedFlow
import com.handsfree.core.parse.ClassifiedScreen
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
 * any Halt, user stop, or service interrupt.
 */
object FlowCoordinator {

    private val _state = MutableStateFlow(FlowUiState())
    val state: StateFlow<FlowUiState> = _state.asStateFlow()

    @Synchronized
    fun start(
        flow: ParsedFlow,
        nowMs: Long = System.currentTimeMillis(),
        clock: () -> Long = { System.currentTimeMillis() },
        dialAction: (String) -> Boolean,
    ): Boolean {
        val log = SessionLog()
        log.record(
            timestampMs = nowMs,
            flowId = flow.id,
            entryCode = flow.entry,
            screenClass = com.handsfree.core.parse.ScreenClass.Transient,
            matchedLabel = "DIAL",
            typedKey = flow.entry,
        )
        val engine = FlowLoader.createEngine(flow, clock = clock)
        val runner = FlowRunner(
            flowId = flow.id,
            entryCode = flow.entry,
            engine = engine,
            stabilityTracker = StabilityTracker(),
            sessionLog = log,
        )
        UssdExecutorService.activeRunner = runner

        val dialed = dialAction(flow.entry)
        if (!dialed) {
            runner.recordExternalHalt("DialRefused", com.handsfree.core.parse.ScreenClass.Unknown, nowMs)
            UssdExecutorService.activeRunner = null
            _state.value = FlowUiState(
                isRunning = false,
                statusText = "Failed to dial ${flow.entry} (check Phone permission)",
                logLines = log.entries.map { it.formatLine() },
            )
            return false
        }

        _state.value = FlowUiState(
            isRunning = true,
            statusText = "Running ${flow.name} (${flow.entry})…",
            logLines = log.entries.map { it.formatLine() },
        )
        return true
    }

    @Synchronized
    fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep {
        val runner = UssdExecutorService.activeRunner ?: return ExecutorStep.NoOp
        val step = runner.onScreen(screen, nowMs)
        if (runner.isFinished) {
            UssdExecutorService.activeRunner = null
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
        } else {
            _state.value = _state.value.copy(
                logLines = runner.sessionLog.entries.map { it.formatLine() },
            )
        }
        return step
    }

    @Synchronized
    fun onNodeHalt(screen: ClassifiedScreen, reason: String, nowMs: Long = System.currentTimeMillis()) {
        val runner = UssdExecutorService.activeRunner ?: return
        runner.recordExternalHalt(reason, screen.screenClass, nowMs)
        UssdExecutorService.activeRunner = null
        _state.value = FlowUiState(
            isRunning = false,
            statusText = "Halted: $reason",
            logLines = runner.sessionLog.entries.map { it.formatLine() },
        )
    }

    @Synchronized
    fun stop(reason: String = "Stopped by user", nowMs: Long = System.currentTimeMillis()) {
        val runner = UssdExecutorService.activeRunner
        if (runner != null) {
            runner.recordManualStop(nowMs)
            UssdExecutorService.activeRunner = null
            _state.value = FlowUiState(
                isRunning = false,
                statusText = reason,
                logLines = runner.sessionLog.entries.map { it.formatLine() },
            )
        } else {
            _state.value = _state.value.copy(isRunning = false, statusText = reason)
        }
    }
}
