package com.handsfree.exec

import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.ParsedFlow
import com.handsfree.core.parse.ClassifiedScreen
import com.handsfree.core.parse.ParseNode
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

        // activeRunner cleared on Done
        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)

        val logText = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertTrue(logText.contains("entry=*138#"))
        assertTrue(logText.contains("key=#"))
        assertTrue(logText.contains("key=6"))
        assertTrue(logText.contains("class=Result"))
        assertFalse(logText.contains("Dear Customer"))
    }

    @Test
    fun `if terminal screen classifies as Unknown the runner halts NoRule and clears activeRunner`() {
        val flow = loadBundledFlow()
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
        val logText = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertTrue(logText.contains("class=Unknown"))
        assertTrue(logText.contains("halt=NoRule"))
    }

    @Test
    fun `activeRunner clears after node halt or manual stop`() {
        val flow = loadBundledFlow()
        assertTrue(FlowCoordinator.start(flow, nowMs = 1_000L) { true })
        assertNotNull(UssdExecutorService.activeRunner)

        FlowCoordinator.onNodeHalt(
            ClassifiedScreen(ScreenClass.Menu, "Menu", "Menu"),
            "Failed to click Send",
            nowMs = 1_500L,
        )
        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)

        assertTrue(FlowCoordinator.start(flow, nowMs = 2_000L) { true })
        assertNotNull(UssdExecutorService.activeRunner)
        FlowCoordinator.stop("Stopped by user", nowMs = 2_500L)
        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)
    }
}
