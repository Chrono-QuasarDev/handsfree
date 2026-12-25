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
    fun diagnosticSummary(): String = ""
}

sealed interface StepProgress {
    data object PendingVerification : StepProgress
    data class Done(val step: ExecutorStep) : StepProgress
}

/**
 * Pure coordinator executing an [ExecutorStep] through a [NodeDriver].
 * Typing into the reply box is always verified via [NodeDriver.readText] before [NodeDriver.clickSend]
 * is invoked, so a failed or mismatched write never presses Send.
 */
object StepExecutor {

    fun execute(step: ExecutorStep, driver: NodeDriver): ExecutorStep = when (step) {
        is ExecutorStep.TypeKey -> typeVerifyAndSendImmediate(step.key, driver)
        is ExecutorStep.TypeText -> typeVerifyAndSendImmediate(step.value, driver)
        is ExecutorStep.PressSend -> if (driver.clickSend()) {
            ExecutorStep.PressSend
        } else {
            ExecutorStep.Halt("Failed to click Send")
        }
        is ExecutorStep.Halt,
        is ExecutorStep.NoOp -> step
    }

    fun beginTyping(
        step: ExecutorStep,
        maxAttempts: Int = TypingSession.DEFAULT_MAX_ATTEMPTS,
        retrySetTextAttempt: Int = TypingSession.DEFAULT_RETRY_SET_TEXT_ATTEMPT,
    ): TypingSession? = when (step) {
        is ExecutorStep.TypeKey -> TypingSession(step.key, maxAttempts, retrySetTextAttempt)
        is ExecutorStep.TypeText -> TypingSession(step.value, maxAttempts, retrySetTextAttempt)
        is ExecutorStep.PressSend,
        is ExecutorStep.Halt,
        is ExecutorStep.NoOp -> null
    }

    class TypingSession(
        private val targetValue: String,
        private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        private val retrySetTextAttempt: Int = DEFAULT_RETRY_SET_TEXT_ATTEMPT,
    ) {
        private var attempts = 0
        private var finished = false

        fun start(driver: NodeDriver): StepProgress {
            if (finished) return StepProgress.Done(ExecutorStep.NoOp)
            if (driver.isPasswordField()) {
                finished = true
                return StepProgress.Done(ExecutorStep.Halt("PinGate"))
            }
            if (!driver.setText(targetValue)) {
                finished = true
                return StepProgress.Done(ExecutorStep.Halt(failedSetTextReason(driver)))
            }
            return pollNext(driver)
        }

        fun pollNext(driver: NodeDriver): StepProgress {
            if (finished) return StepProgress.Done(ExecutorStep.NoOp)
            attempts++

            if (driver.isPasswordField()) {
                finished = true
                return StepProgress.Done(ExecutorStep.Halt("PinGate"))
            }

            if (driver.readText() == targetValue) {
                finished = true
                return StepProgress.Done(
                    if (driver.clickSend()) ExecutorStep.PressSend else ExecutorStep.Halt("Failed to click Send")
                )
            }

            if (attempts == retrySetTextAttempt) {
                if (driver.isPasswordField()) {
                    finished = true
                    return StepProgress.Done(ExecutorStep.Halt("PinGate"))
                }
                if (driver.setText(targetValue) && !driver.isPasswordField() && driver.readText() == targetValue) {
                    finished = true
                    return StepProgress.Done(
                        if (driver.clickSend()) ExecutorStep.PressSend else ExecutorStep.Halt("Failed to click Send")
                    )
                }
            }

            if (attempts >= maxAttempts) {
                finished = true
                return StepProgress.Done(ExecutorStep.Halt(mismatchReason(driver)))
            }
            return StepProgress.PendingVerification
        }

        companion object {
            const val DEFAULT_MAX_ATTEMPTS = 8
            const val DEFAULT_RETRY_SET_TEXT_ATTEMPT = 3
        }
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

    private fun typeVerifyAndSendImmediate(value: String, driver: NodeDriver): ExecutorStep {
        if (driver.isPasswordField()) {
            return ExecutorStep.Halt("PinGate")
        }
        if (!driver.setText(value)) {
            return ExecutorStep.Halt(failedSetTextReason(driver))
        }
        if (driver.isPasswordField()) {
            return ExecutorStep.Halt("PinGate")
        }
        if (driver.readText() != value) {
            return ExecutorStep.Halt(mismatchReason(driver))
        }
        if (!driver.clickSend()) {
            return ExecutorStep.Halt("Failed to click Send")
        }
        return ExecutorStep.PressSend
    }

    private fun failedSetTextReason(driver: NodeDriver): String {
        val diag = driver.diagnosticSummary()
        return if (diag.isBlank()) "Failed to set reply text" else "Failed to set reply text ($diag)"
    }

    private fun mismatchReason(driver: NodeDriver): String {
        val diag = driver.diagnosticSummary()
        return if (diag.isBlank()) {
            "Reply field verification mismatch — Send aborted"
        } else {
            "Reply field verification mismatch ($diag) — Send aborted"
        }
    }
}
