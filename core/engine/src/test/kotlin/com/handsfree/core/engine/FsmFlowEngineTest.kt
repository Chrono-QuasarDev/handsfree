package com.handsfree.core.engine

import com.handsfree.core.model.InputField
import com.handsfree.core.model.Option
import com.handsfree.core.model.UssdScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FsmFlowEngineTest {

    private fun telecelBuyFlexiFlow(): FsmFlow = FsmFlow(
        id = "telecel-gh-buy-flexi-data",
        version = 1,
        networkMccMnc = "620-02",
        name = "Telecel Flexi Data",
        entry = "*700#",
        category = "data",
        verifiedAt = "2026-12-25",
        variables = mapOf(
            "amount_ghs" to FlowVariable(type = "amount_ghs", label = "Amount (GHS)", min = 0.02, max = 999.99),
        ),
        startState = "root",
        states = listOf(
            FsmState(
                id = "root",
                matchText = listOf("Telecel Data Bundles"),
                action = FsmAction.SelectOption(synonyms = listOf("Buy Data", "Buy Bundle"), nextState = "category"),
            ),
            FsmState(
                id = "category",
                action = FsmAction.SelectOption(synonyms = listOf("Flexi"), nextState = "amount"),
            ),
            FsmState(
                id = "amount",
                matchText = listOf("Enter amount"),
                action = FsmAction.InputVar(varName = "amount_ghs", nextState = "bundle", marksFinancialCommit = true),
            ),
            FsmState(
                id = "bundle",
                matchText = listOf("Select preferred bundle"),
                action = FsmAction.SelectOption(synonyms = listOf("6 MB - 1 day", "1 day"), nextState = "payment"),
            ),
            FsmState(
                id = "payment",
                action = FsmAction.SelectOption(
                    synonyms = listOf("Pay with Airtime"),
                    nextState = "done",
                    marksFinancialCommit = true,
                ),
            ),
            FsmState(
                id = "done",
                action = FsmAction.ParseResult(
                    patterns = mapOf(
                        "bundle" to "purchased\\s+([0-9.]+\\s*[KMGT]?B)",
                        "amount" to "@\\s*GHs?([0-9.]+)",
                        "validity" to "valid\\s+for\\s+([^.]+)",
                    ),
                ),
            ),
        ),
    )

    @Test
    fun `round-trips FSM JSON and replays Telecel buy-data flow including Borrow Credit option and result parsing`() {
        val raw = FsmFlowJson.encode(telecelBuyFlexiFlow())
        val parsed = FsmFlowJson.parse(raw)
        assertTrue(parsed is FsmParseResult.Success)
        val flow = (parsed as FsmParseResult.Success).flow

        var now = 0L
        val engine = FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "0.1"), clock = { now })
        assertTrue(engine.preflightErrors().isEmpty())

        val root = UssdScreen(
            "com.android.phone",
            "Telecel Data Bundles",
            listOf(Option(1, "Buy Data"), Option(8, "Borrow Credit")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("root", "Buy Data", 1), engine.onScreen(root))

        now += 2_000L
        val category = UssdScreen(
            "com.android.phone",
            "",
            listOf(Option(1, "Flexi"), Option(10, "Boss Plan"), Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("category", "Flexi", 1), engine.onScreen(category))

        now += 2_000L
        val amount = UssdScreen(
            "com.android.phone",
            "Enter amount GHs(0.02 - 999.99)",
            listOf(Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TypeText("amount", "0.1"), engine.onScreen(amount))

        now += 2_000L
        val bundle = UssdScreen(
            "com.android.phone",
            "Select preferred bundle",
            listOf(Option(1, "6 MB - 1 day"), Option(2, "4 MB - No expiry"), Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("bundle", "6 MB - 1 day", 1), engine.onScreen(bundle))

        now += 2_000L
        val payment = UssdScreen(
            "com.android.phone",
            "GHS0.1 gives you 6 MB valid for 1 day",
            listOf(Option(1, "Pay with Airtime"), Option(2, "Pay with Telecel Cash"), Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("payment", "Pay with Airtime", 1), engine.onScreen(payment))

        now += 2_000L
        val receipt = UssdScreen(
            "com.android.phone",
            "You have purchased 6 MB @GHs0.1 valid for 1 day.",
            emptyList(),
            buttons = listOf("OK"),
        )
        val done = engine.onScreen(receipt) as FsmResult.Completed
        assertEquals("6 MB", done.extracted["bundle"])
        assertEquals("0.1", done.extracted["amount"])
        assertEquals("1 day", done.extracted["validity"])
    }

    @Test
    fun `pages within maxHops to locate option on page 2 and stops on PIN`() {
        val flow = FsmFlow(
            id = "mtn-check-balance",
            networkMccMnc = "620-01",
            name = "MTN Balance",
            entry = "*138#",
            startState = "p1",
            states = listOf(
                FsmState(
                    id = "p1",
                    action = FsmAction.SelectOption(synonyms = listOf("Check Bundle Balance"), nextState = "pin"),
                ),
                FsmState(id = "pin", action = FsmAction.StopForPin("Enter your PIN manually")),
            ),
            guards = FsmGuards(maxHops = 2),
        )
        val engine = FsmFlowEngine(flow)

        val page1 = UssdScreen(
            "com.android.phone",
            "Bundle Portal",
            listOf(Option(1, "Data Bundle"), Option(null, "More")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("p1", "More", null), engine.onScreen(page1))

        val page2 = UssdScreen(
            "com.android.phone",
            "Bundle Portal",
            listOf(Option(6, "Check Bundle Balance"), Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("p1", "Check Bundle Balance", 6), engine.onScreen(page2))

        val pinScreen = UssdScreen(
            "com.android.phone",
            "Enter your MoMo PIN",
            emptyList(),
            InputField(false, null),
        )
        assertTrue(engine.onScreen(pinScreen) is FsmResult.StopForPin)
    }

    @Test
    fun `validation rejects bad entry code, duplicate states, unknown nextState, and invalid regex`() {
        val bad = FsmFlow(
            id = "",
            version = 0,
            networkMccMnc = "620",
            name = "",
            entry = "123",
            startState = "missing",
            states = listOf(
                FsmState(id = "a", action = FsmAction.SelectOption(emptyList(), "nope")),
                FsmState(id = "a", action = FsmAction.InputVar("ghost", "nope")),
                FsmState(id = "b", action = FsmAction.SendNextPage(emptyList(), "nope")),
                FsmState(id = "c", action = FsmAction.ParseResult(mapOf("x" to "[unclosed"))),
            ),
            guards = FsmGuards(maxHops = 99, stepTimeoutMs = 100L, globalTimeoutMs = 50L),
        )
        val errors = FsmFlowJson.validate(bad)
        assertTrue(errors.any { it.path == "id" })
        assertTrue(errors.any { it.path == "entry" })
        assertTrue(errors.any { it.path == "networkMccMnc" })
        assertTrue(errors.any { it.path == "startState" })
        assertTrue(errors.any { it.path.contains("synonyms") })
        assertTrue(errors.any { it.path.contains("varName") })
        assertTrue(errors.any { it.path.contains("labels") })
        assertTrue(errors.any { it.path.contains("patterns.x") })
    }

    @Test
    fun `preflight validates numeric bounds and pattern and timeout after financial commit advises checking SMS`() {
        val flow = telecelBuyFlexiFlow().copy(
            variables = mapOf(
                "amount_ghs" to FlowVariable("amount_ghs", min = 1.0, max = 10.0, pattern = "^[0-9]+(\\.[0-9]+)?$"),
                "opt" to FlowVariable("opt", required = false),
            ),
            guards = FsmGuards(stepTimeoutMs = 5_000L, globalTimeoutMs = 30_000L),
        )

        assertTrue(FsmFlowEngine(flow, variables = emptyMap()).preflightErrors().any { it.path == "variables.amount_ghs" })
        assertTrue(FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "0.5")).preflightErrors().isNotEmpty())
        assertTrue(FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "99")).preflightErrors().isNotEmpty())
        assertTrue(FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "abc")).preflightErrors().isNotEmpty())

        var now = 0L
        val engine = FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "2"), clock = { now })
        engine.onScreen(UssdScreen("com.android.phone", "Telecel Data Bundles", listOf(Option(1, "Buy Data")), InputField(false, null)))
        engine.onScreen(UssdScreen("com.android.phone", "", listOf(Option(1, "Flexi")), InputField(false, null)))
        assertEquals(
            FsmResult.TypeText("amount", "2"),
            engine.onScreen(UssdScreen("com.android.phone", "Enter amount", emptyList(), InputField(false, null))),
        )
        now = 10_000L
        val paused = engine.onScreen(UssdScreen("com.android.phone", "Select preferred bundle", emptyList()))
        assertTrue(paused is FsmResult.PausedForGuide && paused.reason.contains("SMS"))
    }

    @Test
    fun `handles malformed json, sendNextPage, unmatched screen guide pause, and global timeout`() {
        assertTrue(FsmFlowJson.parse("{bad").let { it is FsmParseResult.Failure })
        assertTrue(FsmFlowJson.parse("{}").let { it is FsmParseResult.Failure })

        val flow = FsmFlow(
            id = "page-flow",
            networkMccMnc = "620-01",
            name = "Page flow",
            entry = "*138#",
            startState = "p1",
            states = listOf(
                FsmState(id = "p1", matchText = listOf("Portal"), action = FsmAction.SendNextPage(nextState = "p2")),
                FsmState(id = "p2", action = FsmAction.SelectOption(listOf("Balance"), "done")),
                FsmState(id = "done", action = FsmAction.ParseResult()),
            ),
            guards = FsmGuards(maxHops = 2, stepTimeoutMs = 5_000L, globalTimeoutMs = 10_000L),
        )
        var now = 0L
        val engine = FsmFlowEngine(flow, clock = { now })

        // Unmatched title pauses for live user guide without latching forever.
        val wrong = engine.onScreen(UssdScreen("com.android.phone", "Unexpected banner", listOf(Option(1, "Other"))))
        assertTrue(wrong is FsmResult.PausedForGuide)

        // Matching screen continues cleanly.
        val page1 = UssdScreen("com.android.phone", "Bundle Portal", listOf(Option(null, "More")))
        assertEquals(FsmResult.TapOption("p1", "More", null), engine.onScreen(page1))

        val page2 = UssdScreen("com.android.phone", "Bundle Portal", listOf(Option(6, "Check Balance")))
        assertEquals(FsmResult.TapOption("p2", "Check Balance", 6), engine.onScreen(page2))

        now = 12_000L
        val timeout = engine.onScreen(UssdScreen("com.android.phone", "Balance GHS 5", emptyList()))
        assertTrue(timeout is FsmResult.PausedForGuide && timeout.reason.contains("Global timeout"))
        // Latched terminal returns identical result.
        assertEquals(timeout, engine.onScreen(UssdScreen("com.android.phone", "Other", emptyList())))
    }

    @Test
    fun `refuses duplicate financial step execution and handles missing option or non-input screen`() {
        val flow = FsmFlow(
            id = "fin-guard",
            networkMccMnc = "620-02",
            name = "Fin Guard",
            entry = "*700#",
            variables = mapOf("amount_ghs" to FlowVariable("amount_ghs")),
            startState = "ask",
            states = listOf(
                FsmState(id = "ask", action = FsmAction.InputVar("amount_ghs", "pay", marksFinancialCommit = true)),
                FsmState(id = "pay", action = FsmAction.SelectOption(listOf("Pay"), "ask", marksFinancialCommit = true)),
            ),
        )
        val engine = FsmFlowEngine(flow, variables = mapOf("amount_ghs" to "1"))
        assertTrue(engine.onScreen(UssdScreen("com.android.phone", "No field", emptyList())) is FsmResult.PausedForGuide)
        assertEquals(
            FsmResult.TypeText("ask", "1"),
            engine.onScreen(UssdScreen("com.android.phone", "Amount", emptyList(), InputField(false, null))),
        )
        assertTrue(engine.onScreen(UssdScreen("com.android.phone", "Menu", listOf(Option(1, "Other")))) is FsmResult.PausedForGuide)
        assertEquals(
            FsmResult.TapOption("pay", "Pay", 1),
            engine.onScreen(UssdScreen("com.android.phone", "Pay", listOf(Option(1, "Pay")))),
        )
        val blocked = engine.onScreen(UssdScreen("com.android.phone", "Amount", emptyList(), InputField(false, null)))
        assertTrue(blocked is FsmResult.PausedForGuide && blocked.reason.contains("Refusing retry"))
    }

    @Test
    fun `partial synonym match enforces token boundaries so 6 MB never matches 56 MB`() {
        val strictFlow = FsmFlow(
            id = "strict-size",
            networkMccMnc = "620-02",
            name = "Strict Size",
            entry = "*700#",
            startState = "bundle",
            states = listOf(
                FsmState("bundle", action = FsmAction.SelectOption(listOf("6 MB - 1 day"), "done")),
                FsmState("done", action = FsmAction.ParseResult()),
            ),
        )
        val menu = UssdScreen(
            "com.android.phone",
            "Select preferred bundle",
            listOf(Option(1, "56 MB - 1 day"), Option(2, "40 MB - No expiry")),
            InputField(false, null),
        )
        assertTrue(FsmFlowEngine(strictFlow).onScreen(menu) is FsmResult.PausedForGuide)

        val dayFlow = strictFlow.copy(
            states = listOf(
                FsmState("bundle", action = FsmAction.SelectOption(listOf("1 day"), "done")),
                FsmState("done", action = FsmAction.ParseResult()),
            ),
        )
        assertEquals(FsmResult.TapOption("bundle", "56 MB - 1 day", 1), FsmFlowEngine(dayFlow).onScreen(menu))
    }

    @Test
    fun `synonymVar selects 30 days or No expiry for GHS 100 Telecel menu and halts if requested validity is absent`() {
        val flow = FsmFlow(
            id = "telecel-flexi-choice",
            networkMccMnc = "620-02",
            name = "Telecel Flexi",
            entry = "*700#",
            variables = mapOf(
                "bundle_validity" to FlowVariable(type = "choice", label = "Bundle", required = false),
            ),
            startState = "bundle",
            states = listOf(
                FsmState(
                    id = "bundle",
                    matchText = listOf("Select preferred bundle"),
                    action = FsmAction.SelectOption(
                        synonyms = listOf("1 day"),
                        synonymVar = "bundle_validity",
                        nextState = "done",
                    ),
                ),
                FsmState(id = "done", action = FsmAction.ParseResult()),
            ),
        )
        val ghs100Menu = UssdScreen(
            "com.android.phone",
            "Select preferred bundle",
            listOf(Option(1, "39 GB - 30 days"), Option(2, "33.43 GB - No expiry"), Option(0, "Back")),
            InputField(false, null),
        )

        assertEquals(
            FsmResult.TapOption("bundle", "39 GB - 30 days", 1),
            FsmFlowEngine(flow, mapOf("bundle_validity" to "30 days")).onScreen(ghs100Menu),
        )
        assertEquals(
            FsmResult.TapOption("bundle", "33.43 GB - No expiry", 2),
            FsmFlowEngine(flow, mapOf("bundle_validity" to "No expiry")).onScreen(ghs100Menu),
        )

        val ghs10Menu = UssdScreen(
            "com.android.phone",
            "Select preferred bundle",
            listOf(Option(1, "1.5 GB - 7 days"), Option(2, "1.1 GB - No expiry"), Option(0, "Back")),
            InputField(false, null),
        )
        assertEquals(
            FsmResult.TapOption("bundle", "1.5 GB - 7 days", 1),
            FsmFlowEngine(flow, mapOf("bundle_validity" to "7 days")).onScreen(ghs10Menu),
        )

        val wrongVar = FsmFlowEngine(flow, mapOf("bundle_validity" to "1 day")).onScreen(ghs100Menu)
        assertTrue(wrongVar is FsmResult.PausedForGuide && wrongVar.reason.contains("1 day"))

        val invalidRef = flow.copy(
            states = listOf(
                FsmState("bundle", action = FsmAction.SelectOption(listOf("1 day"), "done", synonymVar = "ghost")),
                FsmState("done", action = FsmAction.ParseResult()),
            ),
        )
        assertTrue(FsmFlowJson.validate(invalidRef).any { it.path.contains("synonymVar") })
    }

    @Test
    fun `selectOption proceeds past rotating carrier promo banner while inputVar keeps matchText strict`() {
        val flow = FsmFlow(
            id = "telecel-gh-cash-balance",
            version = 1,
            networkMccMnc = "620-02",
            name = "Telecel Cash Balance",
            entry = "*110#",
            category = "balance",
            variables = mapOf("amount" to FlowVariable(type = "amount_ghs", label = "Amount")),
            startState = "root",
            states = listOf(
                FsmState(
                    id = "root",
                    matchText = listOf("Telecel Cash"),
                    action = FsmAction.SelectOption(synonyms = listOf("My Account"), nextState = "amount"),
                ),
                FsmState(
                    id = "amount",
                    matchText = listOf("Enter amount"),
                    action = FsmAction.InputVar(varName = "amount", nextState = "done"),
                ),
                FsmState(id = "done", action = FsmAction.StopForPin()),
            ),
        )
        val engine = FsmFlowEngine(flow, variables = mapOf("amount" to "1"))
        val livePromoRoot = UssdScreen(
            "com.android.phone",
            "Save time. Use the Telecel Play App today",
            listOf(
                Option(1, "Send Money"),
                Option(2, "Withdraw Cash"),
                Option(3, "Airtime and Bundles"),
                Option(4, "Make Payments"),
                Option(5, "Financial Services"),
                Option(6, "My Account"),
                Option(7, "Self Service"),
            ),
            InputField(false, null),
        )
        assertEquals(FsmResult.TapOption("root", "My Account", 6), engine.onScreen(livePromoRoot))

        val unexpectedInput = UssdScreen(
            "com.android.phone",
            "Unexpected screen",
            emptyList(),
            InputField(false, null),
        )
        val paused = engine.onScreen(unexpectedInput)
        assertTrue(paused is FsmResult.PausedForGuide && paused.reason.contains("did not match expected state 'amount'"))
    }

    @Test
    fun `replays full live Telecel Cash Balance flow through Main Account and stops at Enter pin`() {
        val flow = FsmFlow(
            id = "telecel-gh-cash-balance",
            version = 1,
            networkMccMnc = "620-02",
            name = "Telecel Cash Balance",
            entry = "*110#",
            category = "balance",
            startState = "root",
            states = listOf(
                FsmState("root", action = FsmAction.SelectOption(listOf("My Account"), "balance")),
                FsmState("balance", action = FsmAction.SelectOption(listOf("Check Balance"), "account")),
                FsmState("account", action = FsmAction.SelectOption(listOf("Main Account", "Main Wallet", "Main"), "pin")),
                FsmState("pin", action = FsmAction.StopForPin()),
            ),
        )
        val engine = FsmFlowEngine(flow)

        assertEquals(
            FsmResult.TapOption("root", "My Account", 6),
            engine.onScreen(
                UssdScreen(
                    "com.android.phone",
                    "Save time. Use the Telecel Play App today",
                    listOf(
                        Option(1, "Send Money"),
                        Option(2, "Withdraw Cash"),
                        Option(3, "Airtime and Bundles"),
                        Option(4, "Make Payments"),
                        Option(5, "Financial Services"),
                        Option(6, "My Account"),
                        Option(7, "Self Service"),
                    ),
                    InputField(false, null),
                ),
            ),
        )
        assertEquals(
            FsmResult.TapOption("balance", "Check Balance", 1),
            engine.onScreen(
                UssdScreen(
                    "com.android.phone",
                    "My Account",
                    listOf(Option(1, "Check Balance"), Option(2, "Mini Statement"), Option(0, "Back")),
                    InputField(false, null),
                ),
            ),
        )
        assertEquals(
            FsmResult.TapOption("account", "Main Account", 1),
            engine.onScreen(
                UssdScreen(
                    "com.android.phone",
                    "Check Balance",
                    listOf(Option(1, "Main Account"), Option(0, "Back")),
                    InputField(false, null),
                ),
            ),
        )
        assertTrue(
            engine.onScreen(
                UssdScreen("com.android.phone", "Enter pin", emptyList(), InputField(false, null)),
            ) is FsmResult.StopForPin,
        )
    }
}
