package com.handsfree.core.engine

enum class ShortcodeCategory {
    AIRTIME_BALANCE,
    DATA_BALANCE,
    MY_NUMBER,
}

data class Tier1Shortcode(
    val id: String,
    val label: String,
    val code: String,
    val mccMnc: String?, // null = universal across Ghana networks
    val category: ShortcodeCategory,
)

/**
 * Single-shot Ghana USSD queries suitable for Tier 1 silent `TelephonyManager.sendUssdRequest()`.
 * Verified against 2025-2026 MTN, Telecel, and AT Ghana shortcode directories.
 */
object GhanaShortcodes {

    val all: List<Tier1Shortcode> = listOf(
        Tier1Shortcode(
            id = "gh-airtime-balance",
            label = "Airtime Bal",
            code = "*124#",
            mccMnc = null,
            category = ShortcodeCategory.AIRTIME_BALANCE,
        ),
        Tier1Shortcode(
            id = "telecel-data-balance",
            label = "Telecel Data",
            code = "*126#",
            mccMnc = "620-02",
            category = ShortcodeCategory.DATA_BALANCE,
        ),
        Tier1Shortcode(
            id = "at-data-balance",
            label = "AT Data",
            code = "*504#",
            mccMnc = "620-03",
            category = ShortcodeCategory.DATA_BALANCE,
        ),
        Tier1Shortcode(
            id = "mtn-my-number",
            label = "MTN Number",
            code = "*156#",
            mccMnc = "620-01",
            category = ShortcodeCategory.MY_NUMBER,
        ),
        Tier1Shortcode(
            id = "telecel-my-number",
            label = "Telecel Num",
            code = "*127#",
            mccMnc = "620-02",
            category = ShortcodeCategory.MY_NUMBER,
        ),
        Tier1Shortcode(
            id = "at-my-number",
            label = "AT Number",
            code = "*703#",
            mccMnc = "620-03",
            category = ShortcodeCategory.MY_NUMBER,
        ),
    )

    fun byId(id: String): Tier1Shortcode? = all.firstOrNull { it.id == id }

    fun myNumberFor(mccMnc: String?): Tier1Shortcode = when (mccMnc) {
        "620-02" -> all.first { it.id == "telecel-my-number" }
        "620-03" -> all.first { it.id == "at-my-number" }
        else -> all.first { it.id == "mtn-my-number" }
    }

    fun dataBalanceFor(mccMnc: String?): Tier1Shortcode? = when (mccMnc) {
        "620-02" -> all.first { it.id == "telecel-data-balance" }
        "620-03" -> all.first { it.id == "at-data-balance" }
        else -> null // MTN data balance uses interactive *138# flow (Tier 2)
    }
}
