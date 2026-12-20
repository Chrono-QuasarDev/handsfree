package com.handsfree.exec

import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ScreenClass

interface NodeDriver {
    fun isPasswordField(): Boolean
    fun setText(value: String): Boolean
    fun readText(): String?
    fun clickSend(): Boolean
    fun clickCancel(): Boolean
    fun clickOk(): Boolean
}

/**
 * Pure coordinator executing an [ExecutorStep] through a [NodeDriver].
 * Typing into the reply box is always verified via [NodeDriver.readText] before [NodeDriver.clickSend]
 * is invoked, so a failed or mismatched write never presses Send.
 */
object StepExecutor {

    fun execute(step: ExecutorStep, driver: NodeDriver): ExecutorStep = when (step) {
        is ExecutorStep.TypeKey -> typeVerifyAndSend(step.key, driver)
        is ExecutorStep.TypeText -> typeVerifyAndSend(step.value, driver)
        is ExecutorStep.PressSend -> if (driver.clickSend()) {
            ExecutorStep.PressSend
        } else {
            ExecutorStep.Halt("Failed to click Send")
        }
        is ExecutorStep.Halt,
        is ExecutorStep.NoOp -> step
    }

    /**
     * Dismisses a dialog only on dismissible screens (`Menu`, non-password `Input`, or `Result`).
     * Never dismisses `PinGate` / password fields, `Error`, `Unknown`, or `Transient` screens.
     */
    fun dismiss(screen: ClassifiedScreen, driver: NodeDriver): Boolean {
        if (!isDismissible(screen)) return false
        if (driver.isPasswordField()) return false
        return when (val screenClass = screen.screenClass) {
            ScreenClass.Menu -> driver.clickCancel()
            is ScreenClass.Input -> if (!screenClass.isPassword) driver.clickCancel() else false
            ScreenClass.Result -> driver.clickOk() || driver.clickCancel()
            ScreenClass.Error,
            ScreenClass.Unknown,
            ScreenClass.Transient,
            -> false
        }
    }

    fun isDismissible(screen: ClassifiedScreen): Boolean = when (val screenClass = screen.screenClass) {
        ScreenClass.Menu,
        ScreenClass.Result,
        -> screen.inputField?.isPassword != true
        is ScreenClass.Input -> !screenClass.isPassword && screen.inputField?.isPassword != true
        ScreenClass.Error,
        ScreenClass.Unknown,
        ScreenClass.Transient,
        -> false
    }

    private fun typeVerifyAndSend(value: String, driver: NodeDriver): ExecutorStep {
        if (driver.isPasswordField()) {
            return ExecutorStep.Halt("PinGate")
        }
        if (!driver.setText(value)) {
            return ExecutorStep.Halt("Failed to set reply text")
        }
        if (driver.readText() != value) {
            return ExecutorStep.Halt("Reply field verification mismatch — Send aborted")
        }
        if (!driver.clickSend()) {
            return ExecutorStep.Halt("Failed to click Send")
        }
        return ExecutorStep.PressSend
    }
}
