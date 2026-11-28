package com.handsfree.core.engine

import com.handsfree.core.model.EngineResult
import com.handsfree.core.model.HaltReason
import com.handsfree.core.model.UssdScreen

class FlowEngine(
    private val flow: FlowDefinition,
    private val clock: () -> Long = { 0L },
    private val timeoutMs: Long = 8_000L,
    private val maxActions: Int = 12,
) {

    private var cursor: Int = 0
    private var terminal: EngineResult? = null
    private var lastActivityMs: Long = clock()
    private var actionCount: Int = 0

    fun onScreen(screen: UssdScreen): EngineResult {
        // Severity order: 1) terminal latch -> 2) PIN gate -> 3) timeout -> 4) action cap -> 5) step matching.
        terminal?.let { return it }

        // PIN gate MUST be evaluated before any flow rule so a password screen always halts and never taps.
        if (isPinGateTriggered(screen)) {
            return EngineResult.Halted(HaltReason.PinGate).also { terminal = it }
        }

        val now = clock()
        if (now - lastActivityMs > timeoutMs) {
            return EngineResult.Halted(HaltReason.Timeout).also { terminal = it }
        }

        if (actionCount >= maxActions) {
            return EngineResult.Halted(HaltReason.MaxSteps).also { terminal = it }
        }

        // P0-R4: reply field with no real options and truncated/paged text must halt, never type or page.
        if (isUnreadPrompt(screen)) {
            return EngineResult.Halted(HaltReason.NoRule).also { terminal = it }
        }

        if (cursor >= flow.steps.size) {
            return EngineResult.Done.also { terminal = it }
        }

        val step = flow.steps[cursor]
        val expectedOption = step.expectOption
        if (expectedOption != null) {
            val matched = matchOptionTiered(screen.options, expectedOption)
            return if (matched != null) {
                cursor++
                actionCount++
                lastActivityMs = now
                EngineResult.Action.TapOption(matched.label)
            } else {
                EngineResult.Halted(HaltReason.NoRule).also { terminal = it }
            }
        }

        val typeValue = step.typeValue
        if (typeValue != null) {
            val field = screen.inputField
            if (field == null || typeValue.isBlank()) {
                return EngineResult.Halted(HaltReason.NoRule).also { terminal = it }
            }
            // Belt-and-braces: typing path must also refuse password fields even if gate above were bypassed.
            if (isPinGateTriggered(screen)) {
                return EngineResult.Halted(HaltReason.PinGate).also { terminal = it }
            }
            cursor++
            actionCount++
            lastActivityMs = now
            return EngineResult.Action.TypeText(typeValue)
        }

        return if (step.expectText.isNotBlank() && screen.messageText.contains(step.expectText, ignoreCase = true)) {
            cursor++
            actionCount++
            lastActivityMs = now
            EngineResult.Action.TapOption(step.tapLabel)
        } else {
            EngineResult.Halted(HaltReason.NoRule).also { terminal = it }
        }
    }

    private fun matchOptionTiered(
        options: List<com.handsfree.core.model.Option>,
        rawExpectation: String,
    ): com.handsfree.core.model.Option? {
        val expected = rawExpectation.trim()
        if (expected.isEmpty()) return null

        val strippedExpected = stripNumericPrefix(expected)
        val predicates: List<(com.handsfree.core.model.Option) -> Boolean> = listOf(
            // Tier 0: raw equality (case-insensitive, trimmed)
            { it.label.trim().equals(expected, ignoreCase = true) },
            // Tier 1: prefix-adjusted equality
            { stripNumericPrefix(it.label).equals(strippedExpected, ignoreCase = true) },
            // Tier 2: substring match
            { it.label.contains(expected, ignoreCase = true) },
        )

        for (predicate in predicates) {
            val matches = options.filter(predicate)
            if (matches.isNotEmpty()) {
                return if (matches.size == 1) matches[0] else null
            }
        }
        return null
    }

    private fun stripNumericPrefix(text: String): String {
        val s = text.trim()
        var i = 0
        while (i < s.length && s[i].isDigit() && i < 3) {
            i++
        }
        if (i == 0 || (i < s.length && s[i].isDigit())) return s

        while (i < s.length && s[i].isWhitespace()) {
            i++
        }
        if (i >= s.length || (s[i] != '.' && s[i] != ')' && s[i] != ':' && s[i] != '-')) {
            return s
        }
        i++

        while (i < s.length && s[i].isWhitespace()) {
            i++
        }
        if (i >= s.length || s[i].isDigit()) {
            return s
        }
        return s.substring(i).trim()
    }

    private fun isPinGateTriggered(screen: UssdScreen): Boolean {
        // Biased toward over-detection: false positive costs 1s of friction; false negative types into a PIN field.
        val field = screen.inputField
        if (field != null) {
            if (field.isPassword) return true
            val hint = field.hint
            if (hint != null && (hint.contains("pin", ignoreCase = true) || hint.contains("password", ignoreCase = true))) {
                return true
            }
        }
        if (PIN_PHRASE_REGEX.containsMatchIn(screen.messageText)) return true
        return screen.options.any { PIN_PHRASE_REGEX.containsMatchIn(it.label) }
    }

    private fun isUnreadPrompt(screen: UssdScreen): Boolean {
        if (screen.inputField == null) return false
        val hasRealOptions = screen.options.any { !isPagingControlOption(it.label) }
        if (hasRealOptions) return false

        val trimmed = screen.messageText.trimEnd()
        if (PAGING_MARKER_REGEX.containsMatchIn(trimmed)) return true
        if (trimmed.contains('\u2026') || trimmed.contains("...")) return true
        if (DANGLING_LABEL_REGEX.containsMatchIn(trimmed)) return true
        return screen.options.isNotEmpty() && screen.options.all { isPagingControlOption(it.label) }
    }

    private fun isPagingControlOption(label: String): Boolean {
        val t = label.trim()
        return PAGING_CONTROL_OPTION_REGEX.matches(t)
    }

    private companion object {
        // Load-bearing on MTN Ghana's most common money flow: page 1 truncates at "Enter MM"
        // before page 2 ("PIN or 2 to cancel."), so \benter\s+mm\b is the primary PIN signal on page 1.
        val PIN_PHRASE_REGEX = Regex(
            "\\b(?:pin(?:\\s+code)?|mm\\s+pin|password|passcode|secret(?:\\s+code)?|enter\\s+mm)\\b",
            RegexOption.IGNORE_CASE,
        )
        val PAGING_MARKER_REGEX = Regex(
            "(?:#\\s*for\\s+next|#\\.?\\s*more\\b)",
            RegexOption.IGNORE_CASE,
        )
        val PAGING_CONTROL_OPTION_REGEX = Regex(
            "^(?:#\\s*for\\s+next|#\\.?\\s*more|more|next)$",
            RegexOption.IGNORE_CASE,
        )
        val DANGLING_LABEL_REGEX = Regex(
            "(?:\\btransaction\\s+id|\\breference\\s+id|\\bref)\\s*$",
            RegexOption.IGNORE_CASE,
        )
    }
}
