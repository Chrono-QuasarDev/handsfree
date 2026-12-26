package com.handsfree.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.handsfree.core.engine.UssdOutcomeResolver
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HandsfreeRepository
import com.handsfree.data.HistoryEntry
import com.handsfree.data.SaveFlowResult
import com.handsfree.data.toHistoryStatus
import com.handsfree.exec.FlowUiState
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    val variableValues: Map<String, String> = emptyMap(),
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

    val areExtraVariablesValid: Boolean
        get() = flow.variables.all { field ->
            if (isAmountField(field.name, field.type)) {
                true
            } else {
                val raw = variableValues[field.name].orEmpty().trim()
                if (raw.isEmpty()) {
                    !field.required
                } else {
                    field.pattern?.let { pattern ->
                        runCatching { Regex(pattern).matches(raw) }.getOrDefault(false)
                    } ?: true
                }
            }
        }

    val canConfirm: Boolean
        get() = isEntryValid && isAmountValid && areExtraVariablesValid

    fun resolvedVariables(): Map<String, String> = buildMap {
        putAll(variableValues.mapValues { it.value.trim() })
        val amountField = flow.variables.firstOrNull { isAmountField(it.name, it.type) }
        if (amountField != null) {
            put(amountField.name, amountText.trim())
        } else if (flow.hasAmountInput) {
            put("amount_ghs", amountText.trim())
        }
    }

    companion object {
        private val DIAL_CODE_REGEX = Regex("^[*#][0-9*#]{1,23}#$")

        fun isAmountField(name: String, type: String): Boolean =
            name.contains("amount", ignoreCase = true) || type.equals("decimal", ignoreCase = true)
    }
}

data class HandsfreeUiState(
    val activeTab: AppTab = AppTab.HOME,
    val onboardingStep: OnboardingStep = OnboardingStep.WELCOME,
    val flowFilterMccMnc: String? = null,
    val preFlight: PreFlightState? = null,
    val history: List<HistoryEntry> = emptyList(),
    val savedFlows: List<CatalogFlow> = emptyList(),
    val favorites: List<FavoriteRecipient> = emptyList(),
    val availableSims: List<SimProfile> = emptyList(),
    val generatedFlowSummary: String? = null,
    val flowLibraryMessage: String? = null,
    val activeFavoritePhone: String? = null,
    val isCheckingBalance: Boolean = false,
    val silentBalanceError: String? = null,
)

/**
 * UDF state holder backed by SQLCipher-encrypted Room persistence ([HandsfreeRepository])
 * when running in production, and usable cleanly with `repository = null` in JVM tests.
 */
class HandsfreeViewModel(
    private val repository: HandsfreeRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HandsfreeUiState())
    val uiState: StateFlow<HandsfreeUiState> = _uiState.asStateFlow()

    private var lastObservedRunning: Boolean = false
    private var lastRunFlow: CatalogFlow? = null
    private var lastRunEntry: String = ""
    private var lastRunSimLabel: String? = null
    private var nextHistoryId: Long = 1L

    init {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.history.collect { rows ->
                    _uiState.update { it.copy(history = rows) }
                }
            }
            viewModelScope.launch {
                repo.savedFlows.collect { flows ->
                    _uiState.update { it.copy(savedFlows = flows) }
                }
            }
            viewModelScope.launch {
                repo.favorites.collect { items ->
                    _uiState.update { it.copy(favorites = items) }
                }
            }
        }
    }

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

    fun openPreFlight(
        flow: CatalogFlow,
        preferredSimByCarrier: Map<String, Int>,
        prefillPhone: String? = null,
        prefillEntryCode: String? = null,
        prefillAmountText: String? = null,
    ) {
        val bestSim = SimRoutingPolicy.chooseBestSim(
            sims = _uiState.value.availableSims,
            targetMccMnc = flow.mccMnc,
            preferredSubId = preferredSimByCarrier[flow.mccMnc],
        )
        val initialPhone = prefillPhone ?: _uiState.value.activeFavoritePhone
        val initialVars = buildMap {
            flow.variables.forEach { field ->
                if (!PreFlightState.isAmountField(field.name, field.type)) {
                    val isPhoneLike = field.name.contains("phone", ignoreCase = true) ||
                        field.name.contains("recipient", ignoreCase = true) ||
                        field.name.contains("number", ignoreCase = true)
                    put(field.name, if (isPhoneLike && !initialPhone.isNullOrBlank()) initialPhone else "")
                }
            }
        }
        val initialAmount = when {
            !flow.hasAmountInput -> ""
            !prefillAmountText.isNullOrBlank() -> prefillAmountText
            else -> "0.1"
        }
        _uiState.update {
            it.copy(
                preFlight = PreFlightState(
                    flow = flow,
                    entryCode = prefillEntryCode?.takeIf { it.isNotBlank() } ?: flow.defaultEntry,
                    amountText = initialAmount,
                    variableValues = initialVars,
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

    fun updatePreFlightVariable(name: String, value: String) {
        _uiState.update { state ->
            val current = state.preFlight ?: return@update state
            state.copy(
                preFlight = current.copy(
                    variableValues = current.variableValues + (name to value),
                )
            )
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

    fun markRunStarted(flow: CatalogFlow, entryCode: String, simLabel: String? = null) {
        lastRunFlow = flow
        lastRunEntry = entryCode
        lastRunSimLabel = simLabel
        lastObservedRunning = true
        if (flow.isUserSaved) {
            repository?.let { repo ->
                viewModelScope.launch { repo.markSavedFlowUsed(flow.id) }
            }
        }
    }

    fun setGeneratedFlowSummary(summary: String?) {
        _uiState.update { it.copy(generatedFlowSummary = summary) }
    }

    fun clearFlowLibraryMessage() {
        _uiState.update { it.copy(flowLibraryMessage = null) }
    }

    fun saveFlowFromJson(rawJson: String, source: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            val result = repo.saveFlowFromJson(rawJson, source)
            val msg = when (result) {
                is SaveFlowResult.Success ->
                    "Saved '${result.flowName}' (${result.stateCount} steps) to My Flows."
                is SaveFlowResult.Error -> result.message
            }
            _uiState.update { it.copy(flowLibraryMessage = msg) }
        }
    }

    fun deleteSavedFlow(id: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.deleteSavedFlow(id)
            _uiState.update { it.copy(flowLibraryMessage = "Removed flow from local library.") }
        }
    }

    fun deleteHistoryEntry(id: Long) {
        val repo = repository
        if (repo != null) {
            viewModelScope.launch { repo.deleteHistory(id) }
        } else {
            _uiState.update { state -> state.copy(history = state.history.filterNot { it.id == id }) }
        }
    }

    fun clearHistory() {
        val repo = repository
        if (repo != null) {
            viewModelScope.launch { repo.clearHistory() }
        } else {
            _uiState.update { it.copy(history = emptyList()) }
        }
    }

    fun saveFavorite(label: String, phoneNumber: String, mccMnc: String? = null) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.saveFavorite(label, phoneNumber, mccMnc)
        }
    }

    fun selectFavoriteForNextFlow(favorite: FavoriteRecipient) {
        _uiState.update { it.copy(activeFavoritePhone = favorite.phoneNumber) }
        repository?.let { repo ->
            viewModelScope.launch { repo.bumpFavoriteUsage(favorite.id) }
        }
    }

    fun clearActiveFavorite() {
        _uiState.update { it.copy(activeFavoritePhone = null) }
    }

    fun deleteFavorite(id: Long) {
        val repo = repository ?: return
        viewModelScope.launch { repo.deleteFavorite(id) }
    }

    fun setCheckingBalance(checking: Boolean) {
        _uiState.update { it.copy(isCheckingBalance = checking, silentBalanceError = if (checking) null else it.silentBalanceError) }
    }

    fun setSilentBalanceError(message: String?) {
        _uiState.update { it.copy(isCheckingBalance = false, silentBalanceError = message) }
    }

    fun recordSilentResult(
        label: String,
        code: String,
        mccMnc: String,
        responseText: String,
        timestampMs: Long,
        simLabel: String? = null,
    ) {
        _uiState.update { it.copy(isCheckingBalance = false, silentBalanceError = null) }
        val resolved = UssdOutcomeResolver.resolve("Done — $label", responseText)
        val entry = HistoryEntry(
            id = nextHistoryId++,
            flowId = "tier1-${code.filter { it.isDigit() }}",
            flowTitle = "$label (Silent)",
            mccMnc = mccMnc,
            entryCode = code,
            timestampMs = timestampMs,
            status = resolved.status.toHistoryStatus(),
            summary = "Silent query via $code",
            receiptText = responseText,
            txId = resolved.txId,
            amountGhs = resolved.amountGhs,
            feeGhs = resolved.feeGhs,
            simLabel = simLabel,
        )
        val repo = repository
        if (repo != null) {
            viewModelScope.launch { repo.recordHistory(entry) }
        } else {
            _uiState.update { it.copy(history = listOf(entry) + it.history) }
        }
    }

    fun onCoordinatorStateChanged(runnerState: FlowUiState, nowMs: Long = System.currentTimeMillis()) {
        val wasRunning = lastObservedRunning
        lastObservedRunning = runnerState.isRunning
        if (wasRunning && !runnerState.isRunning) {
            val flow = lastRunFlow ?: FlowCatalog.bundled.first()
            val resolved = UssdOutcomeResolver.resolve(runnerState.statusText, runnerState.lastResultText)
            val entry = HistoryEntry(
                id = nextHistoryId++,
                flowId = flow.id,
                flowTitle = flow.title,
                mccMnc = flow.mccMnc,
                entryCode = lastRunEntry.ifBlank { flow.defaultEntry },
                timestampMs = runnerState.lastResultTimestampMs ?: nowMs,
                status = resolved.status.toHistoryStatus(),
                summary = runnerState.statusText,
                receiptText = runnerState.lastResultText,
                txId = resolved.txId,
                amountGhs = resolved.amountGhs,
                feeGhs = resolved.feeGhs,
                simLabel = lastRunSimLabel,
            )
            val repo = repository
            if (repo != null) {
                viewModelScope.launch { repo.recordHistory(entry) }
            } else {
                _uiState.update { it.copy(history = listOf(entry) + it.history) }
            }
            lastRunFlow = null
            lastRunSimLabel = null
        }
    }

    companion object {
        fun factory(repository: HandsfreeRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HandsfreeViewModel(repository) as T
                }
            }
    }
}
