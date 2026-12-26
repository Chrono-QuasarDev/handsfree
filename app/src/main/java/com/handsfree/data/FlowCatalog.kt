package com.handsfree.data

import com.handsfree.core.engine.FsmAction
import com.handsfree.core.engine.FsmFlow

enum class FlowKind {
    TELECEL_FLEXI_FSM,
    MTN_DATA_BALANCE_LEGACY,
    CUSTOM_FSM,
}

data class CatalogVariableField(
    val name: String,
    val label: String,
    val type: String,
    val min: Double? = null,
    val max: Double? = null,
    val pattern: String? = null,
    val required: Boolean = true,
)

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
)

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
            networkName = "Telecel Ghana",
            mccMnc = "620-02",
            defaultEntry = "*700#",
            description = "Buy a 1-day Flexi data bundle with Airtime. Final receipt stays open on screen.",
            stepsPreview = listOf("Buy Data", "Flexi", "Amount", "1 day", "Airtime", "Receipt"),
            kind = FlowKind.TELECEL_FLEXI_FSM,
            hasAmountInput = true,
            minAmount = 0.02,
            maxAmount = 999.99,
            noPinWarning = "Paying with Airtime completes immediately with no PIN prompt.",
            variables = listOf(
                CatalogVariableField(
                    name = "amount_ghs",
                    label = "Amount (GHS)",
                    type = "decimal",
                    min = 0.02,
                    max = 999.99,
                    required = true,
                )
            ),
        ),
        CatalogFlow(
            id = "mtn-gh-data-balance",
            title = "MTN Data Balance",
            shortTitle = "Data Balance",
            networkName = "MTN Ghana",
            mccMnc = "620-01",
            defaultEntry = "*138#",
            description = "Walks Bundle Portal → More → Check Bundle Balance safely.",
            stepsPreview = listOf("More", "Check Balance", "Result"),
            kind = FlowKind.MTN_DATA_BALANCE_LEGACY,
            hasAmountInput = false,
        ),
    )

    fun byId(id: String): CatalogFlow? = bundled.firstOrNull { it.id == id }

    fun carrierLabel(mccMnc: String): String = when (mccMnc) {
        "620-01" -> "MTN Ghana"
        "620-02" -> "Telecel Ghana"
        "620-03" -> "AT Ghana"
        else -> mccMnc
    }

    fun shortCarrierLabel(mccMnc: String): String = when (mccMnc) {
        "620-01" -> "MTN"
        "620-02" -> "Telecel"
        "620-03" -> "AT"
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
            description = "Saved locally on device (${flow.states.size} steps, ${flow.category}).",
            stepsPreview = steps.take(6),
            kind = FlowKind.CUSTOM_FSM,
            hasAmountInput = amountVar != null,
            minAmount = amountVar?.min,
            maxAmount = amountVar?.max,
            noPinWarning = if (hasPinStop) null else "Stops only on password/PIN fields detected at runtime.",
            isUserSaved = true,
            variables = varFields,
        )
    }
}
