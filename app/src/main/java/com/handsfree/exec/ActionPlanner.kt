package com.handsfree.exec

import com.handsfree.core.model.EngineResult
import com.handsfree.core.model.HaltReason
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass

sealed interface ExecutorStep {
    data class TypeKey(val key: String) : ExecutorStep
    data class TypeText(val value: String) : ExecutorStep
    data object PressSend : ExecutorStep
    data class Halt(val reason: String) : ExecutorStep
    data object NoOp : ExecutorStep
}

/**
 * Pure decision layer mapping an [EngineResult] and current [ClassifiedScreen] to an [ExecutorStep].
 *
 * IMPORTANT: Real USSD dialogs have no clickable option nodes — only the shared EditText, Cancel,
 * and Send buttons exist. TapOption(label) MUST execute as typing the option's key into the reply
 * box followed by PressSend, never a node click on an option label.
 */
object ActionPlanner {

    fun plan(action: EngineResult, screen: ClassifiedScreen): ExecutorStep = when (action) {
        is EngineResult.Done,
        is EngineResult.Halted -> ExecutorStep.NoOp

        is EngineResult.Action.TapOption -> planTapOption(action.label, screen)
        is EngineResult.Action.TypeText -> planTypeText(action.value, screen)
    }

    private fun planTapOption(label: String, screen: ClassifiedScreen): ExecutorStep {
        if (screen.screenClass != ScreenClass.Menu) {
            return ExecutorStep.Halt("Refused TapOption on non-Menu screen: ${screen.screenClass}")
        }
        val target = label.trim()
        val matches = screen.options.filter { it.label.trim().equals(target, ignoreCase = true) }
        return when {
            matches.isEmpty() -> ExecutorStep.Halt("Option not present on current screen: $label")
            matches.size > 1 -> ExecutorStep.Halt("Ambiguous option label on current screen: $label")
            else -> ExecutorStep.TypeKey(matches[0].key)
        }
    }

    private fun planTypeText(value: String, screen: ClassifiedScreen): ExecutorStep {
        if (screen.inputField?.isPassword == true || screen.screenClass == ScreenClass.Input(isPassword = true)) {
            return ExecutorStep.Halt(HaltReason.PinGate.toString())
        }
        if (screen.screenClass != ScreenClass.Input(isPassword = false)) {
            return ExecutorStep.Halt("Refused TypeText on non-Input screen: ${screen.screenClass}")
        }
        if (value.isBlank()) {
            return ExecutorStep.Halt("Refused blank TypeText")
        }
        return ExecutorStep.TypeText(value)
    }
}
