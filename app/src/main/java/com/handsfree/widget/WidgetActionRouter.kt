package com.handsfree.widget

enum class WidgetAction(val rawValue: String) {
    OPEN_TELECEL_FLEXI("flexi_data"),
    CHECK_AIRTIME_BALANCE("check_balance"),
    OPEN_MTN_DATA_BALANCE("mtn_data"),
}

/**
 * Pure JVM router mapping home-screen widget extras to safe in-app actions.
 * Always opens pre-flight review or Tier 1 read-only balance check — never auto-dials financial commits.
 */
object WidgetActionRouter {
    const val EXTRA_WIDGET_ACTION = "com.handsfree.EXTRA_WIDGET_ACTION"

    fun parse(rawAction: String?): WidgetAction? =
        WidgetAction.entries.firstOrNull { it.rawValue == rawAction }
}
