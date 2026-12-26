package com.handsfree.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GhanaFeeEstimatorTest {

    @Test
    fun zeroAndNegativeAmountsReturnZeroWithNoELevy() {
        val zero = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.P2P_ON_NET, 0.0)
        assertEquals(0.0, zero.operatorFeeGhs, 0.001)
        assertEquals(0.0, zero.eLevyGhs, 0.001)
        assertEquals(0.0, zero.totalGhs, 0.001)

        val neg = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.CASH_OUT, -25.0)
        assertEquals(0.0, neg.totalGhs, 0.001)
        assertTrue(neg.note.contains("No E-Levy"))
    }

    @Test
    fun mtnOnNetAndInteropP2pCapAt750WithNoELevy() {
        val small = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.P2P_ON_NET, 100.0)
        assertEquals(0.75, small.operatorFeeGhs, 0.001)
        assertEquals(0.0, small.eLevyGhs, 0.001)
        assertEquals(100.75, small.totalGhs, 0.001)

        val huge = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.P2P_ON_NET, 5_000.0)
        assertEquals(7.50, huge.operatorFeeGhs, 0.001)

        val interop = GhanaFeeEstimator.estimate("620-02", MoMoTransferType.P2P_INTEROP, 200.0)
        assertEquals(1.50, interop.operatorFeeGhs, 0.001)
    }

    @Test
    fun telecelOnNetP2pIsFreeAndAtUsesEstimate() {
        val telecel = GhanaFeeEstimator.estimate("620-02", MoMoTransferType.P2P_ON_NET, 500.0)
        assertEquals(0.0, telecel.operatorFeeGhs, 0.001)
        assertEquals(500.0, telecel.totalGhs, 0.001)

        val at = GhanaFeeEstimator.estimate("620-03", MoMoTransferType.P2P_ON_NET, 200.0)
        assertEquals(1.50, at.operatorFeeGhs, 0.001)

        val unknown = GhanaFeeEstimator.estimate("620-99", MoMoTransferType.P2P_ON_NET, 100.0)
        assertEquals(0.75, unknown.operatorFeeGhs, 0.001)
    }

    @Test
    fun cashOutHandlesMinimumTelecelTierAnd20GhsCap() {
        val telecelSmall = GhanaFeeEstimator.estimate("620-02", MoMoTransferType.CASH_OUT, 20.0)
        assertEquals(0.50, telecelSmall.operatorFeeGhs, 0.001)

        val mid = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.CASH_OUT, 300.0)
        assertEquals(3.00, mid.operatorFeeGhs, 0.001)

        val capped = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.CASH_OUT, 2_500.0)
        assertEquals(20.00, capped.operatorFeeGhs, 0.001)
    }

    @Test
    fun walletToBankIsCurrentlyFreePostELevy() {
        val bank = GhanaFeeEstimator.estimate("620-01", MoMoTransferType.WALLET_TO_BANK, 1_000.0)
        assertEquals(0.0, bank.operatorFeeGhs, 0.001)
        assertEquals(0.0, bank.eLevyGhs, 0.001)
        assertEquals(1_000.0, bank.totalGhs, 0.001)
    }

    @Test
    fun ghanaShortcodesResolveByCarrierCorrectly() {
        assertEquals("*124#", GhanaShortcodes.byId("gh-airtime-balance")?.code)
        assertEquals("*156#", GhanaShortcodes.myNumberFor("620-01").code)
        assertEquals("*127#", GhanaShortcodes.myNumberFor("620-02").code)
        assertEquals("*703#", GhanaShortcodes.myNumberFor("620-03").code)
        assertEquals("*126#", GhanaShortcodes.dataBalanceFor("620-02")?.code)
        assertEquals("*504#", GhanaShortcodes.dataBalanceFor("620-03")?.code)
        assertNull(GhanaShortcodes.dataBalanceFor("620-01"))
    }
}
