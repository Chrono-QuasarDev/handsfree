package com.handsfree.exec

interface NodeDriver {
    fun isPasswordField(): Boolean
    fun setText(value: String): Boolean
    fun readText(): String?
    fun clickSend(): Boolean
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
