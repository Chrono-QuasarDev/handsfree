package com.handsfree.telecom

import android.content.Context
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager

data class SimProfile(
    val slotIndex: Int,
    val subscriptionId: Int,
    val displayName: String,
    val carrierName: String,
    val mccMnc: String?,
) {
    val label: String
        get() = "SIM ${slotIndex + 1} · ${displayName.ifBlank { carrierName.ifBlank { "Carrier" } }}"
}

/**
 * Pure JVM SIM selection policy (unit-testable without Robolectric).
 * Prefers explicit user override for a carrier, then matching MCC-MNC, then matching carrier name.
 */
object SimRoutingPolicy {
    fun chooseBestSim(
        sims: List<SimProfile>,
        targetMccMnc: String,
        preferredSubId: Int? = null,
    ): SimProfile? {
        if (sims.isEmpty()) return null
        if (preferredSubId != null) {
            sims.firstOrNull { it.subscriptionId == preferredSubId }?.let { return it }
        }
        sims.firstOrNull { it.mccMnc == targetMccMnc }?.let { return it }
        val carrierKeyword = when (targetMccMnc) {
            "620-01" -> "mtn"
            "620-02" -> "telecel"
            "620-03" -> "airtel"
            else -> null
        }
        if (carrierKeyword != null) {
            sims.firstOrNull {
                it.carrierName.contains(carrierKeyword, ignoreCase = true) ||
                    it.displayName.contains(carrierKeyword, ignoreCase = true)
            }?.let { return it }
            if (targetMccMnc == "620-02") {
                sims.firstOrNull {
                    it.carrierName.contains("vodafone", ignoreCase = true) ||
                        it.displayName.contains("vodafone", ignoreCase = true)
                }?.let { return it }
            }
        }
        return sims.firstOrNull()
    }
}

/**
 * Zero-extra-permission dual-SIM adapter modeled on DadPay's SimRouter.
 * Gracefully degrades to System Default SIM when READ_PHONE_STATE is not requested.
 */
object SimRouter {

    fun listActiveSims(context: Context): List<SimProfile> = try {
        val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        @Suppress("MissingPermission")
        val subs = sm.activeSubscriptionInfoList ?: return emptyList()
        subs.map { info ->
            val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.mccString
            } else {
                @Suppress("DEPRECATION")
                info.mcc.takeIf { it > 0 }?.toString()
            }
            val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.mncString
            } else {
                @Suppress("DEPRECATION")
                info.mnc.takeIf { it >= 0 }?.toString()?.padStart(2, '0')
            }
            val mccMnc = if (!mcc.isNullOrBlank() && !mnc.isNullOrBlank()) "$mcc-$mnc" else null
            SimProfile(
                slotIndex = info.simSlotIndex,
                subscriptionId = info.subscriptionId,
                displayName = info.displayName?.toString().orEmpty(),
                carrierName = info.carrierName?.toString().orEmpty(),
                mccMnc = mccMnc,
            )
        }.sortedBy { it.slotIndex }
    } catch (_: SecurityException) {
        emptyList()
    }

    fun resolvePhoneAccountHandle(context: Context, subscriptionId: Int?): PhoneAccountHandle? {
        if (subscriptionId == null) return null
        return try {
            val tm = context.getSystemService(TelecomManager::class.java) ?: return null
            @Suppress("MissingPermission")
            val handles = tm.callCapablePhoneAccounts ?: return null
            val subIdStr = subscriptionId.toString()
            handles.firstOrNull { handle -> handle.id == subIdStr || handle.id.contains(subIdStr) }
        } catch (_: SecurityException) {
            null
        }
    }
}
