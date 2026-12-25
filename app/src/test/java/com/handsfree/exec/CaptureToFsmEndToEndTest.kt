package com.handsfree.exec

import com.handsfree.capture.CaptureSession
import com.handsfree.capture.RawNode
import com.handsfree.core.engine.FsmFlowEngine
import com.handsfree.core.engine.FsmFlowJson
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.engine.FsmResult
import com.handsfree.core.parse.CaptureFlowOptions
import com.handsfree.core.parse.CaptureJson
import com.handsfree.core.parse.CaptureToFlowGenerator
import com.handsfree.core.parse.ScreenClass
import com.handsfree.core.parse.ScreenParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureToFsmEndToEndTest {

    @Test
    fun `real Telecel capture auto-generates valid FSM JSON that replays end-to-end through ScreenParser and FsmFlowEngine`() {
        val fixture = File("../core/parse/src/test/resources/captures/telecel-data-bundles-SM-A175F-2026-12-25.json").let {
            if (it.exists()) it else File("core/parse/src/test/resources/captures/telecel-data-bundles-SM-A175F-2026-12-25.json")
        }
        val dump = CaptureJson.decode(fixture.readText(Charsets.UTF_8))

        val draft = CaptureToFlowGenerator.generate(
            dump,
            CaptureFlowOptions(
                id = "telecel-gh-buy-flexi-data",
                name = "Telecel Flexi Data",
                entry = "*700#",
                selectedKeysByStep = mapOf(0 to "1", 1 to "1", 3 to "1", 4 to "1"),
            ),
        )
        assertTrue(draft.unresolvedMenuStates.isEmpty())

        val parsed = FsmFlowJson.parse(draft.json)
        assertTrue("Generated FSM JSON failed validation: $parsed", parsed is FsmParseResult.Success)
        val flow = (parsed as FsmParseResult.Success).flow

        var now = 0L
        val engine = FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "0.1"), clock = { now })
        assertTrue(engine.preflightErrors().isEmpty())

        val screens = dump.effectiveFrames()
            .map { ScreenParser.parse(it.root, dump.sourcePackage) }
            .filter { it.screenClass != ScreenClass.Transient }

        val results = screens.map { screen ->
            now += 1_000L
            engine.onScreen(screen.toUssdScreen())
        }

        assertEquals(FsmResult.TapOption("root", "Buy Data", 1), results[0])
        assertEquals(FsmResult.TapOption("step_1", "Flexi", 1), results[1])
        assertEquals(FsmResult.TypeText("step_2", "0.1"), results[2])
        assertEquals(FsmResult.TapOption("step_3", "6 MB - 1 day", 1), results[3])
        assertEquals(FsmResult.TapOption("step_4", "Pay with Airtime", 1), results[4])

        val completed = results[5] as FsmResult.Completed
        assertEquals("6 MB", completed.extracted["bundle"])
        assertEquals("0.1", completed.extracted["amount"])
        assertEquals("1 day", completed.extracted["validity"])
    }

    @Test
    fun `CaptureSession records non-password option keys and strictly refuses PIN frames`() {
        val session = CaptureSession()
        session.arm(
            nowMs = 1_000L,
            capturedAt = "2026-12-25T18:00:00Z",
            deviceModel = "samsung SM-A175F",
            androidVersion = "17",
            entryCode = "*700#",
        )
        val menu = RawNode(
            className = "android.widget.FrameLayout",
            text = null,
            contentDescription = null,
            hintText = null,
            isPassword = false,
            isEditable = false,
            isClickable = false,
            children = listOf(
                RawNode("android.widget.TextView", "Telecel Data Bundles\n1. Buy Data", null, null, false, false, false),
                RawNode("android.widget.EditText", null, null, null, false, true, true),
            ),
        )
        session.onEvent(menu, "com.android.phone", "android.app.AlertDialog", 1_500L)
        val updated = session.recordUserInput("1", isPasswordEvent = false, nowMs = 2_000L)
        assertEquals("*700#", updated?.entryCode)
        assertEquals("1", updated?.frames?.last()?.selectedOptionKey)

        // PIN screen must refuse recording any keystroke.
        val pin = RawNode(
            className = "android.widget.FrameLayout",
            text = null,
            contentDescription = null,
            hintText = null,
            isPassword = false,
            isEditable = false,
            isClickable = false,
            children = listOf(
                RawNode("android.widget.TextView", "Enter MM PIN", null, null, false, false, false),
                RawNode("android.widget.EditText", null, null, null, false, true, true),
            ),
        )
        session.onEvent(pin, "com.android.phone", "android.app.AlertDialog", 3_000L)
        assertNull(session.recordUserInput("1234", isPasswordEvent = false, nowMs = 3_500L))
        assertNull(session.currentDump()?.frames?.last()?.userInput)
        assertNull(session.currentDump()?.frames?.last()?.selectedOptionKey)
    }
}
