package com.handsfree.ui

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
    fun viewModelTransitionsTabsFilterAndOnboarding() {
        val vm = HandsfreeViewModel()
        assertEquals(AppTab.HOME, vm.uiState.value.activeTab)
        assertEquals(OnboardingStep.WELCOME, vm.uiState.value.onboardingStep)

        vm.selectTab(AppTab.FLOWS)
        assertEquals(AppTab.FLOWS, vm.uiState.value.activeTab)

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
    fun coordinatorTransitionsRecordConfirmedHaltedAndStoppedHistory() {
        val vm = HandsfreeViewModel()

        vm.markRunStarted(telecelFlow, "*700#")
        vm.onCoordinatorStateChanged(
            FlowUiState(
                isRunning = false,
                statusText = "Done — Telecel Flexi Data completed",
                lastResultText = "Bundle purchased successfully",
                lastResultTimestampMs = 1_000L,
            ),
            nowMs = 1_000L,
        )
        val confirmed = vm.uiState.value.history.firstOrNull()
        assertNotNull(confirmed)
        assertEquals(HistoryStatus.CONFIRMED, confirmed?.status)
        assertEquals("Bundle purchased successfully", confirmed?.receiptText)
        assertEquals(1_000L, confirmed?.timestampMs)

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
        assertEquals(3, vm.uiState.value.history.size)
    }
}
