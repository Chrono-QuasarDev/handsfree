package com.handsfree.exec

import com.handsfree.core.engine.FlowEngine
import com.handsfree.core.model.EngineResult
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.StabilityTracker

class FlowRunner(
    private val flowId: String,
    private val entryCode: String,
    private val engine: FlowEngine,
    private val stabilityTracker: StabilityTracker = StabilityTracker(),
    private val sessionLog: SessionLog = SessionLog(),
) {
    private var terminalHalt: ExecutorStep.Halt? = null
    private var completed: Boolean = false

    fun onScreen(screen: ClassifiedScreen, nowMs: Long): ExecutorStep {
        terminalHalt?.let { return it }
        if (completed) return ExecutorStep.NoOp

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
        val step = ActionPlanner.plan(engineResult, screen)

        when (step) {
            is ExecutorStep.TypeKey -> sessionLog.record(
                timestampMs = nowMs,
                flowId = flowId,
                entryCode = entryCode,
                screenClass = screen.screenClass,
                matchedLabel = (engineResult as? EngineResult.Action.TapOption)?.label,
                typedKey = step.key,
            )
            is ExecutorStep.TypeText -> sessionLog.record(
                timestampMs = nowMs,
                flowId = flowId,
                entryCode = entryCode,
                screenClass = screen.screenClass,
            )
            is ExecutorStep.Halt -> {
                terminalHalt = step
                sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = step.reason)
            }
            is ExecutorStep.NoOp -> {
                if (engineResult is EngineResult.Done) {
                    completed = true
                    sessionLog.record(nowMs, flowId, entryCode, screen.screenClass)
                } else if (engineResult is EngineResult.Halted) {
                    val reason = engineResult.reason.toString()
                    terminalHalt = ExecutorStep.Halt(reason)
                    sessionLog.record(nowMs, flowId, entryCode, screen.screenClass, haltReason = reason)
                }
            }
            is ExecutorStep.PressSend -> Unit
        }

        return step
    }
}
