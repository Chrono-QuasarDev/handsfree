package com.handsfree.exec

import com.handsfree.core.engine.FsmAction
import com.handsfree.core.engine.FsmFlow
import com.handsfree.core.engine.FsmFlowEngine
import com.handsfree.core.engine.FsmGuards
import com.handsfree.core.engine.FsmState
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
    val lastResultText: String? = null,
    val lastResultTimestampMs: Long? = null,
)

/**
 * Coordinates the single active [ActiveFlowRunner] session between the UI, dialer, and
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
    private var awaitingPinResult: Boolean = false
    private var pinWaitFlowId: String = ""
    private var pinWaitExpiresAtMs: Long = 0L
    private var pinWaitLogLines: List<String> = emptyList()

    private const val PIN_WAIT_WINDOW_MS = 60_000L
    private val PIN_TEXT_REGEX = Regex("\\b(?:pin|passcode|password|secret)\\b", RegexOption.IGNORE_CASE)
    private val TRANSIENT_WAIT_REGEX = Regex("\\b(?:please\\s+wait|processing|loading)\\b", RegexOption.IGNORE_CASE)

    private data class DismissTarget(
        val screen: ClassifiedScreen,
        val runner: ActiveFlowRunner,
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
        val log = SessionLog()
        val engine = FlowLoader.createEngine(flow, clock = clock)
        val runner = FlowRunner(
            flowId = flow.id,
            entryCode = flow.entry,
            engine = engine,
            stabilityTracker = StabilityTracker(),
            sessionLog = log,
        )
        return launchRunner(runner, flow.name, flow.entry, nowMs, dialAction)
    }

    fun startFsm(
        flow: FsmFlow,
        variables: Map<String, String> = emptyMap(),
        entryOverride: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        clock: () -> Long = { System.currentTimeMillis() },
        isReadOnlyQuery: Boolean = false,
        dialAction: (String) -> Boolean,
    ): Boolean {
        val entry = entryOverride?.trim()?.takeIf { it.isNotEmpty() } ?: flow.entry
        val engine = FsmFlowEngine(flow, variables = variables, clock = clock)
        val preflightErrors = engine.preflightErrors()
        if (preflightErrors.isNotEmpty()) {
            val reason = preflightErrors.joinToString("; ") { it.reason }
            _state.value = FlowUiState(isRunning = false, statusText = "Invalid input: $reason")
            return false
        }
        val log = SessionLog()
        val runner = FsmFlowRunner(
            flowId = flow.id,
            entryCode = entry,
            engine = engine,
            stabilityTracker = StabilityTracker(maxSessionMs = flow.guards.globalTimeoutMs),
            sessionLog = log,
            isReadOnlyQuery = isReadOnlyQuery,
        )
        return launchRunner(runner, flow.name, entry, nowMs, dialAction)
    }

    fun startDirect(
        flowId: String,
        displayName: String,
        mccMnc: String,
        entryCode: String,
        nowMs: Long = System.currentTimeMillis(),
        clock: () -> Long = { System.currentTimeMillis() },
        dialAction: (String) -> Boolean,
    ): Boolean {
        val normalizedMccMnc = if (mccMnc.matches(Regex("^[0-9]{3}-[0-9]{2,3}$"))) mccMnc else "620-01"
        val flow = FsmFlow(
            id = flowId,
            networkMccMnc = normalizedMccMnc,
            name = displayName,
            entry = entryCode.trim(),
            category = "query",
            startState = "result",
            states = listOf(FsmState(id = "result", action = FsmAction.ParseResult())),
            guards = FsmGuards(stepTimeoutMs = 30_000L, globalTimeoutMs = 45_000L),
        )
        return startFsm(
            flow = flow,
            entryOverride = entryCode,
            nowMs = nowMs,
            clock = clock,
            isReadOnlyQuery = true,
            dialAction = dialAction,
        )
    }

    private fun launchRunner(
        runner: ActiveFlowRunner,
        displayName: String,
        entry: String,
        nowMs: Long,
        dialAction: (String) -> Boolean,
    ): Boolean {
        if (UssdExecutorService.activeRunner != null) {
            stop("Superseded by new flow", nowMs = nowMs, allowDismiss = true)
        }

        val log = runner.sessionLog
        log.recordEvent(
            timestampMs = nowMs,
            flowId = runner.flowId,
            entryCode = entry,
            eventClass = "DIAL",
            typedKey = LoggedKey.Dial,
        )

        synchronized(this) {
            sessionGeneration++
            lastScreen = null
            awaitingPinResult = false
            pinWaitFlowId = ""
            pinWaitExpiresAtMs = 0L
            pinWaitLogLines = emptyList()
            UssdExecutorService.activeRunner = runner
        }

        val dialed = dialAction(entry)
        if (!dialed) {
            synchronized(this) {
                if (UssdExecutorService.activeRunner === runner) {
                    runner.recordExternalHalt("DialRefused", ScreenClass.Unknown, nowMs)
                    UssdExecutorService.activeRunner = null
                    lastScreen = null
                    _state.value = FlowUiState(
                        isRunning = false,
                        statusText = "Failed to dial $entry (check Phone permission)",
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
                    statusText = "Running $displayName ($entry)…",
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
                val doneText = runner.completionSummary?.let { "Done — $it" }
                    ?: "Done — ${runner.flowId} completed"
                val screenText = screen.rawText.ifBlank { screen.title }.takeIf { it.isNotBlank() }
                val logs = runner.sessionLog.entries.map { it.formatLine() }
                if (haltReason == "PinGate") {
                    awaitingPinResult = true
                    pinWaitFlowId = runner.flowId
                    pinWaitExpiresAtMs = nowMs + PIN_WAIT_WINDOW_MS
                    pinWaitLogLines = logs
                } else {
                    awaitingPinResult = false
                }
                _state.value = FlowUiState(
                    isRunning = false,
                    statusText = if (haltReason == null) doneText else "Halted: $haltReason",
                    logLines = logs,
                    lastResultText = screenText,
                    lastResultTimestampMs = nowMs,
                )
                val target = if (
                    haltReason == null &&
                    runner.autoDismissResult &&
                    StepExecutor.isDismissible(screen)
                ) {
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
    fun isAwaitingPinResult(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!awaitingPinResult) return false
        if (nowMs > pinWaitExpiresAtMs) {
            awaitingPinResult = false
            return false
        }
        return true
    }

    /**
     * Passively observes the carrier's post-PIN result screen (never types, clicks, or reads PIN text).
     * Transitions the UI from "Enter your PIN" to the resolved outcome screen once a non-input
     * result or error dialog replaces the PIN prompt.
     */
    @Synchronized
    fun onPostPinScreen(screen: ClassifiedScreen, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isAwaitingPinResult(nowMs)) return false
        if (screen.inputField?.isPassword == true || screen.screenClass is ScreenClass.Input) return false
        val screenText = screen.rawText.ifBlank { screen.title }.trim()
        if (screenText.isEmpty()) return false
        if (PIN_TEXT_REGEX.containsMatchIn(screenText) && screenText.length < 40) return false
        if (screen.screenClass == ScreenClass.Transient || TRANSIENT_WAIT_REGEX.containsMatchIn(screenText)) return false

        val flowId = pinWaitFlowId
        val logs = pinWaitLogLines
        awaitingPinResult = false
        pinWaitFlowId = ""
        pinWaitExpiresAtMs = 0L
        pinWaitLogLines = emptyList()

        _state.value = FlowUiState(
            isRunning = false,
            statusText = "Done — ${flowId.ifBlank { "flow" }} completed",
            logLines = logs,
            lastResultText = screenText,
            lastResultTimestampMs = nowMs,
        )
        return true
    }

    @Synchronized
    fun onNodeHalt(screen: ClassifiedScreen, reason: String, nowMs: Long = System.currentTimeMillis()) {
        val runner = UssdExecutorService.activeRunner ?: return
        runner.recordExternalHalt(reason, screen.screenClass, nowMs)
        UssdExecutorService.activeRunner = null
        lastScreen = null
        awaitingPinResult = false
        val screenText = screen.rawText.ifBlank { screen.title }.takeIf { it.isNotBlank() }
        _state.value = FlowUiState(
            isRunning = false,
            statusText = "Halted: $reason",
            logLines = runner.sessionLog.entries.map { it.formatLine() },
            lastResultText = screenText,
            lastResultTimestampMs = nowMs,
        )
    }

    fun stop(
        reason: String = "Stopped by user",
        nowMs: Long = System.currentTimeMillis(),
        allowDismiss: Boolean = true,
    ) {
        val dismissTarget = synchronized(this) {
            awaitingPinResult = false
            pinWaitFlowId = ""
            pinWaitExpiresAtMs = 0L
            pinWaitLogLines = emptyList()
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
