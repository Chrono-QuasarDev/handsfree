package com.handsfree.telecom

import android.content.Context
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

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
 * Pure JVM SIM selection & SIM-based access control policy (unit-testable without Robolectric).
 * Scopes visible flows to only the carrier SIM(s) inserted on the device, while safely
 * showing all networks whenever SIM metadata is unavailable or unknown.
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

    /**
     * Returns the distinct known Ghana carriers active on this device (e.g. {"620-02"} for
     * single-SIM Telecel, or {"620-01", "620-02"} for dual-SIM MTN + Telecel).
     * Returns null when SIM info is empty or any SIM cannot be matched to a known carrier.
     */
    fun accessibleCarriers(sims: List<SimProfile>): Set<String>? {
        if (sims.isEmpty()) return null
        val detected = sims.map { detectKnownCarrier(it) }
        if (detected.any { it == null }) return null
        return detected.filterNotNull().toSet()
    }

    /**
     * SIM-based access control check for displaying flows.
     * - Universal ("all") flows are always visible.
     * - Single-SIM phone: only that SIM's carrier flows are visible.
     * - Dual-SIM phone: only those 2 SIMs' carrier flows are visible.
     * - Missing/unknown SIM metadata: returns true so valid users are never locked out.
     */
    fun isFlowVisibleForSims(sims: List<SimProfile>, targetMccMnc: String): Boolean {
        if (targetMccMnc == "all" || targetMccMnc.isBlank()) return true
        val allowed = accessibleCarriers(sims) ?: return true
        return targetMccMnc in allowed
    }

    fun matchesCarrier(sim: SimProfile, targetMccMnc: String): Boolean {
        if (targetMccMnc == "all" || targetMccMnc.isBlank()) return true
        if (normalizeGhanaMccMnc(sim.mccMnc) == targetMccMnc) return true
        return detectKnownCarrier(sim) == targetMccMnc
    }

    /**
     * Returns false ONLY when [sims] is non-empty, every active SIM maps to a known Ghana
     * carrier, and none of them match [targetMccMnc]. Returns true for "all" codes, empty SIM
     * lists, or when any SIM has unknown carrier metadata (never falsely locks out valid users).
     */
    fun hasMatchingSim(sims: List<SimProfile>, targetMccMnc: String): Boolean =
        isFlowVisibleForSims(sims, targetMccMnc)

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
        normalizeGhanaMccMnc(sim.mccMnc)?.let { return it }
        val combined = "${sim.carrierName} ${sim.displayName}".lowercase()
        return when {
            combined.contains("mtn") -> "620-01"
            combined.contains("telecel") || combined.contains("vodafone") -> "620-02"
            combined.contains("airtel") || combined.contains("tigo") || AT_WORD_REGEX.containsMatchIn(combined) -> "620-03"
            else -> null
        }
    }

    fun carrierNameFor(mccMnc: String?): String = when (mccMnc) {
        "620-01" -> "MTN"
        "620-02" -> "Telecel"
        "620-03" -> "AT"
        else -> "this SIM"
    }

    internal fun normalizeGhanaMccMnc(raw: String?): String? {
        val digits = raw?.filter { it.isDigit() } ?: return null
        if (digits.length != 5) return null
        val formatted = "${digits.substring(0, 3)}-${digits.substring(3, 5)}"
        return formatted.takeIf { it in KNOWN_GHANA_CODES }
    }

    private val KNOWN_GHANA_CODES = setOf("620-01", "620-02", "620-03")
    private val AT_WORD_REGEX = Regex("""\bat\b""")
}

/**
 * Dual-SIM carrier adapter backed by SubscriptionManager (requires READ_PHONE_STATE).
 * Safely falls back to TelephonyManager operator metadata if permission is declined.
 */
object SimRouter {

    fun listActiveSims(context: Context): List<SimProfile> {
        val fromSubscriptions = readFromSubscriptions(context)
        if (fromSubscriptions.isNotEmpty()) return fromSubscriptions
        return readFallbackFromTelephony(context)
    }

    private fun readFromSubscriptions(context: Context): List<SimProfile> = try {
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
            val mccMnc = if (!mcc.isNullOrBlank() && !mnc.isNullOrBlank()) {
                "$mcc-${mnc.padStart(2, '0')}"
            } else {
                null
            }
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

    private fun readFallbackFromTelephony(context: Context): List<SimProfile> {
        return try {
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return emptyList()
            val modemCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tm.activeModemCount
            } else {
                @Suppress("DEPRECATION")
                tm.phoneCount
            }.coerceAtLeast(1)

            val simOps = tm.simOperator.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val simNames = tm.simOperatorName.orEmpty().split(",").map { it.trim() }
            val netOps = tm.networkOperator.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val netNames = tm.networkOperatorName.orEmpty().split(",").map { it.trim() }

            val ops = if (simOps.isNotEmpty()) simOps else netOps
            val names = if (simOps.isNotEmpty()) simNames else netNames
            // Never assume a dual-SIM phone only has 1 SIM when READ_PHONE_STATE is denied
            // unless TelephonyManager explicitly reports at least one operator per modem slot.
            if (ops.isEmpty() || (modemCount > 1 && ops.size < modemCount)) return emptyList()

            ops.mapIndexedNotNull { index, rawOp ->
                val normalized = SimRoutingPolicy.normalizeGhanaMccMnc(rawOp)
                val name = names.getOrNull(index).orEmpty()
                val profile = SimProfile(
                    slotIndex = index,
                    subscriptionId = -(index + 1),
                    displayName = name,
                    carrierName = name,
                    mccMnc = normalized,
                )
                if (SimRoutingPolicy.detectKnownCarrier(profile) == null) null else profile
            }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun resolvePhoneAccountHandle(context: Context, subscriptionId: Int?): PhoneAccountHandle? {
        if (subscriptionId == null || subscriptionId < 0) return null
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
