package com.handsfree.core.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenParserTest {

    private fun loadCapture(name: String): ParsedCaptureDump {
        val raw = checkNotNull(this::class.java.getResource("/captures/$name")).readText()
        return CaptureJson.decode(raw)
    }

    @Test
    fun `real bundle portal capture replays all 14 frames without throwing and classifies each correctly`() {
        val dump = loadCapture("mtn-138-bundle-portal-SM-A175F-2026-11-28.json")
        val frames = dump.effectiveFrames()
        assertEquals(14, frames.size)

        val parsed = frames.map { ScreenParser.parse(it.root, dump.sourcePackage) }

        for (idx in listOf(0, 2, 8, 12)) {
            assertEquals("Frame $idx should be Transient", ScreenClass.Transient, parsed[idx].screenClass)
        }
        assertEquals(ScreenClass.Result, parsed[1].screenClass)
        assertNull(parsed[1].inputField)

        assertEquals(ScreenClass.Menu, parsed[3].screenClass)
        assertEquals("Welcome to the Bundle Portal. Please select an option", parsed[3].title)
        assertEquals(
            listOf(
                ParsedOption("1", "Data Bundle"),
                ParsedOption("2", "Midnight Bundles"),
                ParsedOption("3", "Kokrokoo Bundle"),
                ParsedOption("#", "More"),
            ),
            parsed[3].options,
        )

        assertEquals(ScreenClass.Menu, parsed[4].screenClass)
        assertEquals(ScreenClass.Menu, parsed[5].screenClass)
        assertEquals(listOf("1", "2", "3", "4", "#", "0"), parsed[5].options.map { it.key })
        assertEquals("GHC 3 (406.89MB)", parsed[5].options[3].label)

        // Credit-offer trap must classify as Error, never Menu.
        assertEquals(ScreenClass.Error, parsed[7].screenClass)

        assertEquals(ScreenClass.Menu, parsed[9].screenClass)
        assertEquals(listOf("1", "2", "3", "4", "5", "#"), parsed[9].options.map { it.key })
        assertEquals("Financial", parsed[9].options[4].label)
        assertEquals("for next", parsed[9].options[5].label)

        assertEquals(ScreenClass.Menu, parsed[10].screenClass)
        assertEquals(
            listOf(
                ParsedOption("1", "Yes"),
                ParsedOption("2", "No"),
                ParsedOption("0", "Back"),
            ),
            parsed[10].options,
        )

        assertEquals(ScreenClass.Result, parsed[11].screenClass)
        assertNull(parsed[11].inputField)
    }

    @Test
    fun `legacy single-frame spinner fixture loads and classifies as Transient`() {
        val dump = loadCapture("mtn-ussd-running-spinner-SM-A175F-2026-11-28.json")
        val frames = dump.effectiveFrames()
        assertEquals(1, frames.size)
        val classified = ScreenParser.parse(frames[0].root, dump.sourcePackage)
        assertEquals(ScreenClass.Transient, classified.screenClass)
    }

    @Test
    fun `credit offer text with numbered options classifies as Error`() {
        val text = """
            Uh oh. You don't have enough balance to complete your purchase.
            You'll be offered an advance if you're eligible

            1. Accept
            2. Cancel
            0. Back
        """.trimIndent()
        val root = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = text),
                ParseNode(className = "android.widget.EditText", isEditable = true),
            ),
        )
        val classified = ScreenParser.parse(root)
        assertEquals(ScreenClass.Error, classified.screenClass)
    }

    @Test
    fun `key with empty label is dropped and unkeyed lines stay body text`() {
        val extracted = OptionExtractor.extract("Bank Account\nSelect item\n7)\n1. Transfer")
        assertEquals("Bank Account\nSelect item", extracted.title)
        assertEquals(listOf(ParsedOption("1", "Transfer")), extracted.options)
    }

    @Test
    fun `plain reply prompt without options classifies as non-password Input`() {
        val root = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "PIN or 2 to cancel."),
                ParseNode(className = "android.widget.EditText", isEditable = true, isPassword = false),
                ParseNode(className = "android.widget.Button", text = "Send"),
            ),
        )
        val classified = ScreenParser.parse(root)
        assertEquals(ScreenClass.Input(isPassword = false), classified.screenClass)
        assertTrue(classified.options.isEmpty())
    }

    @Test
    fun `thank you receipt with EditText classifies as Result`() {
        val root = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "94871166081. Thank you for using Mobile Money"),
                ParseNode(className = "android.widget.EditText", isEditable = true),
                ParseNode(className = "android.widget.Button", text = "Send"),
            ),
        )
        val classified = ScreenParser.parse(root)
        assertEquals(ScreenClass.Result, classified.screenClass)
        assertTrue(classified.options.isEmpty())
    }

    @Test
    fun `password node outranks options and password text never surfaces`() {
        val root = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "visible-bait\n1. Confirm\n2. Cancel"),
                ParseNode(
                    className = "android.widget.EditText",
                    text = "secret-digits",
                    hintText = "Enter digits",
                    isPassword = true,
                    isEditable = true,
                ),
            ),
        )
        val classified = ScreenParser.parse(root)
        assertEquals(ScreenClass.Input(isPassword = true), classified.screenClass)
        assertTrue(classified.rawText.contains("visible-bait"))
        assertFalse(classified.rawText.contains("secret-digits"))
        assertFalse(classified.title.contains("secret-digits"))
        assertEquals("Enter digits", classified.inputField?.hint)
    }

    @Test
    fun `control-only options do not classify receipt or transfer summary as Menu`() {
        val receiptRoot = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "You have sent GHS 0.50 to 0244000111 Transaction ID\n# for next"),
                ParseNode(className = "android.widget.EditText", isEditable = true),
            ),
        )
        val receipt = ScreenParser.parse(receiptRoot)
        assertEquals(ScreenClass.Result, receipt.screenClass)
        assertEquals(listOf(ParsedOption("#", "for next")), receipt.options)

        val summaryRoot = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "Transfer to 0244000111. Enter MM\n# for next"),
                ParseNode(className = "android.widget.EditText", isEditable = true),
            ),
        )
        val summary = ScreenParser.parse(summaryRoot)
        assertEquals(ScreenClass.Input(isPassword = false), summary.screenClass)

        val page2MenuRoot = ParseNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ParseNode(className = "android.widget.TextView", text = "Bundles\n4 Social\n5 Video\n#. More"),
                ParseNode(className = "android.widget.EditText", isEditable = true),
            ),
        )
        assertEquals(ScreenClass.Menu, ScreenParser.parse(page2MenuRoot).screenClass)
    }

    @Test
    fun `withdrawal and security code prompts classify as Error`() {
        val securityCode = ScreenParser.parse(
            ParseNode(
                className = "FrameLayout",
                children = listOf(
                    ParseNode(className = "TextView", text = "Enter the 4-digit Security Code to withdraw"),
                    ParseNode(className = "EditText", isEditable = true),
                ),
            )
        )
        assertEquals(ScreenClass.Error, securityCode.screenClass)

        val agentWithdraw = ScreenParser.parse(
            ParseNode(
                className = "FrameLayout",
                children = listOf(
                    ParseNode(className = "TextView", text = "Agent is requesting a withdrawal"),
                    ParseNode(className = "EditText", isEditable = true),
                ),
            )
        )
        assertEquals(ScreenClass.Error, agentWithdraw.screenClass)
    }

    @Test
    fun `stability tracker enforces session time budget and unstable event cap`() {
        val tracker = StabilityTracker(maxSessionMs = 60_000L, maxEventsPerScreen = 40)
        val a = ScreenParser.parse(ParseNode(className = "TextView", text = "1. A"))
        assertFalse(tracker.observe(a, nowMs = 1_000L))
        assertFalse(tracker.isBudgetExhausted(nowMs = 61_000L))
        assertTrue(tracker.isBudgetExhausted(nowMs = 61_001L))

        val unstableTracker = StabilityTracker(maxSessionMs = 60_000L, maxEventsPerScreen = 40)
        for (i in 1..40) {
            val s = ScreenParser.parse(ParseNode(className = "TextView", text = "1. Option $i"))
            assertFalse(unstableTracker.observe(s, nowMs = i.toLong()))
            assertFalse(unstableTracker.isBudgetExhausted(nowMs = i.toLong()))
        }
        val s41 = ScreenParser.parse(ParseNode(className = "TextView", text = "1. Option 41"))
        unstableTracker.observe(s41, nowMs = 41L)
        assertTrue(unstableTracker.isBudgetExhausted(nowMs = 41L))
    }

    @Test
    fun `failure, empty tree, and progress bar without phrase classify safely`() {
        val failed = ScreenParser.parse(ParseNode(className = "android.widget.TextView", text = "Request failed"))
        assertEquals(ScreenClass.Error, failed.screenClass)

        val empty = ScreenParser.parse(ParseNode(className = "android.widget.FrameLayout"))
        assertEquals(ScreenClass.Unknown, empty.screenClass)

        val progressOnly = ScreenParser.parse(
            ParseNode(
                className = "android.widget.FrameLayout",
                children = listOf(ParseNode(className = "android.widget.ProgressBar")),
            )
        )
        assertEquals(ScreenClass.Unknown, progressOnly.screenClass)
    }

    @Test
    fun `stability tracker detects identical structures and ignores non-option body text`() {
        val tracker = StabilityTracker()
        val menuA = ScreenParser.parse(
            ParseNode(
                className = "FrameLayout",
                children = listOf(
                    ParseNode(className = "TextView", text = "Header...\n1. One"),
                    ParseNode(className = "EditText", isEditable = true),
                ),
            )
        )
        val menuADifferentBody = ScreenParser.parse(
            ParseNode(
                className = "FrameLayout",
                children = listOf(
                    ParseNode(className = "TextView", text = "Header\n1. One"),
                    ParseNode(className = "EditText", isEditable = true),
                ),
            )
        )
        val menuTwoOptions = ScreenParser.parse(
            ParseNode(
                className = "FrameLayout",
                children = listOf(
                    ParseNode(className = "TextView", text = "Header\n1. One\n2. Two"),
                    ParseNode(className = "EditText", isEditable = true),
                ),
            )
        )

        assertFalse(tracker.observe(menuA))
        assertTrue(tracker.observe(menuADifferentBody))
        assertFalse(tracker.observe(menuTwoOptions))
        assertTrue(tracker.observe(menuTwoOptions))
    }

    @Test
    fun `real telecel data bundles capture replays all 7 frames and classifies root menu with Borrow Credit as Menu`() {
        val dump = loadCapture("telecel-data-bundles-SM-A175F-2026-12-25.json")
        val frames = dump.effectiveFrames()
        assertEquals(7, frames.size)

        val parsed = frames.map { ScreenParser.parse(it.root, dump.sourcePackage) }

        assertEquals(ScreenClass.Transient, parsed[0].screenClass)

        // Option "8. Borrow Credit" must NOT turn the Telecel root menu into Error.
        assertEquals(ScreenClass.Menu, parsed[1].screenClass)
        assertEquals("Telecel Data Bundles", parsed[1].title)
        assertEquals(8, parsed[1].options.size)
        assertEquals(ParsedOption("1", "Buy Data"), parsed[1].options[0])
        assertEquals(ParsedOption("8", "Borrow Credit"), parsed[1].options[7])

        // Two-digit option "10. Boss Plan" parses cleanly with an empty title.
        assertEquals(ScreenClass.Menu, parsed[2].screenClass)
        assertEquals("", parsed[2].title)
        assertEquals(11, parsed[2].options.size)
        assertEquals(ParsedOption("10", "Boss Plan"), parsed[2].options[9])
        assertEquals(ParsedOption("0", "Back"), parsed[2].options[10])

        // Amount prompt with "0. Back" control option classifies as non-password Input.
        assertEquals(ScreenClass.Input(isPassword = false), parsed[3].screenClass)
        assertEquals("Enter amount GHs(0.02 - 999.99)", parsed[3].title)
        assertEquals(listOf(ParsedOption("0", "Back")), parsed[3].options)

        assertEquals(ScreenClass.Menu, parsed[4].screenClass)
        assertEquals("Select preferred bundle", parsed[4].title)
        assertEquals(
            listOf(
                ParsedOption("1", "6 MB - 1 day"),
                ParsedOption("2", "4 MB - No expiry"),
                ParsedOption("0", "Back"),
            ),
            parsed[4].options,
        )

        assertEquals(ScreenClass.Menu, parsed[5].screenClass)
        assertEquals("GHS0.1 gives you 6 MB valid for 1 day", parsed[5].title)
        assertEquals(
            listOf(
                ParsedOption("1", "Pay with Airtime"),
                ParsedOption("2", "Pay with Telecel Cash"),
                ParsedOption("0", "Back"),
            ),
            parsed[5].options,
        )

        assertEquals(ScreenClass.Result, parsed[6].screenClass)
        assertEquals("You have purchased 6 MB @GHs0.1 valid for 1 day.", parsed[6].title)
        assertNull(parsed[6].inputField)
        assertEquals(listOf("OK"), parsed[6].buttons)
    }
}
