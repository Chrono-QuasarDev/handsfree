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
        sims.firstOrNull { matchesCarrier(it, targetMccMnc) }?.let { return it }
        return sims.firstOrNull()
    }

    fun matchesCarrier(sim: SimProfile, targetMccMnc: String): Boolean {
        if (targetMccMnc == "all" || targetMccMnc.isBlank()) return true
        if (sim.mccMnc == targetMccMnc) return true
        return detectKnownCarrier(sim) == targetMccMnc
    }

    /**
     * Returns false ONLY when [sims] is non-empty, every active SIM maps to a known Ghana
     * carrier, and none of them match [targetMccMnc]. Returns true for "all" codes, empty SIM
     * lists, or when any SIM has unknown carrier metadata (never falsely locks out valid users).
     */
    fun hasMatchingSim(sims: List<SimProfile>, targetMccMnc: String): Boolean {
        if (targetMccMnc == "all" || targetMccMnc.isBlank() || sims.isEmpty()) return true
        if (sims.any { matchesCarrier(it, targetMccMnc) }) return true
        return sims.any { detectKnownCarrier(it) == null }
    }

    /**
     * Returns true ONLY when we have positive evidence that [sim] belongs to a DIFFERENT
     * Ghana carrier than [targetMccMnc]. Never false-positives on missing SIM metadata.
     */
    fun isCarrierMismatch(sim: SimProfile?, targetMccMnc: String): Boolean {
        if (sim == null || targetMccMnc == "all" || targetMccMnc.isBlank()) return false
        val detected = detectKnownCarrier(sim) ?: return false
        return detected != targetMccMnc
    }

    fun detectKnownCarrier(sim: SimProfile): String? {
        if (sim.mccMnc in KNOWN_GHANA_CODES) return sim.mccMnc
        val combined = "${sim.carrierName} ${sim.displayName}".lowercase()
        return when {
            combined.contains("mtn") -> "620-01"
            combined.contains("telecel") || combined.contains("vodafone") -> "620-02"
            combined.contains("airtel") || combined.contains("tigo") -> "620-03"
            else -> null
        }
    }

    fun carrierNameFor(mccMnc: String?): String = when (mccMnc) {
        "620-01" -> "MTN"
        "620-02" -> "Telecel"
        "620-03" -> "AT"
        else -> "this SIM"
    }

    private val KNOWN_GHANA_CODES = setOf("620-01", "620-02", "620-03")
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
