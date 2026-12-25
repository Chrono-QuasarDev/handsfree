package com.handsfree.exec

import com.handsfree.core.engine.FlowDefinition
import com.handsfree.core.engine.FlowEngine
import com.handsfree.core.engine.Step
import com.handsfree.core.model.EngineResult
import com.handsfree.core.model.HaltReason
import com.handsfree.core.model.InputField
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ParsedOption
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.StabilityTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionPlannerTest {

    private fun menuScreen(vararg options: Pair<String, String>) = ClassifiedScreen(
        screenClass = ScreenClass.Menu,
        title = "Select option",
        rawText = "Select option",
        options = options.map { ParsedOption(it.first, it.second) },
        inputField = InputField(isPassword = false, hint = null),
        buttons = listOf("Cancel", "Send"),
        sourcePackage = "com.android.phone",
    )

    private fun inputScreen(isPassword: Boolean = false) = ClassifiedScreen(
        screenClass = ScreenClass.Input(isPassword = isPassword),
        title = "Enter value",
        rawText = "Enter value",
        inputField = InputField(isPassword = isPassword, hint = null),
        buttons = listOf("Cancel", "Send"),
        sourcePackage = "com.android.phone",
    )

    @Test
    fun `TapOption is refused on Result, Error, Transient, Unknown, and Input screens`() {
        val tap = EngineResult.Action.TapOption("Data Bundle")
        for (kind in listOf(ScreenClass.Result, ScreenClass.Error, ScreenClass.Transient, ScreenClass.Unknown)) {
            val screen = ClassifiedScreen(kind, "Body", "Body")
            assertTrue(ActionPlanner.plan(tap, screen) is ExecutorStep.Halt)
        }
        assertTrue(ActionPlanner.plan(tap, inputScreen(isPassword = false)) is ExecutorStep.Halt)
    }

    @Test
    fun `TypeText is refused on Menu screen and on password field`() {
        val type = EngineResult.Action.TypeText("100")
        assertTrue(ActionPlanner.plan(type, menuScreen("1" to "Data Bundle")) is ExecutorStep.Halt)

        val pinHalt = ActionPlanner.plan(type, inputScreen(isPassword = true))
        assertEquals(ExecutorStep.Halt("PinGate"), pinHalt)
    }

    @Test
    fun `TapOption whose label is missing or ambiguous halts with no keystrokes`() {
        val screen = menuScreen("1" to "Data Bundle", "2" to "Midnight Bundles")
        assertTrue(ActionPlanner.plan(EngineResult.Action.TapOption("Check Balance"), screen) is ExecutorStep.Halt)

        val dupScreen = menuScreen("1" to "Cash Out", "2" to "Cash Out")
        assertTrue(ActionPlanner.plan(EngineResult.Action.TapOption("Cash Out"), dupScreen) is ExecutorStep.Halt)
    }

    @Test
    fun `Result screen with # for next never produces a paging step`() {
        val receipt = ClassifiedScreen(
            screenClass = ScreenClass.Result,
            title = "You have sent GHS 0.50\n# for next",
            rawText = "You have sent GHS 0.50\n# for next",
            options = listOf(ParsedOption("#", "for next")),
            inputField = InputField(isPassword = false, hint = null),
        )
        assertTrue(ActionPlanner.plan(EngineResult.Action.TapOption("for next"), receipt) is ExecutorStep.Halt)
    }

    @Test
    fun `Halted and Done produce NoOp`() {
        val screen = menuScreen("1" to "Data Bundle")
        assertEquals(ExecutorStep.NoOp, ActionPlanner.plan(EngineResult.Done, screen))
        assertEquals(ExecutorStep.NoOp, ActionPlanner.plan(EngineResult.Halted(HaltReason.PinGate), screen))
    }

    @Test
    fun `TapOption resolves exact key from current screen including # and 99`() {
        val bundleScreen = menuScreen("1" to "Data Bundle", "2" to "Midnight Bundles", "#" to "More")
        assertEquals(
            ExecutorStep.TypeKey("1"),
            ActionPlanner.plan(EngineResult.Action.TapOption("Data Bundle"), bundleScreen),
        )
        assertEquals(
            ExecutorStep.TypeKey("#"),
            ActionPlanner.plan(EngineResult.Action.TapOption("More"), bundleScreen),
        )

        val wideMoreScreen = menuScreen("1" to "Bundles", "99" to "More")
        assertEquals(
            ExecutorStep.TypeKey("99"),
            ActionPlanner.plan(EngineResult.Action.TapOption("More"), wideMoreScreen),
        )
    }

    @Test
    fun `Transient screen produces NoOp and budget exhaustion halts with Timeout`() {
        val engine = FlowEngine(FlowDefinition(listOf(Step(expectOption = "Data Bundle"))))
        val runner = FlowRunner(
            flowId = "test_flow",
            entryCode = "*138#",
            engine = engine,
            stabilityTracker = StabilityTracker(maxSessionMs = 60_000L),
        )

        val transient = ClassifiedScreen(ScreenClass.Transient, "USSD code running…", "USSD code running…")
        assertEquals(ExecutorStep.NoOp, runner.onScreen(transient, nowMs = 1_000L))

        val menu = menuScreen("1" to "Data Bundle")
        assertEquals(ExecutorStep.Halt("Timeout"), runner.onScreen(menu, nowMs = 62_000L))
    }

    @Test
    fun `DialGuard rejects invalid USSD codes and enforces single dial per invocation`() {
        val guard = DialGuard()
        for (bad in listOf("138#", "*138", "*138 abc#", "tel:*138#", "")) {
            assertFalse("Should reject $bad", guard.isValidEntry(bad))
            assertFalse(guard.tryAcquireDial(bad))
        }
        assertTrue(guard.tryAcquireDial("*138#"))
        assertFalse("Second dial in same session must be refused", guard.tryAcquireDial("*138#"))
    }

    @Test
    fun `SessionLog never logs reply field contents or recipient phone numbers`() {
        val log = SessionLog()
        val engine = FlowEngine(FlowDefinition(listOf(Step(typeValue = "0244123456"))))
        val runner = FlowRunner("momo_send", "*170#", engine, sessionLog = log)
        val screen = ClassifiedScreen(
            screenClass = ScreenClass.Input(isPassword = false),
            title = "Enter recipient number",
            rawText = "Enter recipient number 0244123456",
            inputField = InputField(isPassword = false, hint = "Phone"),
        )

        assertEquals(ExecutorStep.NoOp, runner.onScreen(screen, nowMs = 1_000L))
        assertEquals(ExecutorStep.TypeText("0244123456"), runner.onScreen(screen, nowMs = 1_200L))

        val formatted = log.entries.joinToString("\n") { it.formatLine() }
        assertFalse(formatted.contains("0244123456"))
        assertTrue(formatted.contains("flow=momo_send"))
        assertTrue(formatted.contains("entry=*170#"))
    }

    @Test
    fun `FlowRunner never acts twice on repeated identical screen hashes`() {
        val engine = FlowEngine(
            FlowDefinition(
                listOf(
                    Step(expectOption = "Data Bundle"),
                    Step(expectOption = "Midnight Bundles"),
                )
            )
        )
        val runner = FlowRunner("mtn_data", "*138#", engine)
        val screen = menuScreen("1" to "Data Bundle", "2" to "Midnight Bundles")

        assertEquals(ExecutorStep.NoOp, runner.onScreen(screen, nowMs = 1_000L))
        assertEquals(ExecutorStep.TypeKey("1"), runner.onScreen(screen, nowMs = 1_200L))
        // Repeated events with the same structure hash (e.g., self-triggered keystroke) must be ignored.
        assertEquals(ExecutorStep.NoOp, runner.onScreen(screen, nowMs = 1_300L))
        assertEquals(ExecutorStep.NoOp, runner.onScreen(screen, nowMs = 1_400L))
    }

    @Test
    fun `StepExecutor verifies typed text before clicking Send and aborts on mismatch or password`() {
        var storedText: String? = null
        var sendClicked = false
        val goodDriver = object : NodeDriver {
            override fun isPasswordField() = false
            override fun setText(value: String): Boolean {
                storedText = value
                return true
            }
            override fun readText(): String? = storedText
            override fun clickSend(): Boolean {
                sendClicked = true
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
        }

        val ok = StepExecutor.execute(ExecutorStep.TypeKey("1"), goodDriver)
        assertEquals(ExecutorStep.PressSend, ok)
        assertEquals("1", storedText)
        assertTrue(sendClicked)

        var mismatchSendClicked = false
        val staleDriver = object : NodeDriver {
            override fun isPasswordField() = false
            override fun setText(value: String) = true
            override fun readText() = ""
            override fun clickSend(): Boolean {
                mismatchSendClicked = true
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
        }
        assertTrue(StepExecutor.execute(ExecutorStep.TypeKey("1"), staleDriver) is ExecutorStep.Halt)
        assertFalse(mismatchSendClicked)

        val pinDriver = object : NodeDriver {
            override fun isPasswordField() = true
            override fun setText(value: String) = true
            override fun readText() = "1234"
            override fun clickSend() = true
            override fun clickCancel() = false
            override fun clickOk() = false
        }
        assertEquals(ExecutorStep.Halt("PinGate"), StepExecutor.execute(ExecutorStep.TypeText("1234"), pinDriver))
    }

    @Test
    fun `StepExecutor dismiss clicks Cancel or OK only on Menu, plain Input, and Result screens`() {
        class RecordingDriver(
            private val password: Boolean = false,
            private val hasCancel: Boolean = true,
            private val hasOk: Boolean = false,
        ) : NodeDriver {
            var cancelClicks = 0
            var okClicks = 0
            override fun isPasswordField() = password
            override fun setText(value: String) = false
            override fun readText(): String? = null
            override fun clickSend() = false
            override fun clickCancel(): Boolean {
                if (!hasCancel) return false
                cancelClicks++
                return true
            }
            override fun clickOk(): Boolean {
                if (!hasOk) return false
                okClicks++
                return true
            }
        }

        val menuDriver = RecordingDriver(hasCancel = true)
        assertTrue(StepExecutor.dismiss(menuScreen("1" to "Data"), menuDriver))
        assertEquals(1, menuDriver.cancelClicks)
        assertEquals(0, menuDriver.okClicks)

        val plainInputDriver = RecordingDriver(hasCancel = true)
        assertTrue(StepExecutor.dismiss(inputScreen(isPassword = false), plainInputDriver))
        assertEquals(1, plainInputDriver.cancelClicks)

        val okResultDriver = RecordingDriver(hasCancel = false, hasOk = true)
        val resultScreen = ClassifiedScreen(ScreenClass.Result, "Done", "Done", buttons = listOf("OK"))
        assertTrue(StepExecutor.dismiss(resultScreen, okResultDriver))
        assertEquals(1, okResultDriver.okClicks)
        assertEquals(0, okResultDriver.cancelClicks)

        val cancelResultDriver = RecordingDriver(hasCancel = true, hasOk = false)
        assertTrue(StepExecutor.dismiss(resultScreen, cancelResultDriver))
        assertEquals(1, cancelResultDriver.cancelClicks)

        // Never dismiss PinGate, Error, Unknown, Transient, or any screen with a live password field.
        for (unsafeScreen in listOf(
            inputScreen(isPassword = true),
            ClassifiedScreen(ScreenClass.Error, "Failed", "Failed", buttons = listOf("Cancel")),
            ClassifiedScreen(ScreenClass.Unknown, "?", "?", buttons = listOf("Cancel")),
            ClassifiedScreen(ScreenClass.Transient, "Running", "Running"),
        )) {
            val driver = RecordingDriver(hasCancel = true, hasOk = true)
            assertFalse("Must refuse dismiss on ${unsafeScreen.screenClass}", StepExecutor.dismiss(unsafeScreen, driver))
            assertEquals(0, driver.cancelClicks)
            assertEquals(0, driver.okClicks)
        }

        val livePinDriver = RecordingDriver(password = true, hasCancel = true, hasOk = true)
        assertFalse(StepExecutor.dismiss(menuScreen("1" to "Data"), livePinDriver))
        assertEquals(0, livePinDriver.cancelClicks)
        assertEquals(0, livePinDriver.okClicks)
    }

    @Test
    fun `TypingSession tolerates transient null readbacks and retries setText cleanly before pressing Send`() {
        var readCalls = 0
        var setCalls = 0
        var sendClicks = 0
        val delayedCacheDriver = object : NodeDriver {
            override fun isPasswordField() = false
            override fun setText(value: String): Boolean {
                setCalls++
                return true
            }
            override fun readText(): String? {
                readCalls++
                return if (readCalls >= 3) "#" else null
            }
            override fun clickSend(): Boolean {
                sendClicks++
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
        }

        val session = StepExecutor.beginTyping(ExecutorStep.TypeKey("#"))!!
        assertEquals(StepProgress.PendingVerification, session.start(delayedCacheDriver))
        assertEquals(0, sendClicks)
        assertEquals(StepProgress.PendingVerification, session.pollNext(delayedCacheDriver))
        assertEquals(0, sendClicks)
        assertEquals(StepProgress.Done(ExecutorStep.PressSend), session.pollNext(delayedCacheDriver))
        assertEquals(1, sendClicks)
        assertEquals(1, setCalls)

        // Initial keystroke dropped -> attempt 3 retries setText and succeeds.
        var retryText: String? = null
        var retrySetCalls = 0
        var retrySends = 0
        val retryDriver = object : NodeDriver {
            override fun isPasswordField() = false
            override fun setText(value: String): Boolean {
                retrySetCalls++
                if (retrySetCalls >= 2) retryText = value
                return true
            }
            override fun readText(): String? = retryText
            override fun clickSend(): Boolean {
                retrySends++
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
        }
        val retrySession = StepExecutor.beginTyping(ExecutorStep.TypeKey("#"))!!
        assertEquals(StepProgress.PendingVerification, retrySession.start(retryDriver))
        assertEquals(StepProgress.PendingVerification, retrySession.pollNext(retryDriver))
        assertEquals(StepProgress.Done(ExecutorStep.PressSend), retrySession.pollNext(retryDriver))
        assertEquals(2, retrySetCalls)
        assertEquals(1, retrySends)
    }

    @Test
    fun `TypingSession halts with safe diagnostics on persistent mismatch and halts PinGate immediately if password appears`() {
        var sendClicks = 0
        val stuckDriver = object : NodeDriver {
            override fun isPasswordField() = false
            override fun setText(value: String) = true
            override fun readText(): String? = null
            override fun clickSend(): Boolean {
                sendClicks++
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
            override fun diagnosticSummary() = "len=null,focused=true,editable=true,setTextAction=true"
        }
        val session = StepExecutor.beginTyping(ExecutorStep.TypeText("0244987654"))!!
        var progress = session.start(stuckDriver)
        while (progress is StepProgress.PendingVerification) {
            progress = session.pollNext(stuckDriver)
        }
        assertTrue(progress is StepProgress.Done)
        val halt = (progress as StepProgress.Done).step as ExecutorStep.Halt
        assertTrue(halt.reason.contains("len=null,focused=true"))
        assertFalse(halt.reason.contains("0244987654"))
        assertEquals(0, sendClicks)

        // Transitioning to a password field during verification must immediately halt PinGate.
        var pw = false
        var setCalls = 0
        val pinRaceDriver = object : NodeDriver {
            override fun isPasswordField() = pw
            override fun setText(value: String): Boolean {
                setCalls++
                return true
            }
            override fun readText(): String? = null
            override fun clickSend(): Boolean {
                sendClicks++
                return true
            }
            override fun clickCancel() = false
            override fun clickOk() = false
        }
        val pinSession = StepExecutor.beginTyping(ExecutorStep.TypeKey("#"))!!
        assertEquals(StepProgress.PendingVerification, pinSession.start(pinRaceDriver))
        pw = true
        assertEquals(StepProgress.Done(ExecutorStep.Halt("PinGate")), pinSession.pollNext(pinRaceDriver))
        assertEquals(0, sendClicks)
        assertEquals(1, setCalls)
    }
}
