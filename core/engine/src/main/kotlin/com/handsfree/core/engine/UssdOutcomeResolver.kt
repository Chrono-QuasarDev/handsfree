package com.handsfree.core.engine

enum class UssdOutcomeStatus {
    CONFIRMED,
    FAILED,
    PENDING,
    HALTED,
    STOPPED,
    UNKNOWN,
}

data class ResolvedUssdOutcome(
    val status: UssdOutcomeStatus,
    val txId: String? = null,
    val amountGhs: Double? = null,
    val feeGhs: Double? = null,
)

/**
 * Pure JVM receipt & outcome classifier for Ghana USSD dialogs (MTN, Telecel, AT).
 * Never assumes completion means success without positive evidence in the receipt text.
 */
object UssdOutcomeResolver {

    private val TX_ID_REGEXES = listOf(
        Regex("""(?:financial\s+transaction\s+id|transaction\s+id|trans(?:action)?\s*id|tx\s*id|txid|trx\s*id|reference|ref(?:\s*no\.?)?)[\s:#\-]*([A-Za-z0-9\-]{5,32})""", RegexOption.IGNORE_CASE),
    )

    private val FEE_REGEX = Regex(
        """(?:fee(?:\s+charged)?|charge|e-?levy)[\s:]*?(?:ghs|gh¢|ghc)?\s*(\d+(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    private val FAILURE_PATTERNS = listOf(
        "insufficient balance",
        "insufficient funds",
        "insufficient credit",
        "not enough credit",
        "not enough airtime",
        "not enough balance",
        "invalid pin",
        "wrong pin",
        "incorrect pin",
        "pin is blocked",
        "transaction failed",
        "purchase failed",
        "request failed",
        "declined",
        "unsuccessful",
        "could not be processed",
        "cannot be processed",
        "can't be processed",
        "unable to process",
        "unable to complete",
        "not eligible",
        "not supported",
        "invalid input",
        "invalid option",
        "connection problem",
        "mmi code",
        "service unavailable",
        "service not available",
        "system error",
        "try again later",
        "has been cancelled",
        "has been canceled",
    )

    private val SUCCESS_PATTERNS = listOf(
        "successful",
        "successfully",
        "completed",
        "confirmed",
        "bundle purchased",
        "you have purchased",
        "you have bought",
        "you have received",
        "you have sent",
        "payment of",
        "credited with",
        "data balance",
        "bundle balance",
        "airtime balance",
        "main balance",
        "account balance",
        "credit balance",
        "bonus balance",
        "current balance",
        "available balance",
        "your balance is",
        "your balance:",
        "balance is",
        "balance:",
        "bal:",
        "remaining balance",
        "your credit",
        "your number is",
        "your telecel number",
        "your vodafone number",
        "your mtn number",
        "your at number",
        "your msisdn",
        "mb left",
        "gb left",
        "data left",
        "valid till",
        "activated",
    )

    private val PENDING_PATTERNS = listOf(
        "being processed",
        "awaiting confirmation",
        "pending",
        "you will receive an sms",
        "shortly",
        "request received",
        "please wait",
    )

    fun resolve(statusText: String, receiptText: String?): ResolvedUssdOutcome {
        val text = receiptText?.trim().orEmpty()
        val txId = extractTxId(text)
        val feeGhs = extractFeeGhs(text)
        val amountGhs = extractAmountGhs(text)

        val status = when {
            statusText.contains("Stopped", ignoreCase = true) -> UssdOutcomeStatus.STOPPED
            statusText.startsWith("Halted", ignoreCase = true) ||
                statusText.startsWith("Failed", ignoreCase = true) -> {
                val receiptStatus = if (text.isNotEmpty()) classifyReceiptText(text) else UssdOutcomeStatus.UNKNOWN
                val isHardHalt = statusText.contains("PinGate", ignoreCase = true) ||
                    statusText.contains("Timeout", ignoreCase = true) ||
                    statusText.contains("DialRefused", ignoreCase = true)
                when {
                    receiptStatus == UssdOutcomeStatus.FAILED -> UssdOutcomeStatus.FAILED
                    !isHardHalt && receiptStatus == UssdOutcomeStatus.CONFIRMED -> UssdOutcomeStatus.CONFIRMED
                    else -> UssdOutcomeStatus.HALTED
                }
            }
            text.isNotEmpty() -> classifyReceiptText(text)
            statusText.startsWith("Done", ignoreCase = true) -> UssdOutcomeStatus.UNKNOWN
            else -> UssdOutcomeStatus.PENDING
        }

        return ResolvedUssdOutcome(
            status = status,
            txId = txId,
            amountGhs = amountGhs,
            feeGhs = feeGhs,
        )
    }

    internal fun classifyReceiptText(text: String): UssdOutcomeStatus {
        val normalized = text.lowercase()
        if (FAILURE_PATTERNS.any { normalized.contains(it) }) return UssdOutcomeStatus.FAILED
        if (PENDING_PATTERNS.any { normalized.contains(it) } &&
            SUCCESS_PATTERNS.none { normalized.contains(it) }
        ) {
            return UssdOutcomeStatus.PENDING
        }
        if (SUCCESS_PATTERNS.any { normalized.contains(it) }) return UssdOutcomeStatus.CONFIRMED
        if (PENDING_PATTERNS.any { normalized.contains(it) }) return UssdOutcomeStatus.PENDING
        return UssdOutcomeStatus.UNKNOWN
    }

    internal fun extractTxId(text: String): String? {
        if (text.isBlank()) return null
        for (regex in TX_ID_REGEXES) {
            val match = regex.find(text) ?: continue
            val candidate = match.groupValues.getOrNull(1)?.trim()
            if (!candidate.isNullOrBlank()) return candidate
        }
        return null
    }

    internal fun extractFeeGhs(text: String): Double? {
        if (text.isBlank()) return null
        val match = FEE_REGEX.find(text) ?: return null
        return match.groupValues.getOrNull(1)?.toDoubleOrNull()
    }

    private val COMBINED_AMOUNT_REGEX = Regex(
        """(?i)(?:(fee(?:\s+charged)?|charge|e-?levy)[\s:]*)?(?:(?:ghs|gh¢|ghc)\s*(\d+(?:\.\d{1,2})?)|(\d+(?:\.\d{1,2})?)\s*(?:ghs|gh¢|ghc)\b)""",
    )

    internal fun extractAmountGhs(text: String): Double? {
        if (text.isBlank()) return null
        for (match in COMBINED_AMOUNT_REGEX.findAll(text)) {
            if (match.groupValues[1].isNotBlank()) continue
            val raw = match.groupValues[2].ifBlank { match.groupValues[3] }
            val value = raw.toDoubleOrNull()
            if (value != null && value >= 0.0) return value
        }
        return null
    }
}
