package com.handsfree.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.handsfree.core.engine.UssdOutcomeResolver
import com.handsfree.data.AtlasBundleSync
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FavoriteRecipient
import com.handsfree.data.FlowCatalog
import com.handsfree.data.HandsfreeRepository
import com.handsfree.data.HistoryEntry
import com.handsfree.data.HistoryStatus
import com.handsfree.data.SaveFlowResult
import com.handsfree.data.toHistoryStatus
import com.handsfree.exec.FlowUiState
import com.handsfree.telecom.SimProfile
import com.handsfree.telecom.SimRoutingPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(val label: String) {
    HOME("Home"),
    FLOWS("Flows"),
    HISTORY("History"),
}

enum class OnboardingStep {
    WELCOME,
    DISCLOSURE,
}

data class ActiveFlowSession(
    val flow: CatalogFlow,
    val entryCode: String,
    val isRunning: Boolean,
    val summary: String = "Running…",
    val outcomeStatus: HistoryStatus? = null,
    val receiptText: String? = null,
    val txId: String? = null,
    val amountGhs: Double? = null,
    val feeGhs: Double? = null,
    val prefillAmountText: String? = null,
    val startedAtMs: Long = 0L,
    val subscriptionId: Int? = null,
    val simLabel: String? = null,
)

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
                    !field.required || field.name.equals("reference", ignoreCase = true)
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
        flow.variables.forEach { field ->
            if (field.name.equals("reference", ignoreCase = true) && get(field.name).isNullOrBlank()) {
                put(field.name, "Handsfree")
            }
        }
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
    val settingsOpen: Boolean = false,
    val onboardingStep: OnboardingStep = OnboardingStep.WELCOME,
    val flowFilterMccMnc: String? = null,
    val preFlight: PreFlightState? = null,
    val activeSession: ActiveFlowSession? = null,
    val history: List<HistoryEntry> = emptyList(),
    val savedFlows: List<CatalogFlow> = emptyList(),
    val favorites: List<FavoriteRecipient> = emptyList(),
    val availableSims: List<SimProfile> = emptyList(),
    val flowLibraryMessage: String? = null,
    val activeFavoritePhone: String? = null,
    val isSyncingAtlas: Boolean = false,
)

/**
 * UDF state holder owning 3-tab navigation, pushed Settings screen, pre-flight review,
 * dedicated full-screen USSD flow session state, encrypted history, saved flows, and favorites.
 */
class HandsfreeViewModel(
    private val repository: HandsfreeRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HandsfreeUiState())
    val uiState: StateFlow<HandsfreeUiState> = _uiState.asStateFlow()

    private var lastObservedRunning: Boolean = false
    private var lastRunFlow: CatalogFlow? = null
    private var lastRunEntry: String = ""
    private var lastRunSubscriptionId: Int? = null
    private var lastRunSimLabel: String? = null
    private var lastRunAmountPrefill: String? = null
    private var lastRunStartedAtMs: Long = 0L
    private var nextHistoryId: Long = 1L
    private var hasAutoSyncedAtlas: Boolean = false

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
        _uiState.update { it.copy(activeTab = tab, settingsOpen = false) }
    }

    fun openSettings() {
        _uiState.update { it.copy(settingsOpen = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(settingsOpen = false) }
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
        val initialAmount = when {
            !flow.hasAmountInput -> ""
            !prefillAmountText.isNullOrBlank() -> prefillAmountText
            else -> "0.1"
        }
        val parsedInitialAmount = initialAmount.trim().toDoubleOrNull()
        val initialPhone = prefillPhone ?: _uiState.value.activeFavoritePhone
        val initialVars = buildMap {
            flow.variables.forEach { field ->
                if (!PreFlightState.isAmountField(field.name, field.type)) {
                    val isPhoneLike = field.name.contains("phone", ignoreCase = true) ||
                        field.name.contains("recipient", ignoreCase = true) ||
                        field.name.contains("number", ignoreCase = true)
                    val resolved = field.resolvedChoices(parsedInitialAmount)
                    val initial = when {
                        resolved.isNotEmpty() -> resolved.first().first
                        isPhoneLike && !initialPhone.isNullOrBlank() -> initialPhone
                        else -> ""
                    }
                    put(field.name, initial)
                }
            }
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
            val current = state.preFlight ?: return@update state
            val amount = value.trim().toDoubleOrNull()
            val updatedVars = current.variableValues.toMutableMap()
            current.flow.variables.forEach { field ->
                if (field.choiceRanges.isNotEmpty()) {
                    val allowed = field.resolvedChoices(amount)
                    val existing = updatedVars[field.name]
                    if (existing == null || allowed.none { it.first == existing }) {
                        updatedVars[field.name] = allowed.first().first
                    }
                }
            }
            state.copy(
                preFlight = current.copy(
                    amountText = value,
                    variableValues = updatedVars,
                ),
            )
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

    fun markRunStarted(
        flow: CatalogFlow,
        entryCode: String,
        simLabel: String? = null,
        amountPrefill: String? = null,
        subscriptionId: Int? = null,
        startedAtMs: Long = System.currentTimeMillis(),
    ) {
        lastRunFlow = flow
        lastRunEntry = entryCode
        lastRunSubscriptionId = subscriptionId
        lastRunSimLabel = simLabel
        lastRunAmountPrefill = amountPrefill
        lastRunStartedAtMs = startedAtMs
        lastObservedRunning = true
        _uiState.update {
            it.copy(
                activeSession = ActiveFlowSession(
                    flow = flow,
                    entryCode = entryCode,
                    isRunning = true,
                    summary = "Running…",
                    prefillAmountText = amountPrefill,
                    startedAtMs = startedAtMs,
                    subscriptionId = subscriptionId,
                    simLabel = simLabel,
                )
            )
        }
        if (flow.isUserSaved) {
            repository?.let { repo ->
                viewModelScope.launch { repo.markSavedFlowUsed(flow.id) }
            }
        }
    }

    fun dismissSession() {
        _uiState.update { it.copy(activeSession = null) }
    }

    fun clearFlowLibraryMessage() {
        _uiState.update { it.copy(flowLibraryMessage = null) }
    }

    fun syncFromAtlas(context: Context, force: Boolean = false) {
        val repo = repository ?: return
        if (!force && hasAutoSyncedAtlas) return
        if (_uiState.value.isSyncingAtlas) return
        hasAutoSyncedAtlas = true
        _uiState.update { it.copy(isSyncingAtlas = true) }
        val appContext = context.applicationContext
        val targets = _uiState.value.availableSims
            .mapNotNull { it.mccMnc?.takeIf(String::isNotBlank) }
            .distinct()
            .ifEmpty { listOf("620-01", "620-02", "620-03") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AtlasBundleSync.syncCarriers(
                    context = appContext,
                    repository = repo,
                    mccMncList = targets,
                    force = force,
                )
            }
            _uiState.update {
                it.copy(
                    isSyncingAtlas = false,
                    flowLibraryMessage = result.toSummaryMessage(),
                )
            }
        }
    }

    fun saveFlowFromJson(rawJson: String, source: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            val result = repo.saveFlowFromJson(rawJson, source)
            val msg = when (result) {
                is SaveFlowResult.Success ->
                    "Saved '${result.flowName}'"
                is SaveFlowResult.Error -> result.message
            }
            _uiState.update { it.copy(flowLibraryMessage = msg) }
        }
    }

    fun deleteSavedFlow(id: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.deleteSavedFlow(id)
            _uiState.update { it.copy(flowLibraryMessage = "Removed flow") }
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

    private var lastObservedAwaitingPin: Boolean = false

    fun onCoordinatorStateChanged(runnerState: FlowUiState, nowMs: Long = System.currentTimeMillis()) {
        val wasRunning = lastObservedRunning
        val wasAwaitingPin = lastObservedAwaitingPin
        val isPinWait = !runnerState.isRunning &&
            runnerState.statusText.contains("PinGate", ignoreCase = true)
        lastObservedRunning = runnerState.isRunning
        lastObservedAwaitingPin = isPinWait

        val transitionedFromRun = wasRunning && !runnerState.isRunning
        val transitionedFromPin = wasAwaitingPin && !runnerState.isRunning && !isPinWait && !runnerState.lastResultText.isNullOrBlank()

        if (transitionedFromRun || transitionedFromPin) {
            val currentSession = _uiState.value.activeSession
            val flow = lastRunFlow ?: currentSession?.flow ?: FlowCatalog.bundled.first()
            val entryCode = lastRunEntry.ifBlank { currentSession?.entryCode ?: flow.defaultEntry }
            val resolved = UssdOutcomeResolver.resolve(runnerState.statusText, runnerState.lastResultText)
            val status = resolved.status.toHistoryStatus()
            val entry = HistoryEntry(
                id = nextHistoryId++,
                flowId = flow.id,
                flowTitle = flow.title,
                mccMnc = flow.mccMnc,
                entryCode = entryCode,
                timestampMs = runnerState.lastResultTimestampMs ?: nowMs,
                status = status,
                summary = runnerState.statusText,
                receiptText = runnerState.lastResultText,
                txId = resolved.txId,
                amountGhs = resolved.amountGhs,
                feeGhs = resolved.feeGhs,
                simLabel = lastRunSimLabel ?: currentSession?.simLabel,
            )
            _uiState.update { state ->
                state.copy(
                    activeSession = ActiveFlowSession(
                        flow = flow,
                        entryCode = entryCode,
                        isRunning = false,
                        summary = runnerState.statusText,
                        outcomeStatus = status,
                        receiptText = runnerState.lastResultText,
                        txId = resolved.txId,
                        amountGhs = resolved.amountGhs,
                        feeGhs = resolved.feeGhs,
                        prefillAmountText = lastRunAmountPrefill ?: currentSession?.prefillAmountText,
                        startedAtMs = if (lastRunStartedAtMs > 0L) lastRunStartedAtMs else (currentSession?.startedAtMs ?: 0L),
                        subscriptionId = lastRunSubscriptionId ?: currentSession?.subscriptionId,
                        simLabel = lastRunSimLabel ?: currentSession?.simLabel,
                    ),
                )
            }
            if (!isPinWait) {
                val repo = repository
                if (repo != null) {
                    viewModelScope.launch { repo.recordHistory(entry) }
                } else {
                    _uiState.update { it.copy(history = listOf(entry) + it.history) }
                }
                lastRunFlow = null
                lastRunSubscriptionId = null
                lastRunSimLabel = null
                lastRunAmountPrefill = null
            }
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
