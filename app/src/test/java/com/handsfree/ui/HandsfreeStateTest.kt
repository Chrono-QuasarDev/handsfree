package com.handsfree.ui

import com.handsfree.core.engine.FsmAction
import com.handsfree.core.engine.FsmFlow
import com.handsfree.core.engine.FsmState
import com.handsfree.core.engine.FlowVariable
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HistoryStatus
import com.handsfree.exec.FlowUiState
import com.handsfree.telecom.SimProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsfreeStateTest {

    private val telecelFlow = FlowCatalog.bundled.first { it.id == "telecel-gh-buy-flexi-data" }
    private val mtnFlow = FlowCatalog.bundled.first { it.id == "mtn-gh-data-balance" }

    @Test
    fun preFlightValidatesEntryCodeAndAmountBounds() {
        val tooLow = PreFlightState(telecelFlow, "*700#", "0.01")
        assertTrue(tooLow.isEntryValid)
        assertFalse(tooLow.isAmountValid)
        assertFalse(tooLow.canConfirm)

        val valid = PreFlightState(telecelFlow, "*700#", "0.1")
        assertTrue(valid.canConfirm)

        val tooHigh = PreFlightState(telecelFlow, "*700#", "1000")
        assertFalse(tooHigh.isAmountValid)
        assertFalse(tooHigh.canConfirm)

        val badEntry = PreFlightState(telecelFlow, "700", "1.0")
        assertFalse(badEntry.isEntryValid)
        assertFalse(badEntry.canConfirm)

        val noAmountFlow = PreFlightState(mtnFlow, "*138#", "")
        assertTrue(noAmountFlow.canConfirm)
    }

    @Test
    fun customFsmFlowValidatesPatternVariablesAndPrefillsFavoritePhone() {
        val customFsm = FsmFlow(
            id = "custom-send-test",
            networkMccMnc = "620-01",
            name = "Custom Send",
            entry = "*170#",
            variables = mapOf(
                "recipient_phone" to FlowVariable(
                    type = "phone",
                    label = "Recipient Phone",
                    pattern = "^0\\d{9}$",
                    required = true,
                ),
                "amount_ghs" to FlowVariable(
                    type = "decimal",
                    label = "Amount",
                    min = 1.0,
                    max = 500.0,
                    required = true,
                ),
            ),
            startState = "s1",
            states = listOf(
                FsmState("s1", action = FsmAction.InputVar("recipient_phone", "s2")),
                FsmState("s2", action = FsmAction.StopForPin("Enter PIN")),
            ),
        )
        val catalogFlow = FlowCatalog.fromSavedFsm(customFsm)
        assertTrue(catalogFlow.isUserSaved)
        assertNull(catalogFlow.noPinWarning)

        val vm = HandsfreeViewModel()
        vm.selectFavoriteForNextFlow(
            FavoriteRecipient(id = 1L, label = "Ama", phoneNumber = "0241234567", lastUsedAtMs = 1L)
        )
        vm.openPreFlight(catalogFlow, emptyMap())
        val preFlight = vm.uiState.value.preFlight!!
        assertEquals("0241234567", preFlight.variableValues["recipient_phone"])
        assertFalse(preFlight.canConfirm) // default amount 0.1 < min 1.0

        vm.updatePreFlightAmount("10.0")
        assertTrue(vm.uiState.value.preFlight!!.canConfirm)
        assertEquals("0241234567", vm.uiState.value.preFlight!!.resolvedVariables()["recipient_phone"])
        assertEquals("10.0", vm.uiState.value.preFlight!!.resolvedVariables()["amount_ghs"])
    }

    @Test
    fun viewModelTransitionsTabsSettingsFilterAndOnboarding() {
        assertEquals(listOf(AppTab.HOME, AppTab.FLOWS, AppTab.HISTORY), AppTab.entries)
        assertEquals(listOf(OnboardingStep.WELCOME, OnboardingStep.DISCLOSURE), OnboardingStep.entries)

        val vm = HandsfreeViewModel()
        assertEquals(AppTab.HOME, vm.uiState.value.activeTab)
        assertFalse(vm.uiState.value.settingsOpen)
        assertEquals(OnboardingStep.WELCOME, vm.uiState.value.onboardingStep)

        vm.openSettings()
        assertTrue(vm.uiState.value.settingsOpen)

        vm.closeSettings()
        assertFalse(vm.uiState.value.settingsOpen)

        vm.openSettings()
        vm.selectTab(AppTab.FLOWS)
        assertEquals(AppTab.FLOWS, vm.uiState.value.activeTab)
        assertFalse(vm.uiState.value.settingsOpen)

        vm.setFlowFilter("620-02")
        assertEquals("620-02", vm.uiState.value.flowFilterMccMnc)

        vm.setOnboardingStep(OnboardingStep.DISCLOSURE)
        assertEquals(OnboardingStep.DISCLOSURE, vm.uiState.value.onboardingStep)
    }

    @Test
    fun openPreFlightSelectsBestSimUsingPreferredOverride() {
        val vm = HandsfreeViewModel()
        val mtnSim = SimProfile(0, 10, "MTN", "MTN Ghana", "620-01")
        val telecelSim = SimProfile(1, 20, "Telecel", "Telecel GH", "620-02")
        vm.updateAvailableSims(listOf(mtnSim, telecelSim))

        vm.openPreFlight(telecelFlow, preferredSimByCarrier = emptyMap())
        assertEquals(telecelSim, vm.uiState.value.preFlight?.selectedSim)

        vm.openPreFlight(telecelFlow, preferredSimByCarrier = mapOf("620-02" to 10))
        assertEquals(mtnSim, vm.uiState.value.preFlight?.selectedSim)

        vm.dismissPreFlight()
        assertNull(vm.uiState.value.preFlight)
    }

    @Test
    fun coordinatorTransitionsUseOutcomeResolverForHonestLedgerEntries() {
        val vm = HandsfreeViewModel()

        vm.markRunStarted(telecelFlow, "*700#", simLabel = "SIM 2 · Telecel")
        vm.onCoordinatorStateChanged(
            FlowUiState(
                isRunning = false,
                statusText = "Done — Telecel Flexi Data completed",
                lastResultText = "You have purchased 56 MB - 1 day for GHS 1.00. Ref: TLC445566",
                lastResultTimestampMs = 1_000L,
            ),
            nowMs = 1_000L,
        )
        val confirmed = vm.uiState.value.history.firstOrNull()
        assertNotNull(confirmed)
        assertEquals(HistoryStatus.CONFIRMED, confirmed?.status)
        assertEquals("TLC445566", confirmed?.txId)
        assertEquals(1.00, confirmed?.amountGhs ?: -1.0, 0.001)
        assertEquals("SIM 2 · Telecel", confirmed?.simLabel)

        vm.markRunStarted(telecelFlow, "*700#")
        vm.onCoordinatorStateChanged(
            FlowUiState(
                isRunning = false,
                statusText = "Done — Telecel Flexi Data completed",
                lastResultText = "Insufficient balance to complete request.",
            ),
            nowMs = 1_500L,
        )
        assertEquals(HistoryStatus.FAILED, vm.uiState.value.history.first().status)

        vm.markRunStarted(telecelFlow, "*700#")
        vm.onCoordinatorStateChanged(
            FlowUiState(isRunning = false, statusText = "Halted: StepTimeout"),
            nowMs = 2_000L,
        )
        assertEquals(HistoryStatus.HALTED, vm.uiState.value.history.first().status)

        vm.markRunStarted(mtnFlow, "*138#")
        vm.onCoordinatorStateChanged(
            FlowUiState(isRunning = false, statusText = "Stopped by user"),
            nowMs = 3_000L,
        )
        assertEquals(HistoryStatus.STOPPED, vm.uiState.value.history.first().status)
        assertEquals(4, vm.uiState.value.history.size)

        val firstId = vm.uiState.value.history.first().id
        vm.deleteHistoryEntry(firstId)
        assertEquals(3, vm.uiState.value.history.size)
        vm.clearHistory()
        assertTrue(vm.uiState.value.history.isEmpty())
    }

    @Test
    fun activeSessionLifecycleAndDirectDialFlows() {
        assertTrue(FlowCatalog.directCodes.any { it.id == "gh-airtime-balance" && it.defaultEntry == "*124#" })
        assertTrue(FlowCatalog.allBuiltIn.size > FlowCatalog.bundled.size)

        val vm = HandsfreeViewModel()
        vm.markRunStarted(telecelFlow, "*700#", simLabel = "SIM 2 · Telecel", amountPrefill = "1")
        val running = vm.uiState.value.activeSession
        assertNotNull(running)
        assertTrue(running!!.isRunning)
        assertEquals("1", running.prefillAmountText)

        vm.onCoordinatorStateChanged(
            FlowUiState(
                isRunning = false,
                statusText = "Done — Telecel Flexi Data completed",
                lastResultText = "You have purchased 56 MB - 1 day for GHS 1.00. Ref: TLC777888",
            ),
            nowMs = 5_000L,
        )
        val finished = vm.uiState.value.activeSession
        assertNotNull(finished)
        assertFalse(finished!!.isRunning)
        assertEquals(HistoryStatus.CONFIRMED, finished.outcomeStatus)
        assertEquals("TLC777888", finished.txId)
        assertEquals("1", finished.prefillAmountText)

        vm.dismissSession()
        assertNull(vm.uiState.value.activeSession)
    }

    @Test
    fun openPreFlightPrefillsEntryAndAmountForRunAgain() {
        val vm = HandsfreeViewModel()
        vm.openPreFlight(
            flow = telecelFlow,
            preferredSimByCarrier = emptyMap(),
            prefillEntryCode = "*700#",
            prefillAmountText = "5",
        )
        val preFlight = vm.uiState.value.preFlight!!
        assertEquals("*700#", preFlight.entryCode)
        assertEquals("5", preFlight.amountText)
        assertTrue(preFlight.canConfirm)
    }

    @Test
    fun directFlowsSkipPreFlightAndPreserveRetrySimMetadata() {
        val airtimeBalance = FlowCatalog.byId("gh-airtime-balance")!!
        assertFalse(airtimeBalance.requiresPreFlight)
        assertFalse(airtimeBalance.hasPhoneInput)
        assertFalse(mtnFlow.requiresPreFlight)
        assertTrue(telecelFlow.requiresPreFlight)
        assertFalse(telecelFlow.hasPhoneInput)

        val vm = HandsfreeViewModel()
        vm.markRunStarted(
            flow = airtimeBalance,
            entryCode = "*124#",
            simLabel = "SIM 1 · MTN",
            subscriptionId = 42,
            startedAtMs = 123_456L,
        )
        val running = vm.uiState.value.activeSession!!
        assertEquals(42, running.subscriptionId)
        assertEquals("SIM 1 · MTN", running.simLabel)
        assertEquals(123_456L, running.startedAtMs)

        vm.onCoordinatorStateChanged(
            FlowUiState(
                isRunning = false,
                statusText = "Done",
                lastResultText = "Balance: GHS 12.50",
            ),
            nowMs = 125_000L,
        )
        val done = vm.uiState.value.activeSession!!
        assertEquals(42, done.subscriptionId)
        assertEquals("SIM 1 · MTN", done.simLabel)
        assertEquals(123_456L, done.startedAtMs)
    }

    @Test
    fun humanizesHaltReasonsAndDefaultsTelecelBundleToOneDay() {
        val noRule = humanizeSessionSummary(
            "Halted: NoRule",
            HistoryStatus.FAILED,
            "Dear Customer, you request cannot be processed, please try again later E100",
        )
        assertEquals("The network didn't return the expected menu.", noRule)

        val missingOpt = humanizeSessionSummary(
            "Halted: Option not found for 'step_3' (1 day)",
            HistoryStatus.HALTED,
            "Select preferred bundle\n1. 39 GB - 30 days",
        )
        assertEquals("\"1 day\" wasn't offered — finish on the prompt below.", missingOpt)

        assertEquals(
            "Enter your PIN directly on the carrier prompt.",
            humanizeSessionSummary("Halted: PinGate", HistoryStatus.HALTED, null),
        )
        assertEquals(true, isCancelledHalt(HistoryStatus.STOPPED, "Stopped by user"))
        assertEquals(
            true,
            isCancelledHalt(HistoryStatus.HALTED, "Halted: Failed to set reply text (input=null)"),
        )
        assertEquals(
            false,
            isCancelledHalt(HistoryStatus.FAILED, "Halted: NoRule"),
        )
        assertEquals(
            "Stopped before finishing.",
            humanizeSessionSummary("Halted: Failed to set reply text (input=null)", HistoryStatus.HALTED, "1. Flexi"),
        )

        val vm = HandsfreeViewModel()
        vm.openPreFlight(telecelFlow, emptyMap())
        assertEquals("1 day", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])
    }

    @Test
    fun dynamicTelecelBundleTiersFollowAmountAndPreserveNoExpiry() {
        val bundleField = telecelFlow.variables.first { it.name == "bundle_validity" }

        assertEquals(listOf("1 day", "No expiry"), bundleField.resolvedChoices(0.1).map { it.first })
        assertEquals(listOf("1 day", "No expiry"), bundleField.resolvedChoices(4.99).map { it.first })
        assertEquals(listOf("7 days", "No expiry"), bundleField.resolvedChoices(5.0).map { it.first })
        assertEquals(listOf("7 days", "No expiry"), bundleField.resolvedChoices(19.99).map { it.first })
        assertEquals(listOf("30 days", "No expiry"), bundleField.resolvedChoices(20.0).map { it.first })
        assertEquals(listOf("30 days", "No expiry"), bundleField.resolvedChoices(100.0).map { it.first })

        val vm = HandsfreeViewModel()
        vm.openPreFlight(telecelFlow, emptyMap())
        assertEquals("1 day", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])

        // Crossing 0-4 -> 5-19 -> 20+ auto-updates timed validity
        vm.updatePreFlightAmount("10")
        assertEquals("7 days", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])

        vm.updatePreFlightAmount("100")
        assertEquals("30 days", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])

        // Selecting No expiry persists across every tier
        vm.updatePreFlightVariable("bundle_validity", "No expiry")
        vm.updatePreFlightAmount("2")
        assertEquals("No expiry", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])
        vm.updatePreFlightAmount("12")
        assertEquals("No expiry", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])

        // Run again with prefilled GHS 10 defaults directly to 7 days
        vm.openPreFlight(telecelFlow, emptyMap(), prefillAmountText = "10")
        assertEquals("7 days", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])
        vm.openPreFlight(telecelFlow, emptyMap(), prefillAmountText = "100")
        assertEquals("30 days", vm.uiState.value.preFlight!!.variableValues["bundle_validity"])
    }
}
