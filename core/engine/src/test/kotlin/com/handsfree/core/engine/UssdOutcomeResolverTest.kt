package com.handsfree.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UssdOutcomeResolverTest {

    @Test
    fun confirmsSuccessfulTelecelReceiptWithTxIdAndAmount() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — telecel-gh-buy-flexi-data completed",
            receiptText = "You have purchased 56 MB - 1 day for GHS 1.00. Fee: GHS 0.00. Ref: TLC987654321",
        )
        assertEquals(UssdOutcomeStatus.CONFIRMED, result.status)
        assertEquals("TLC987654321", result.txId)
        assertEquals(1.00, result.amountGhs ?: -1.0, 0.001)
        assertEquals(0.00, result.feeGhs ?: -1.0, 0.001)
    }

    @Test
    fun confirmsMtnFinancialTransactionReceipt() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — completed",
            receiptText = "Payment of 15.50 GHS confirmed. Financial Transaction Id: 12345678901. E-Levy: GHS 0.00",
        )
        assertEquals(UssdOutcomeStatus.CONFIRMED, result.status)
        assertEquals("12345678901", result.txId)
        assertEquals(15.50, result.amountGhs ?: -1.0, 0.001)
        assertEquals(0.00, result.feeGhs ?: -1.0, 0.001)
    }

    @Test
    fun classifiesInsufficientBalanceAsFailedEvenWhenCoordinatorSaidDone() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — telecel-gh-buy-flexi-data completed",
            receiptText = "Sorry, insufficient balance to buy GHS 5.00 Flexi bundle.",
        )
        assertEquals(UssdOutcomeStatus.FAILED, result.status)
        assertEquals(5.00, result.amountGhs ?: -1.0, 0.001)
        assertNull(result.txId)
    }

    @Test
    fun classifiesPendingSmsConfirmationAsPending() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — completed",
            receiptText = "Your request is being processed. You will receive an SMS shortly.",
        )
        assertEquals(UssdOutcomeStatus.PENDING, result.status)
    }

    @Test
    fun classifiesDoneWithAmbiguousReceiptAsUnknown() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — completed",
            receiptText = "Thank you for using Telecel.",
        )
        assertEquals(UssdOutcomeStatus.UNKNOWN, result.status)
    }

    @Test
    fun classifiesDoneWithoutReceiptTextAsUnknown() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Done — completed",
            receiptText = null,
        )
        assertEquals(UssdOutcomeStatus.UNKNOWN, result.status)
    }

    @Test
    fun classifiesHaltedAndStoppedCorrectly() {
        assertEquals(
            UssdOutcomeStatus.HALTED,
            UssdOutcomeResolver.resolve("Halted: StepTimeout", null).status,
        )
        assertEquals(
            UssdOutcomeStatus.STOPPED,
            UssdOutcomeResolver.resolve("Stopped by user", null).status,
        )
        assertEquals(
            UssdOutcomeStatus.PENDING,
            UssdOutcomeResolver.resolve("Running *700#...", null).status,
        )
    }

    @Test
    fun classifiesHaltedWithCarrierErrorAsFailed() {
        val result = UssdOutcomeResolver.resolve(
            statusText = "Halted: NoRule",
            receiptText = "Dear Customer, you request cannot be processed, please try again later E100",
        )
        assertEquals(UssdOutcomeStatus.FAILED, result.status)

        val menuHalt = UssdOutcomeResolver.resolve(
            statusText = "Halted: Option not found for 'step_3' (1 day)",
            receiptText = "Select preferred bundle\n1. 39 GB - 30 days\n2. 33.43 GB - No expiry",
        )
        assertEquals(UssdOutcomeStatus.HALTED, menuHalt.status)
    }

    @Test
    fun confirmsTelecelBalanceAndNumberRepliesEvenAfterSensitiveKeywordHalt() {
        assertEquals(
            UssdOutcomeStatus.CONFIRMED,
            UssdOutcomeResolver.resolve(
                statusText = "Halted: Unrecognized screen — finish manually",
                receiptText = "Your credit balance is GHS 4.50. Valid till 2027-01-30.",
            ).status,
        )
        assertEquals(
            UssdOutcomeStatus.CONFIRMED,
            UssdOutcomeResolver.resolve(
                statusText = "Done — telecel-data-balance completed",
                receiptText = "Main Balance: GHS 12.00. Bonus: 250 MB left.",
            ).status,
        )
        assertEquals(
            UssdOutcomeStatus.CONFIRMED,
            UssdOutcomeResolver.resolve(
                statusText = "Done — telecel-my-number completed",
                receiptText = "Your Telecel number is 0501234567",
            ).status,
        )
        assertEquals(
            UssdOutcomeStatus.HALTED,
            UssdOutcomeResolver.resolve(
                statusText = "Halted: Timeout",
                receiptText = "Your credit balance is GHS 4.50.",
            ).status,
        )
    }
}
