package com.handsfree.exec

import com.handsfree.core.engine.FlowDefinition
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.ParsedFlow
import com.handsfree.core.engine.Step
import com.handsfree.core.engine.VerifiedMetadata
import com.handsfree.core.model.InputField
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ParseNode
import com.handsfree.core.parse.ParsedOption
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.ScreenParser
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataBalanceDeskTest {

    @After
    fun tearDown() {
        FlowCoordinator.registerDismissHandler(null)
        FlowCoordinator.stop(allowDismiss = false)
        UssdExecutorService.activeRunner = null
    }

    private fun loadBundledFlow(): ParsedFlow {
        val assetFile = File("src/main/assets/${FlowLoader.DATA_BALANCE_ASSET}").let { candidate ->
            if (candidate.exists()) candidate else File("app/src/main/assets/${FlowLoader.DATA_BALANCE_ASSET}")
        }
        val raw = assetFile.readText(Charsets.UTF_8)
        val parsed = FlowLoader.parseJson(raw)
        assertTrue("Expected Success but got $parsed", parsed is FlowParseResult.Success)
        return (parsed as FlowParseResult.Success).flow
    }

    private fun dialogTree(body: String, withReplyField: Boolean, vararg buttonLabels: String): ParseNode {
        val children = mutableListOf(ParseNode(className = "android.widget.TextView", text = body))
        if (withReplyField) {
            children += ParseNode(className = "android.widget.EditText", isEditable = true, isPassword = false)
        }
        for (btn in buttonLabels) {
            children += ParseNode(className = "android.widget.Button", text = btn)
        }
        return ParseNode(className = "android.widget.FrameLayout", children = children)
    }

    @Test
    fun `bundled data balance asset parses through FlowParser with verified block intact`() {
        val flow = loadBundledFlow()
        assertEquals("mtn-gh-data-balance", flow.id)
        assertEquals("MTN Ghana", flow.network)
        assertEquals("*138#", flow.entry)
        assertEquals("supervisor", flow.verified.by)
        assertEquals("2026-11-28", flow.verified.date)
        assertEquals("samsung SM-A175F / Android 17", flow.verified.device)
        assertEquals(2, flow.definition.steps.size)
    }

    @Test
    fun `scripted replay of real 138 screens emits TypeKey(#) then TypeKey(6) then Done and clears activeRunner`() {
        val flow = loadBundledFlow()
        assertNull(UssdExecutorService.activeRunner)

        var now = 1_000L
        val started = FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true }
        assertTrue(started)
        assertNotNull(UssdExecutorService.activeRunner)

        val page1 = ScreenParser.parse(
            dialogTree(
                body = """
                    Welcome to the Bundle Portal. Please select an option
                    1.  Data Bundle
                    2.  Midnight Bundles
                    3.  Kokrokoo Bundle
                    #. More
                """.trimIndent(),
                withReplyField = true,
                "Cancel",
                "Send",
            ),
            sourcePackage = "com.android.phone",
        )
        assertEquals(ScreenClass.Menu, page1.screenClass)

        val page2 = ScreenParser.parse(
            dialogTree(
                body = """
                    4.  Social Media Bundles
                    5.  Video Bundles
                    6.  Check Bundle Balance
                    7.  IDD Bundles
                    8.  SMS Bundles
                    #. More
                    0.  Back
                """.trimIndent(),
                withReplyField = true,
                "Cancel",
                "Send",
            ),
            sourcePackage = "com.android.phone",
        )
        assertEquals(ScreenClass.Menu, page2.screenClass)

        val terminal = ScreenParser.parse(
            dialogTree(
                body = "Dear Customer, you don't have any active bundles available in this category.",
                withReplyField = false,
                "OK",
            ),
            sourcePackage = "com.android.phone",
        )
        assertEquals(ScreenClass.Result, terminal.screenClass)

        // Drive each screen twice for StabilityTracker stabilization
        val dismissedButtons = mutableListOf<String>()
        FlowCoordinator.registerDismissHandler { screen ->
            StepExecutor.dismiss(
                screen,
                object : NodeDriver {
                    override fun isPasswordField() = false
                    override fun setText(value: String) = false
                    override fun readText(): String? = null
                    override fun clickSend() = false
                    override fun clickCancel(): Boolean {
                        dismissedButtons += "Cancel"
                        return true
                    }
                    override fun clickOk(): Boolean {
                        dismissedButtons += "OK"
                        return true
                    }
                },
            )
        }

        now = 1_100L
        assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(page1, now))
        now = 1_200L
        assertEquals(ExecutorStep.TypeKey("#"), FlowCoordinator.onScreen(page1, now))
        assertNotNull(UssdExecutorService.activeRunner)

        now = 2_000L
        assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(page2, now))
        now = 2_100L
        assertEquals(ExecutorStep.TypeKey("6"), FlowCoordinator.onScreen(page2, now))
        assertNotNull(UssdExecutorService.activeRunner)

        now = 3_000L
        assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(terminal, now))
        now = 3_100L
        assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(terminal, now))

        // activeRunner cleared and Result dialog dismissed on Done
        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)
        assertEquals(listOf("OK"), dismissedButtons)

        val logText = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertTrue(logText.contains("entry=*138#"))
        assertTrue(logText.contains("class=DIAL"))
        assertTrue(logText.contains("key=<dial>"))
        assertTrue(logText.contains("key=#"))
        assertTrue(logText.contains("key=6"))
        assertTrue(logText.contains("class=Result"))
        assertTrue(logText.contains("key=<cancel>"))
        assertFalse(logText.contains("Dear Customer"))
    }

    @Test
    fun `if terminal screen classifies as Unknown the runner halts NoRule, clears activeRunner, and leaves dialog alone`() {
        val flow = loadBundledFlow()
        var dismissInvocations = 0
        FlowCoordinator.registerDismissHandler {
            dismissInvocations++
            true
        }
        var now = 1_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })

        val page1 = ScreenParser.parse(
            dialogTree("Portal\n1. Data\n#. More", true, "Cancel", "Send"),
            "com.android.phone",
        )
        val page2 = ScreenParser.parse(
            dialogTree("6. Check Bundle Balance\n0. Back", true, "Cancel", "Send"),
            "com.android.phone",
        )
        val unknownScreen = ClassifiedScreen(
            screenClass = ScreenClass.Unknown,
            title = "Unrecognized message",
            rawText = "Unrecognized message",
            sourcePackage = "com.android.phone",
        )

        now = 1_100L; FlowCoordinator.onScreen(page1, now)
        now = 1_200L; assertEquals(ExecutorStep.TypeKey("#"), FlowCoordinator.onScreen(page1, now))
        now = 2_000L; FlowCoordinator.onScreen(page2, now)
        now = 2_100L; assertEquals(ExecutorStep.TypeKey("6"), FlowCoordinator.onScreen(page2, now))
        now = 3_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(unknownScreen, now))
        now = 3_100L; assertEquals(ExecutorStep.Halt("NoRule"), FlowCoordinator.onScreen(unknownScreen, now))

        assertNull(UssdExecutorService.activeRunner)
        assertEquals(0, dismissInvocations)
        val logText = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertTrue(logText.contains("class=Unknown"))
        assertTrue(logText.contains("halt=NoRule"))
        assertFalse(logText.contains("<cancel>"))
    }

    @Test
    fun `user stop dismisses Menu dialog with Cancel sentinel while PinGate, Error, and node halt leave dialog untouched`() {
        val flow = loadBundledFlow()
        val clickedButtons = mutableListOf<String>()
        var dismissHandlerCalls = 0
        FlowCoordinator.registerDismissHandler { screen ->
            dismissHandlerCalls++
            StepExecutor.dismiss(
                screen,
                object : NodeDriver {
                    override fun isPasswordField() = false
                    override fun setText(value: String) = false
                    override fun readText(): String? = null
                    override fun clickSend() = false
                    override fun clickCancel(): Boolean {
                        clickedButtons += "Cancel"
                        return true
                    }
                    override fun clickOk(): Boolean {
                        clickedButtons += "OK"
                        return true
                    }
                },
            )
        }

        // 1) User stop on Menu clicks Cancel and logs <cancel>.
        var now = 1_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })
        val menu = ScreenParser.parse(
            dialogTree("1. Data Bundle\n#. More", true, "Cancel", "Send"),
            "com.android.phone",
        )
        now = 1_100L
        assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(menu, now))
        FlowCoordinator.stop("Stopped by user", nowMs = 1_200L)
        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)
        assertEquals(listOf("Cancel"), clickedButtons)
        assertTrue(FlowCoordinator.state.value.logLines.joinToString("\n").contains("key=<cancel>"))

        // 2) PinGate halt leaves dialog completely untouched.
        clickedButtons.clear()
        dismissHandlerCalls = 0
        now = 2_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })
        val pinScreen = ClassifiedScreen(
            screenClass = ScreenClass.Input(isPassword = true),
            title = "Enter MM PIN",
            rawText = "Enter MM PIN",
            inputField = InputField(isPassword = true, hint = "PIN"),
            buttons = listOf("Cancel", "Send"),
            sourcePackage = "com.android.phone",
        )
        now = 2_100L
        FlowCoordinator.onScreen(pinScreen, now)
        now = 2_200L
        assertEquals(ExecutorStep.Halt("PinGate"), FlowCoordinator.onScreen(pinScreen, now))
        assertNull(UssdExecutorService.activeRunner)
        assertEquals(0, dismissHandlerCalls)
        assertTrue(clickedButtons.isEmpty())

        // 3) Error halt and node halt leave dialog untouched; manual stop on Error also refuses dismissal.
        now = 3_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })
        val errorScreen = ClassifiedScreen(
            screenClass = ScreenClass.Error,
            title = "Service temporarily not available",
            rawText = "Service temporarily not available",
            buttons = listOf("Cancel", "Send"),
            sourcePackage = "com.android.phone",
        )
        now = 3_100L
        FlowCoordinator.onScreen(errorScreen, now)
        FlowCoordinator.stop("Stopped by user", nowMs = 3_200L)
        assertNull(UssdExecutorService.activeRunner)
        assertEquals(0, dismissHandlerCalls)
        assertTrue(clickedButtons.isEmpty())

        now = 4_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })
        FlowCoordinator.onNodeHalt(menu, "Failed to click Send", nowMs = 4_100L)
        assertNull(UssdExecutorService.activeRunner)
        assertEquals(0, dismissHandlerCalls)
        assertTrue(clickedButtons.isEmpty())
    }

    @Test
    fun `coordinator session log constrains typedKey and never records TypeText phone number or PIN-like values`() {
        val phoneNumber = "0244987654"
        val pinLikeCode = "4321"
        val flow = ParsedFlow(
            id = "privacy-test-flow",
            network = "MTN Ghana",
            name = "Privacy verification",
            entry = "*170#",
            verified = VerifiedMetadata("supervisor", "2026-11-28", "SM-A175F"),
            timeoutMs = 8_000L,
            maxActions = 12,
            definition = FlowDefinition(
                steps = listOf(
                    Step(typeValue = phoneNumber),
                    Step(expectOption = "Confirm"),
                    Step(typeValue = pinLikeCode),
                ),
            ),
        )
        FlowCoordinator.registerDismissHandler { true }

        var now = 1_000L
        assertTrue(FlowCoordinator.start(flow, nowMs = now, clock = { now }) { true })

        val recipientScreen = ClassifiedScreen(
            screenClass = ScreenClass.Input(isPassword = false),
            title = "Enter recipient number",
            rawText = "Enter recipient number $phoneNumber",
            inputField = InputField(isPassword = false, hint = "Phone"),
            buttons = listOf("Cancel", "Send"),
            sourcePackage = "com.android.phone",
        )
        val confirmMenu = ScreenParser.parse(
            dialogTree("1. Confirm\n2. Cancel", true, "Cancel", "Send"),
            "com.android.phone",
        )
        val verificationCodeScreen = ClassifiedScreen(
            screenClass = ScreenClass.Input(isPassword = false),
            title = "Enter confirmation amount",
            rawText = "Enter confirmation amount $pinLikeCode",
            inputField = InputField(isPassword = false, hint = "Amount"),
            buttons = listOf("Cancel", "Send"),
            sourcePackage = "com.android.phone",
        )
        val resultScreen = ClassifiedScreen(
            screenClass = ScreenClass.Result,
            title = "Thank you for using Mobile Money",
            rawText = "Thank you for using Mobile Money",
            buttons = listOf("OK"),
            sourcePackage = "com.android.phone",
        )

        now = 1_100L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(recipientScreen, now))
        now = 1_200L; assertEquals(ExecutorStep.TypeText(phoneNumber), FlowCoordinator.onScreen(recipientScreen, now))
        now = 2_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(confirmMenu, now))
        now = 2_100L; assertEquals(ExecutorStep.TypeKey("1"), FlowCoordinator.onScreen(confirmMenu, now))
        now = 3_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(verificationCodeScreen, now))
        now = 3_100L; assertEquals(ExecutorStep.TypeText(pinLikeCode), FlowCoordinator.onScreen(verificationCodeScreen, now))
        now = 4_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(resultScreen, now))
        now = 4_100L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(resultScreen, now))

        val formatted = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertFalse(formatted.contains(phoneNumber))
        assertFalse(formatted.contains(pinLikeCode))
        assertTrue(formatted.contains("key=<dial>"))
        assertTrue(formatted.contains("key=1"))
        assertTrue(formatted.contains("key=<cancel>"))
        assertEquals("<dial>", LoggedKey.Dial.value)
        assertEquals("<cancel>", LoggedKey.Cancel.value)
        assertEquals("#", LoggedKey.OptionKey.fromOption(ParsedOption("#", "More")).value)
    }

    @Test
    fun `direct balance query waits past intermediate prompt and finishes cleanly on Credit Balance screen`() {
        var now = 1_000L
        assertTrue(
            FlowCoordinator.startDirect(
                flowId = "telecel-data-balance",
                displayName = "Telecel Data",
                mccMnc = "620-02",
                entryCode = "*126#",
                nowMs = now,
                clock = { now },
            ) { true },
        )

        val waitingPrompt = ClassifiedScreen(
            screenClass = ScreenClass.Unknown,
            title = "",
            rawText = "Your request is being processed. Please wait.",
            buttons = listOf("OK"),
        )
        val creditBalancePrompt = ClassifiedScreen(
            screenClass = ScreenClass.Error, // triggered when title mentions "credit"
            title = "Credit Balance",
            rawText = "Your credit balance is GHS 4.50. Valid till 2027-01-30.",
            buttons = listOf("OK"),
        )

        now = 1_100L; FlowCoordinator.onScreen(waitingPrompt, now)
        now = 1_200L; FlowCoordinator.onScreen(waitingPrompt, now)
        assertTrue(FlowCoordinator.state.value.isRunning)

        now = 2_000L; FlowCoordinator.onScreen(creditBalancePrompt, now)
        now = 2_100L; FlowCoordinator.onScreen(creditBalancePrompt, now)
        assertFalse(FlowCoordinator.state.value.isRunning)
        assertTrue(FlowCoordinator.state.value.statusText.startsWith("Done"))
        assertEquals(
            "Your credit balance is GHS 4.50. Valid till 2027-01-30.",
            FlowCoordinator.state.value.lastResultText,
        )
    }
}
