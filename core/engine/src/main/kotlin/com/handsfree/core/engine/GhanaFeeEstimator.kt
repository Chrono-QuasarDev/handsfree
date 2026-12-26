package com.handsfree.core.engine

import kotlin.math.roundToLong

enum class MoMoTransferType(val label: String) {
    P2P_ON_NET("Send (same network)"),
    P2P_INTEROP("Send (other network)"),
    CASH_OUT("Cash Out"),
    WALLET_TO_BANK("To Bank"),
}

data class FeeEstimate(
    val amountGhs: Double,
    val operatorFeeGhs: Double,
    val eLevyGhs: Double,
    val totalGhs: Double,
    val note: String,
    val isEstimate: Boolean = true,
)

/**
 * Pure JVM Ghana Mobile Money fee estimator reflecting the post-E-Levy repeal
 * environment (Act 1127, effective 2 April 2025: E-Levy = GHS 0.00).
 * Always clearly labeled as an estimate — carrier confirmation prompts remain authoritative.
 */
object GhanaFeeEstimator {

    const val E_LEVY_NOTE = "No E-Levy (repealed Apr 2025)"

    fun estimate(
        mccMnc: String,
        transferType: MoMoTransferType,
        amountGhs: Double,
    ): FeeEstimate {
        val safeAmount = if (amountGhs.isFinite() && amountGhs > 0.0) round2(amountGhs) else 0.0
        if (safeAmount == 0.0) {
            return FeeEstimate(
                amountGhs = 0.0,
                operatorFeeGhs = 0.0,
                eLevyGhs = 0.0,
                totalGhs = 0.0,
                note = E_LEVY_NOTE,
            )
        }

        val (rawFee, detail) = when (transferType) {
            MoMoTransferType.WALLET_TO_BANK ->
                0.0 to "$E_LEVY_NOTE · Bank transfer est. free (verify prompt)"
            MoMoTransferType.CASH_OUT -> estimateCashOut(mccMnc, safeAmount)
            MoMoTransferType.P2P_ON_NET -> estimateOnNetP2p(mccMnc, safeAmount)
            MoMoTransferType.P2P_INTEROP -> estimateInteropP2p(safeAmount)
        }

        val fee = round2(rawFee)
        return FeeEstimate(
            amountGhs = safeAmount,
            operatorFeeGhs = fee,
            eLevyGhs = 0.0,
            totalGhs = round2(safeAmount + fee),
            note = detail,
        )
    }

    private fun estimateCashOut(mccMnc: String, amount: Double): Pair<Double, String> {
        val fee = when {
            mccMnc == "620-02" && amount <= 50.0 -> 0.50
            amount >= 2_000.0 -> 20.00
            else -> amount * 0.01
        }
        return fee to "$E_LEVY_NOTE · Cash-out ~1% (cap GHS 20)"
    }

    private fun estimateOnNetP2p(mccMnc: String, amount: Double): Pair<Double, String> = when (mccMnc) {
        "620-02" -> 0.0 to "$E_LEVY_NOTE · Telecel Cash P2P is free"
        "620-01" -> minOf(amount * 0.0075, 7.50) to "$E_LEVY_NOTE · Est. 0.75% (cap GHS 7.50)"
        "620-03" -> minOf(amount * 0.0075, 7.50) to "$E_LEVY_NOTE · Est. ~0.75% (verify prompt)"
        else -> minOf(amount * 0.0075, 7.50) to "$E_LEVY_NOTE · Estimate only"
    }

    private fun estimateInteropP2p(amount: Double): Pair<Double, String> =
        minOf(amount * 0.0075, 7.50) to "$E_LEVY_NOTE · Interop est. 0.75% (cap GHS 7.50)"

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
}
