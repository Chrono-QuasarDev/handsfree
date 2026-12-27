package com.handsfree.data

import com.handsfree.core.engine.FsmAction
import com.handsfree.core.engine.FsmFlow
import com.handsfree.core.engine.GhanaShortcodes

enum class FlowKind {
    TELECEL_FLEXI_FSM,
    MTN_DATA_BALANCE_LEGACY,
    DIRECT_DIAL,
    CUSTOM_FSM,
}

data class ChoiceRange(
    val minInclusive: Double? = null,
    val maxExclusive: Double? = null,
    val choices: List<Pair<String, String>>,
) {
    fun matches(amount: Double): Boolean {
        val aboveMin = minInclusive == null || amount >= minInclusive
        val belowMax = maxExclusive == null || amount < maxExclusive
        return aboveMin && belowMax
    }
}

data class CatalogVariableField(
    val name: String,
    val label: String,
    val type: String,
    val min: Double? = null,
    val max: Double? = null,
    val pattern: String? = null,
    val required: Boolean = true,
    val choices: List<Pair<String, String>> = emptyList(),
    val choiceRanges: List<ChoiceRange> = emptyList(),
) {
    /**
     * Resolves selectable options dynamically from the entered amount when [choiceRanges]
     * is defined (e.g., Telecel Flexi Data 0–4 / 5–19 / 20+ tiers).
     */
    fun resolvedChoices(amount: Double?): List<Pair<String, String>> {
        if (choiceRanges.isEmpty()) return choices
        if (amount == null) return choiceRanges.first().choices
        return choiceRanges.firstOrNull { it.matches(amount) }?.choices
            ?: choiceRanges.last().choices
    }
}

data class CatalogFlow(
    val id: String,
    val title: String,
    val shortTitle: String,
    val networkName: String,
    val mccMnc: String,
    val defaultEntry: String,
    val description: String,
    val stepsPreview: List<String>,
    val kind: FlowKind,
    val hasAmountInput: Boolean = false,
    val minAmount: Double? = null,
    val maxAmount: Double? = null,
    val noPinWarning: String? = null,
    val isUserSaved: Boolean = false,
    val variables: List<CatalogVariableField> = emptyList(),
) {
    /**
     * True when the user must enter values (amount, phone, text) before dialing.
     * Zero-input flows launch straight into the dedicated running screen in one tap.
     */
    val requiresPreFlight: Boolean
        get() = hasAmountInput || variables.isNotEmpty()

    val hasPhoneInput: Boolean
        get() = variables.any { field ->
            field.name.contains("phone", ignoreCase = true) ||
                field.name.contains("recipient", ignoreCase = true) ||
                field.name.contains("number", ignoreCase = true) ||
                field.type.equals("phone", ignoreCase = true)
        }
}

enum class HistoryStatus {
    CONFIRMED,
    FAILED,
    PENDING,
    HALTED,
    STOPPED,
    UNKNOWN,
}

data class HistoryEntry(
    val id: Long,
    val flowId: String,
    val flowTitle: String,
    val mccMnc: String,
    val entryCode: String,
    val timestampMs: Long,
    val status: HistoryStatus,
    val summary: String,
    val receiptText: String? = null,
    val txId: String? = null,
    val amountGhs: Double? = null,
    val feeGhs: Double? = null,
    val simLabel: String? = null,
)

data class FavoriteRecipient(
    val id: Long,
    val label: String,
    val phoneNumber: String,
    val mccMnc: String? = null,
    val lastUsedAtMs: Long,
    val useCount: Int = 0,
)

object FlowCatalog {
    val bundled: List<CatalogFlow> = listOf(
        CatalogFlow(
            id = "telecel-gh-buy-flexi-data",
            title = "Telecel Flexi Data",
            shortTitle = "Flexi Data",
            networkName = "Telecel",
            mccMnc = "620-02",
            defaultEntry = "*700#",
            description = "Buy Flexi bundle via Airtime",
            stepsPreview = listOf("Buy Data", "Flexi", "Amount", "Bundle", "Airtime", "Receipt"),
            kind = FlowKind.TELECEL_FLEXI_FSM,
            hasAmountInput = true,
            minAmount = 0.02,
            maxAmount = 999.99,
            noPinWarning = "No PIN prompt — pays from Airtime.",
            variables = listOf(
                CatalogVariableField(
                    name = "amount_ghs",
                    label = "Amount (GHS)",
                    type = "decimal",
                    min = 0.02,
                    max = 999.99,
                    required = true,
                ),
                CatalogVariableField(
                    name = "bundle_validity",
                    label = "Bundle",
                    type = "choice",
                    required = false,
                    choiceRanges = listOf(
                        ChoiceRange(
                            minInclusive = null,
                            maxExclusive = 5.0,
                            choices = listOf(
                                "1 day" to "1 day",
                                "No expiry" to "No expiry",
                            ),
                        ),
                        ChoiceRange(
                            minInclusive = 5.0,
                            maxExclusive = 20.0,
                            choices = listOf(
                                "7 days" to "7 days",
                                "No expiry" to "No expiry",
                            ),
                        ),
                        ChoiceRange(
                            minInclusive = 20.0,
                            maxExclusive = null,
                            choices = listOf(
                                "30 days" to "30 days",
                                "No expiry" to "No expiry",
                            ),
                        ),
                    ),
                ),
            ),
        ),
        CatalogFlow(
            id = "mtn-gh-data-balance",
            title = "MTN Data Balance",
            shortTitle = "Data Balance",
            networkName = "MTN",
            mccMnc = "620-01",
            defaultEntry = "*138#",
            description = "Checks bundle balance",
            stepsPreview = listOf("More", "Check Balance", "Result"),
            kind = FlowKind.MTN_DATA_BALANCE_LEGACY,
            hasAmountInput = false,
        ),
    )

    val directCodes: List<CatalogFlow> = GhanaShortcodes.all.map { sc ->
        val mccMnc = sc.mccMnc ?: "all"
        val networkLabel = when (sc.mccMnc) {
            "620-01" -> "MTN"
            "620-02" -> "Telecel"
            "620-03" -> "AT"
            else -> "All networks"
        }
        val subtitle = when (sc.id) {
            "gh-airtime-balance" -> "Check airtime balance · ${sc.code}"
            "telecel-data-balance" -> "Check Telecel data · ${sc.code}"
            "at-data-balance" -> "Check AT data · ${sc.code}"
            else -> "Show your number · ${sc.code}"
        }
        CatalogFlow(
            id = sc.id,
            title = sc.label,
            shortTitle = sc.label,
            networkName = networkLabel,
            mccMnc = mccMnc,
            defaultEntry = sc.code,
            description = subtitle,
            stepsPreview = listOf(sc.code, "Result"),
            kind = FlowKind.DIRECT_DIAL,
            hasAmountInput = false,
        )
    }

    val allBuiltIn: List<CatalogFlow> = bundled + directCodes

    fun byId(id: String): CatalogFlow? = allBuiltIn.firstOrNull { it.id == id }

    fun carrierLabel(mccMnc: String): String = when (mccMnc) {
        "620-01" -> "MTN"
        "620-02" -> "Telecel"
        "620-03" -> "AT"
        "all" -> "All networks"
        else -> mccMnc
    }

    fun shortCarrierLabel(mccMnc: String): String = when (mccMnc) {
        "620-01" -> "MTN"
        "620-02" -> "Telecel"
        "620-03" -> "AT"
        "all" -> "All"
        else -> mccMnc
    }

    fun fromSavedFsm(flow: FsmFlow): CatalogFlow {
        val steps = flow.states.map { state ->
            when (val action = state.action) {
                is FsmAction.SelectOption -> action.synonyms.firstOrNull() ?: state.id
                is FsmAction.SendNextPage -> action.labels.firstOrNull() ?: "More"
                is FsmAction.InputVar -> action.varName
                is FsmAction.StopForPin -> "PIN (you)"
                is FsmAction.ParseResult -> "Receipt"
            }
        }
        val varFields = flow.variables.entries.map { (key, v) ->
            CatalogVariableField(
                name = key,
                label = v.label.ifBlank { key.replace('_', ' ').replaceFirstChar { it.uppercase() } },
                type = v.type,
                min = v.min,
                max = v.max,
                pattern = v.pattern,
                required = v.required,
            )
        }
        val amountVar = varFields.firstOrNull {
            it.name.contains("amount", ignoreCase = true) || it.type == "decimal"
        }
        val hasPinStop = flow.states.any { it.action is FsmAction.StopForPin }
        return CatalogFlow(
            id = flow.id,
            title = flow.name,
            shortTitle = flow.name.take(18),
            networkName = carrierLabel(flow.networkMccMnc),
            mccMnc = flow.networkMccMnc,
            defaultEntry = flow.entry,
            description = "Saved · ${flow.entry}",
            stepsPreview = steps.take(6),
            kind = FlowKind.CUSTOM_FSM,
            hasAmountInput = amountVar != null,
            minAmount = amountVar?.min,
            maxAmount = amountVar?.max,
            noPinWarning = if (hasPinStop) null else "Stops on PIN prompts.",
            isUserSaved = true,
            variables = varFields,
        )
    }
}
