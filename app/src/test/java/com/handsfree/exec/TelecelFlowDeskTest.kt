package com.handsfree.exec

import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.parse.CaptureJson
import com.handsfree.core.parse.ScreenParser
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelecelFlowDeskTest {

    @After
    fun tearDown() {
        FlowCoordinator.registerDismissHandler(null)
        FlowCoordinator.stop(allowDismiss = false)
        UssdExecutorService.activeRunner = null
    }

    private fun loadTelecelAsset(): String {
        val asset = File("src/main/assets/${FlowLoader.TELECEL_FLEXI_ASSET}").let {
            if (it.exists()) it else File("app/src/main/assets/${FlowLoader.TELECEL_FLEXI_ASSET}")
        }
        return asset.readText(Charsets.UTF_8)
    }

    private fun loadTelecelCapture(): String {
        val fixture = File("../core/parse/src/test/resources/captures/telecel-data-bundles-SM-A175F-2026-12-25.json").let {
            if (it.exists()) it else File("core/parse/src/test/resources/captures/telecel-data-bundles-SM-A175F-2026-12-25.json")
        }
        return fixture.readText(Charsets.UTF_8)
    }

    @Test
    fun `bundled Telecel FSM asset replays real 7-frame capture end-to-end through FlowCoordinator`() {
        val parsed = FlowLoader.parseFsmJson(loadTelecelAsset())
        assertTrue("Expected Success but got $parsed", parsed is FsmParseResult.Success)
        val flow = (parsed as FsmParseResult.Success).flow
        assertEquals("620-02", flow.networkMccMnc)
        assertEquals("*700#", flow.entry)

        val dump = CaptureJson.decode(loadTelecelCapture())
        val frames = dump.effectiveFrames().map { ScreenParser.parse(it.root, dump.sourcePackage) }

        var dismissCalls = 0
        FlowCoordinator.registerDismissHandler {
            dismissCalls++
            true
        }

        var now = 1_000L
        assertTrue(
            FlowCoordinator.startFsm(
                flow = flow,
                variables = mapOf("amount_ghs" to "0.1"),
                nowMs = now,
                clock = { now },
            ) { true }
        )
        assertNotNull(UssdExecutorService.activeRunner)

        // Frame 0: spinner
        now = 1_100L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[0], now))
        // Frame 1: Telecel Data Bundles root menu (with 8. Borrow Credit)
        now = 1_200L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[1], now))
        now = 1_300L; assertEquals(ExecutorStep.TypeKey("1"), FlowCoordinator.onScreen(frames[1], now))
        // Frame 2: Flexi menu
        now = 2_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[2], now))
        now = 2_100L; assertEquals(ExecutorStep.TypeKey("1"), FlowCoordinator.onScreen(frames[2], now))
        // Frame 3: Enter amount GHs
        now = 3_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[3], now))
        now = 3_100L; assertEquals(ExecutorStep.TypeText("0.1"), FlowCoordinator.onScreen(frames[3], now))
        // Frame 4: Select preferred bundle
        now = 4_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[4], now))
        now = 4_100L; assertEquals(ExecutorStep.TypeKey("1"), FlowCoordinator.onScreen(frames[4], now))
        // Frame 5: Pay with Airtime
        now = 5_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[5], now))
        now = 5_100L; assertEquals(ExecutorStep.TypeKey("1"), FlowCoordinator.onScreen(frames[5], now))
        // Frame 6: Result (must NOT auto-dismiss!)
        now = 6_000L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[6], now))
        now = 6_100L; assertEquals(ExecutorStep.NoOp, FlowCoordinator.onScreen(frames[6], now))

        assertNull(UssdExecutorService.activeRunner)
        assertFalse(FlowCoordinator.state.value.isRunning)
        assertEquals(0, dismissCalls)
        val status = FlowCoordinator.state.value.statusText
        assertTrue("Expected parsed summary in statusText: $status", status.contains("6 MB"))
        assertTrue("Expected amount in statusText: $status", status.contains("0.1"))
        assertTrue("Expected validity in statusText: $status", status.contains("1 day"))
        assertEquals(
            "You have purchased 6 MB @GHs0.1 valid for 1 day.",
            FlowCoordinator.state.value.lastResultText,
        )
        assertEquals(6_100L, FlowCoordinator.state.value.lastResultTimestampMs)
        val logText = FlowCoordinator.state.value.logLines.joinToString("\n")
        assertFalse(logText.contains("You have purchased"))
    }

    @Test
    fun `invalid Telecel amount is rejected before dialing`() {
        val flow = (FlowLoader.parseFsmJson(loadTelecelAsset()) as FsmParseResult.Success).flow
        var dialed = false
        val started = FlowCoordinator.startFsm(
            flow = flow,
            variables = mapOf("amount_ghs" to "0.01"),
        ) {
            dialed = true
            true
        }
        assertFalse(started)
        assertFalse(dialed)
        assertTrue(FlowCoordinator.state.value.statusText.contains("Invalid input"))
    }
}
