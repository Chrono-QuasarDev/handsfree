package com.handsfree.data

enum class FlowKind {
    TELECEL_FLEXI_FSM,
    MTN_DATA_BALANCE_LEGACY,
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
)

enum class HistoryStatus {
    CONFIRMED,
    PENDING,
    HALTED,
    STOPPED,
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
}
