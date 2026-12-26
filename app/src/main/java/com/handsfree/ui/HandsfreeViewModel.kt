package com.handsfree.ui

import androidx.lifecycle.ViewModel
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HistoryEntry
import com.handsfree.data.HistoryStatus
import com.handsfree.exec.FlowUiState
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppTab(val label: String) {
    HOME("Home"),
    FLOWS("Flows"),
    HISTORY("History"),
    SETTINGS("Settings"),
}

enum class OnboardingStep {
    WELCOME,
    SIM_SETUP,
    DISCLOSURE,
}

data class PreFlightState(
    val flow: CatalogFlow,
    val entryCode: String,
    val amountText: String,
    val selectedSim: SimProfile? = null,
) {
    val isEntryValid: Boolean
        get() = DIAL_CODE_REGEX.matches(entryCode.trim())

    val isAmountValid: Boolean
        get() {
            if (!flow.hasAmountInput) return true
            val v = amountText.trim().toDoubleOrNull() ?: return false
            val min = flow.minAmount ?: 0.01
            val max = flow.maxAmount ?: 10_000.0
            return v in min..max
        }

    val canConfirm: Boolean
        get() = isEntryValid && isAmountValid

    private companion object {
        val DIAL_CODE_REGEX = Regex("^[*#][0-9*#]{1,23}#$")
    }
}

data class HandsfreeUiState(
    val activeTab: AppTab = AppTab.HOME,
    val onboardingStep: OnboardingStep = OnboardingStep.WELCOME,
    val flowFilterMccMnc: String? = null,
    val preFlight: PreFlightState? = null,
    val history: List<HistoryEntry> = emptyList(),
    val availableSims: List<SimProfile> = emptyList(),
    val generatedFlowSummary: String? = null,
)

/**
 * Pure UDF state holder for the 4-tab shell, onboarding wizard, pre-flight review sheet,
 * and honest session history (ready to persist in Room + SQLCipher in Phase 3).
 */
class HandsfreeViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(HandsfreeUiState())
    val uiState: StateFlow<HandsfreeUiState> = _uiState.asStateFlow()

    private var lastObservedRunning: Boolean = false
    private var lastRunFlow: CatalogFlow? = null
    private var lastRunEntry: String = ""
    private var nextHistoryId: Long = 1L

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setFlowFilter(mccMnc: String?) {
        _uiState.update { it.copy(flowFilterMccMnc = mccMnc) }
    }

    fun setOnboardingStep(step: OnboardingStep) {
        _uiState.update { it.copy(onboardingStep = step) }
    }

    fun updateAvailableSims(sims: List<SimProfile>) {
        _uiState.update { it.copy(availableSims = sims) }
    }

    fun openPreFlight(flow: CatalogFlow, preferredSimByCarrier: Map<String, Int>) {
        val bestSim = SimRoutingPolicy.chooseBestSim(
            sims = _uiState.value.availableSims,
            targetMccMnc = flow.mccMnc,
            preferredSubId = preferredSimByCarrier[flow.mccMnc],
        )
        _uiState.update {
            it.copy(
                preFlight = PreFlightState(
                    flow = flow,
                    entryCode = flow.defaultEntry,
                    amountText = if (flow.hasAmountInput) "0.1" else "",
                    selectedSim = bestSim,
                )
            )
        }
    }

    fun updatePreFlightEntry(value: String) {
        _uiState.update { state ->
            state.copy(preFlight = state.preFlight?.copy(entryCode = value))
        }
    }

    fun updatePreFlightAmount(value: String) {
        _uiState.update { state ->
            state.copy(preFlight = state.preFlight?.copy(amountText = value))
        }
    }

    fun updatePreFlightSim(sim: SimProfile?) {
        _uiState.update { state ->
            state.copy(preFlight = state.preFlight?.copy(selectedSim = sim))
        }
    }

    fun dismissPreFlight() {
        _uiState.update { it.copy(preFlight = null) }
    }

    fun markRunStarted(flow: CatalogFlow, entryCode: String) {
        lastRunFlow = flow
        lastRunEntry = entryCode
        lastObservedRunning = true
    }

    fun setGeneratedFlowSummary(summary: String?) {
        _uiState.update { it.copy(generatedFlowSummary = summary) }
    }

    fun onCoordinatorStateChanged(runnerState: FlowUiState, nowMs: Long = System.currentTimeMillis()) {
        val wasRunning = lastObservedRunning
        lastObservedRunning = runnerState.isRunning
        if (wasRunning && !runnerState.isRunning) {
            val flow = lastRunFlow ?: FlowCatalog.bundled.first()
            val status = when {
                runnerState.statusText.startsWith("Done") -> HistoryStatus.CONFIRMED
                runnerState.statusText.contains("Stopped", ignoreCase = true) -> HistoryStatus.STOPPED
                runnerState.statusText.startsWith("Halted") || runnerState.statusText.startsWith("Failed") -> HistoryStatus.HALTED
                else -> HistoryStatus.PENDING
            }
            val entry = HistoryEntry(
                id = nextHistoryId++,
                flowId = flow.id,
                flowTitle = flow.title,
                mccMnc = flow.mccMnc,
                entryCode = lastRunEntry.ifBlank { flow.defaultEntry },
                timestampMs = runnerState.lastResultTimestampMs ?: nowMs,
                status = status,
                summary = runnerState.statusText,
                receiptText = runnerState.lastResultText,
            )
            _uiState.update { it.copy(history = listOf(entry) + it.history) }
            lastRunFlow = null
        }
    }
}
