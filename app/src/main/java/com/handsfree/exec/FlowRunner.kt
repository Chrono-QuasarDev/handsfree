package com.handsfree.exec

import com.handsfree.core.engine.FlowEngine
import com.handsfree.core.model.EngineResult
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.StabilityTracker

interface ActiveFlowRunner {
    val flowId: String
    val entryCode: String
    val sessionLog: SessionLog
    val isFinished: Boolean
    val lastHaltReason: String?
    val completionSummary: String?
    val autoDismissResult: Boolean get() = true
    fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep
    fun recordExternalHalt(reason: String, screenClass: ScreenClass, nowMs: Long)
    fun recordManualStop(nowMs: Long)
}

class FlowRunner(
    override val flowId: String,
    override val entryCode: String,
    private val engine: FlowEngine,
    private val stabilityTracker: StabilityTracker = StabilityTracker(),
    override val sessionLog: SessionLog = SessionLog(),
) : ActiveFlowRunner {
    private var terminalHalt: ExecutorStep.Halt? = null
    private var completed: Boolean = false
    private var actedOnHash: String? = null

    override val isFinished: Boolean
        get() = completed || terminalHalt != null

    override val lastHaltReason: String?
        get() = terminalHalt?.reason

    override val completionSummary: String? = null

    override fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep {
        terminalHalt?.let { return it }
        if (completed) return ExecutorStep.NoOp

        val hash = StabilityTracker.structureHash(screen)
        if (actedOnHash != null && hash == actedOnHash) {
            // Ignore repeated events (including self-triggered content changes) on the screen we just acted on.
            return ExecutorStep.NoOp
        }

        val stable = stabilityTracker.observe(screen, nowMs)
        if (stabilityTracker.isBudgetExhausted(nowMs)) {
            val halt = ExecutorStep.Halt("Timeout")
            terminalHalt = halt
            sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = "Timeout")
            return halt
        }

        if (screen.screenClass == ScreenClass.Transient || !stable) {
            return ExecutorStep.NoOp
        }

        val engineResult = engine.onScreen(screen.toUssdScreen())
        if (engineResult is EngineResult.Halted) {
            val reason = engineResult.reason.toString()
            val halt = ExecutorStep.Halt(reason)
            terminalHalt = halt
            sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = reason)
            return halt
        }

        // Unknown and Error screens must never complete as Done or execute an action.
        if (screen.screenClass == ScreenClass.Unknown || screen.screenClass == ScreenClass.Error) {
            val halt = ExecutorStep.Halt("NoRule")
            terminalHalt = halt
            sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = "NoRule")
            return halt
        }

        val step = ActionPlanner.plan(engineResult, screen)

        when (step) {
            is ExecutorStep.TypeKey -> {
                actedOnHash = hash
                val tapLabel = (engineResult as? EngineResult.Action.TapOption)?.label
                val matchedOption = tapLabel
                    ?.let { label ->
                        screen.options.firstOrNull {
                            it.label.trim().equals(label.trim(), ignoreCase = true) && it.key == step.key
                        }
                    }
                    ?: screen.options.firstOrNull { it.key == step.key }
                sessionLog.record(
                    timestampMs = nowMs,
                    flowId = flowId,
                    entryCode = entryCode,
                    screenClass = screen.screenClass,
                    matchedLabel = tapLabel,
                    typedKey = matchedOption?.let { LoggedKey.OptionKey.fromOption(it) },
                )
            }
            is ExecutorStep.TypeText -> {
                actedOnHash = hash
                sessionLog.record(
                    timestampMs = nowMs,
                    flowId = flowId,
                    entryCode = entryCode,
                    screenClass = screen.screenClass,
                )
            }
            is ExecutorStep.Halt -> {
                terminalHalt = step
                sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = step.reason)
            }
            is ExecutorStep.NoOp -> {
                if (engineResult is EngineResult.Done) {
                    completed = true
                    sessionLog.record(nowMs, flowId, entryCode, screen.screenClass)
                }
            }
            is ExecutorStep.PressSend -> Unit
        }

        return step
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
}
