package com.handsfree.telecom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimRoutingPolicyTest {

    private val mtnSim = SimProfile(
        slotIndex = 0,
        subscriptionId = 1,
        displayName = "MTN",
        carrierName = "MTN Ghana",
        mccMnc = "620-01",
    )
    private val telecelSim = SimProfile(
        slotIndex = 1,
        subscriptionId = 2,
        displayName = "Telecel",
        carrierName = "Telecel GH",
        mccMnc = "620-02",
    )
    private val legacyVodafoneSim = SimProfile(
        slotIndex = 1,
        subscriptionId = 3,
        displayName = "SIM 2",
        carrierName = "Vodafone GH",
        mccMnc = null,
    )

    @Test
    fun emptySimListReturnsNull() {
        assertNull(SimRoutingPolicy.chooseBestSim(emptyList(), "620-02"))
    }

    @Test
    fun preferredSubIdOverridesMccMncMatch() {
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(mtnSim, telecelSim),
            targetMccMnc = "620-02",
            preferredSubId = mtnSim.subscriptionId,
        )
        assertEquals(mtnSim, chosen)
    }

    @Test
    fun stalePreferredSubIdFallsBackToMccMncMatch() {
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(mtnSim, telecelSim),
            targetMccMnc = "620-02",
            preferredSubId = 99,
        )
        assertEquals(telecelSim, chosen)
    }

    @Test
    fun matchesCarrierByMccMnc() {
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(mtnSim, telecelSim),
            targetMccMnc = "620-02",
        )
        assertEquals(telecelSim, chosen)
    }

    @Test
    fun matchesLegacyVodafoneKeywordForTelecelWhenMccMncMissing() {
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(mtnSim, legacyVodafoneSim),
            targetMccMnc = "620-02",
        )
        assertEquals(legacyVodafoneSim, chosen)
    }

    @Test
    fun matchesMtnByKeywordWhenMccMncMissing() {
        val mtnNoCode = mtnSim.copy(mccMnc = null)
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(telecelSim, mtnNoCode),
            targetMccMnc = "620-01",
        )
        assertEquals(mtnNoCode, chosen)
    }

    @Test
    fun unknownCarrierFallsBackToFirstActiveSim() {
        val chosen = SimRoutingPolicy.chooseBestSim(
            sims = listOf(mtnSim, telecelSim),
            targetMccMnc = "620-03",
        )
        assertEquals(mtnSim, chosen)
    }

    @Test
    fun detectsCarrierMismatchWithoutFalsePositives() {
        assertEquals(true, SimRoutingPolicy.isCarrierMismatch(telecelSim, "620-01"))
        assertEquals(true, SimRoutingPolicy.isCarrierMismatch(legacyVodafoneSim, "620-01"))
        assertEquals(false, SimRoutingPolicy.isCarrierMismatch(telecelSim, "620-02"))
        assertEquals(false, SimRoutingPolicy.isCarrierMismatch(telecelSim, "all"))
        assertEquals(false, SimRoutingPolicy.isCarrierMismatch(null, "620-01"))
        val unknownSim = SimProfile(0, 9, "SIM 1", "Carrier", null)
        assertEquals(false, SimRoutingPolicy.isCarrierMismatch(unknownSim, "620-01"))
        assertEquals("Telecel", SimRoutingPolicy.carrierNameFor(SimRoutingPolicy.detectKnownCarrier(legacyVodafoneSim)))
    }

    @Test
    fun hasMatchingSimChecksBeforeTapWithoutFalseLockouts() {
        // Telecel-only phone: MTN and AT blocked, Telecel and universal codes allowed
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(listOf(telecelSim), "620-02"))
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(listOf(telecelSim), "all"))
        assertEquals(false, SimRoutingPolicy.hasMatchingSim(listOf(telecelSim), "620-01"))
        assertEquals(false, SimRoutingPolicy.hasMatchingSim(listOf(telecelSim), "620-03"))

        // Dual-SIM MTN + Telecel: both allowed, AT blocked
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(listOf(mtnSim, telecelSim), "620-01"))
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(listOf(mtnSim, telecelSim), "620-02"))
        assertEquals(false, SimRoutingPolicy.hasMatchingSim(listOf(mtnSim, telecelSim), "620-03"))

        // Missing or unknown SIM metadata: never lock out valid users
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(emptyList(), "620-01"))
        val unknownSim = SimProfile(0, 9, "SIM 1", "Carrier", null)
        assertEquals(true, SimRoutingPolicy.hasMatchingSim(listOf(telecelSim, unknownSim), "620-01"))
    }

    @Test
    fun accessibleCarriersAndVisibilityFollowSingleAndDualSimAccessControl() {
        // Single SIM (Telecel): ONLY Telecel + universal flows visible
        assertEquals(setOf("620-02"), SimRoutingPolicy.accessibleCarriers(listOf(telecelSim)))
        assertEquals(true, SimRoutingPolicy.isFlowVisibleForSims(listOf(telecelSim), "620-02"))
        assertEquals(true, SimRoutingPolicy.isFlowVisibleForSims(listOf(telecelSim), "all"))
        assertEquals(false, SimRoutingPolicy.isFlowVisibleForSims(listOf(telecelSim), "620-01"))
        assertEquals(false, SimRoutingPolicy.isFlowVisibleForSims(listOf(telecelSim), "620-03"))

        // Dual SIM (MTN + Telecel): ONLY MTN + Telecel + universal flows visible
        assertEquals(setOf("620-01", "620-02"), SimRoutingPolicy.accessibleCarriers(listOf(mtnSim, telecelSim)))
        assertEquals(true, SimRoutingPolicy.isFlowVisibleForSims(listOf(mtnSim, telecelSim), "620-01"))
        assertEquals(true, SimRoutingPolicy.isFlowVisibleForSims(listOf(mtnSim, telecelSim), "620-02"))
        assertEquals(false, SimRoutingPolicy.isFlowVisibleForSims(listOf(mtnSim, telecelSim), "620-03"))

        // Two SIMs on the same carrier collapse cleanly to that single carrier
        val mtnSim2 = mtnSim.copy(slotIndex = 1, subscriptionId = 5)
        assertEquals(setOf("620-01"), SimRoutingPolicy.accessibleCarriers(listOf(mtnSim, mtnSim2)))

        // Unhyphenated MCC-MNC from TelephonyManager and "AT GH" word-boundary matching
        val unhyphenatedTelecel = SimProfile(0, 10, "Telecel", "Telecel", "62002")
        val atSim = SimProfile(1, 11, "AT GH", "AT", null)
        assertEquals(setOf("620-02", "620-03"), SimRoutingPolicy.accessibleCarriers(listOf(unhyphenatedTelecel, atSim)))
        assertEquals("620-02", SimRoutingPolicy.detectKnownCarrier(unhyphenatedTelecel))
        assertEquals("620-03", SimRoutingPolicy.detectKnownCarrier(atSim))
        assertNull(SimRoutingPolicy.detectKnownCarrier(SimProfile(0, 12, "SIM 1", "Satellite", null)))

        // Empty or unknown SIM list safely shows all networks
        assertNull(SimRoutingPolicy.accessibleCarriers(emptyList()))
        assertNull(SimRoutingPolicy.accessibleCarriers(listOf(SimProfile(0, 13, "SIM 1", "Carrier", null))))
    }
}
