package com.handsfree.exec

/**
 * Single source of truth for allowed Android telephony/dialer packages across
 * AOSP, Samsung One UI, Transsion (Tecno/Infinix/itel HiOS/XOS), Xiaomi (MIUI/HyperOS),
 * MediaTek, and Google Dialer.
 *
 * Kept strictly in sync with `app/src/main/res/xml/accessibility_service_config.xml`.
 * Never add `com.android.systemui`, `com.android.settings`, or messaging apps.
 */
object OemTelephonyPackages {
    val ALLOWED: Set<String> = setOf(
        "com.android.phone",
        "com.android.telephony",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.google.android.dialer",
        "com.mediatek.dialer",
        "com.transsion.dialer",
        "com.sh.smart.caller",
        "com.miui.phone",
    )

    fun isAllowed(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && packageName in ALLOWED
}
