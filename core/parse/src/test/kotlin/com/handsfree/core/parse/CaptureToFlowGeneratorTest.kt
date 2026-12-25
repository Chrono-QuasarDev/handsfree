package com.handsfree.core.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureToFlowGeneratorTest {

    private fun loadCapture(name: String): ParsedCaptureDump {
        val raw = checkNotNull(this::class.java.getResource("/captures/$name")).readText()
        return CaptureJson.decode(raw)
    }

    @Test
    fun `generates Telecel FSM draft from real capture with amount bounds and result regexes`() {
        val dump = loadCapture("telecel-data-bundles-SM-A175F-2026-12-25.json")
        val draft = CaptureToFlowGenerator.generate(
            dump,
            CaptureFlowOptions(
                id = "telecel-gh-buy-flexi-data",
                name = "Telecel Flexi Data",
                entry = "*700#",
                selectedKeysByStep = mapOf(0 to "1", 1 to "1", 3 to "1", 4 to "1"),
            ),
        )

        assertEquals("620-02", draft.networkMccMnc)
        assertEquals(6, draft.stateCount)
        assertEquals(listOf("amount_ghs"), draft.variableNames)
        assertTrue(draft.unresolvedMenuStates.isEmpty())

        assertTrue(draft.json.contains("\"Buy Data\""))
        assertTrue(draft.json.contains("\"Flexi\""))
        assertTrue(draft.json.contains("\"min\": 0.02"))
        assertTrue(draft.json.contains("\"max\": 999.99"))
        assertTrue(draft.json.contains("\"Pay with Airtime\""))
        assertTrue(draft.json.contains("\"marksFinancialCommit\": true"))
        assertTrue(draft.json.contains("\"parseResult\""))
        assertTrue(draft.json.contains("\"bundle\""))
        assertTrue(draft.json.contains("\"validity\""))
        assertTrue(!draft.json.contains("GHS0.1 gives you"))
    }

    @Test
    fun `flags unresolved menu choices when capture did not record selected keys`() {
        val dump = loadCapture("telecel-data-bundles-SM-A175F-2026-12-25.json")
        val draft = CaptureToFlowGenerator.generate(dump)

        assertEquals("620-02", draft.networkMccMnc)
        assertEquals(listOf("root", "step_1", "step_3", "step_4"), draft.unresolvedMenuStates)
        assertTrue(draft.json.contains("Review choice"))
    }
}
