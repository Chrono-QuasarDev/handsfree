package com.handsfree.exec

import com.handsfree.core.engine.FsmFlowEngine
import com.handsfree.core.engine.FsmResult
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.StabilityTracker

/**
 * [ActiveFlowRunner] backed by [FsmFlowEngine] for multi-network FSM JSON flows
 * (such as Telecel Ghana Buy Flexi Data).
 */
class FsmFlowRunner(
    override val flowId: String,
    override val entryCode: String,
    private val engine: FsmFlowEngine,
    private val stabilityTracker: StabilityTracker = StabilityTracker(),
    override val sessionLog: SessionLog = SessionLog(),
    private val isReadOnlyQuery: Boolean = false,
) : ActiveFlowRunner {

    private var terminalHalt: ExecutorStep.Halt? = null
    private var completed: Boolean = false
    private var actedOnHash: String? = null
    private var summary: String? = null

    override val isFinished: Boolean
        get() = completed || terminalHalt != null

    override val lastHaltReason: String?
        get() = terminalHalt?.reason

    override val completionSummary: String?
        get() = summary

    override val autoDismissResult: Boolean = false

    override fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep {
        terminalHalt?.let { return it }
        if (completed) return ExecutorStep.NoOp

        val hash = StabilityTracker.structureHash(screen)
        if (actedOnHash != null && hash == actedOnHash) {
            return ExecutorStep.NoOp
        }

        val stable = stabilityTracker.observe(screen, nowMs)
        if (stabilityTracker.isBudgetExhausted(nowMs)) {
            return halt("Timeout", screen.screenClass, nowMs)
        }

        if (screen.screenClass == ScreenClass.Transient || !stable) {
            return ExecutorStep.NoOp
        }

        if (isReadOnlyQuery && isWaitingPrompt(screen.rawText)) {
            return ExecutorStep.NoOp
        }

        if (!isReadOnlyQuery && (screen.screenClass == ScreenClass.Error || screen.screenClass == ScreenClass.Unknown)) {
            return halt("Unrecognized screen — finish manually", screen.screenClass, nowMs)
        }

        if (isReadOnlyQuery && screen.rawText.isBlank()) {
            return ExecutorStep.NoOp
        }

        return when (val result = engine.onScreen(screen.toUssdScreen())) {
            is FsmResult.TapOption -> {
                if (screen.screenClass != ScreenClass.Menu) {
                    return halt("Expected menu for '${result.label}'", screen.screenClass, nowMs)
                }
                val option = screen.options.firstOrNull {
                    it.label.trim().equals(result.label.trim(), ignoreCase = true)
                } ?: result.index?.let { idx ->
                    screen.options.firstOrNull { it.key == idx.toString() }
                } ?: return halt("Option key not found for '${result.label}'", screen.screenClass, nowMs)

                actedOnHash = hash
                sessionLog.record(
                    timestampMs = nowMs,
                    flowId = flowId,
                    entryCode = entryCode,
                    screenClass = screen.screenClass,
                    matchedLabel = option.label,
                    typedKey = LoggedKey.OptionKey.fromOption(option),
                )
                ExecutorStep.TypeKey(option.key)
            }
            is FsmResult.TypeText -> {
                if (screen.inputField?.isPassword == true || screen.screenClass == ScreenClass.Input(isPassword = true)) {
                    return halt("PinGate", screen.screenClass, nowMs)
                }
                actedOnHash = hash
                sessionLog.record(
                    timestampMs = nowMs,
                    flowId = flowId,
                    entryCode = entryCode,
                    screenClass = screen.screenClass,
                )
                ExecutorStep.TypeText(result.value)
            }
            is FsmResult.StopForPin -> halt("PinGate", screen.screenClass, nowMs)
            is FsmResult.PausedForGuide -> halt(result.reason, screen.screenClass, nowMs)
            is FsmResult.Completed -> {
                completed = true
                summary = if (result.extracted.isNotEmpty()) {
                    result.extracted.entries.joinToString(", ") { "${it.key}=${it.value}" }
                } else {
                    result.rawMessage.take(120)
                }
                sessionLog.record(nowMs, flowId, entryCode, screen.screenClass)
                ExecutorStep.NoOp
            }
        }
    }

    override fun recordExternalHalt(reason: String, screenClass: ScreenClass, nowMs: Long) {
        if (isFinished) return
        val halt = ExecutorStep.Halt(reason)
        terminalHalt = halt
        sessionLog.record(nowMs, flowId, entryCode, screenClass, haltReason = reason)
    }

    override fun recordManualStop(nowMs: Long) {
        if (isFinished) return
        val halt = ExecutorStep.Halt("UserStopped")
        terminalHalt = halt
        sessionLog.record(nowMs, flowId, entryCode, ScreenClass.Unknown, haltReason = "UserStopped")
    }

    private fun halt(reason: String, screenClass: ScreenClass, nowMs: Long): ExecutorStep.Halt {
        val halt = ExecutorStep.Halt(reason)
        terminalHalt = halt
        sessionLog.record(nowMs, flowId, entryCode, screenClass, haltReason = reason)
        return halt
    }

    private fun isWaitingPrompt(rawText: String): Boolean {
        val lower = rawText.lowercase()
        val hasWaitingPhrase = lower.contains("please wait") ||
            lower.contains("request is being processed") ||
            lower.contains("processing your request") ||
            lower.trim() == "processing..." ||
            lower.trim() == "loading..."
        if (!hasWaitingPhrase) return false
        val hasResultValue = lower.contains("balance") ||
            lower.contains("ghs") ||
            lower.contains("ghc") ||
            lower.contains("mb") ||
            lower.contains("gb") ||
            lower.contains("number is")
        return !hasResultValue
    }
}
