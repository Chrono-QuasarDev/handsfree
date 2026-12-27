package com.handsfree.core.engine

import com.handsfree.core.model.Option
import com.handsfree.core.model.UssdScreen

sealed interface FsmResult {
    data class TapOption(val stateId: String, val label: String, val index: Int?) : FsmResult
    data class TypeText(val stateId: String, val value: String) : FsmResult
    data class StopForPin(val stateId: String, val message: String) : FsmResult
    data class Completed(
        val stateId: String,
        val rawMessage: String,
        val extracted: Map<String, String>,
    ) : FsmResult

    data class PausedForGuide(
        val stateId: String,
        val reason: String,
        val screenMessage: String,
    ) : FsmResult
}

/**
 * Directed finite-state machine executor for scalable multi-network USSD flows.
 * Uses normalized label synonyms (never brittle menu indices), validates runtime
 * variables before dialing/typing, enforces hard PIN handoff, bounds pagination hops,
 * and refuses automatic retries after a financial commit step.
 */
class FsmFlowEngine(
    private val flow: FsmFlow,
    private val variables: Map<String, String> = emptyMap(),
    private val clock: () -> Long = { 0L },
) {
    private val statesById = flow.states.associateBy { it.id }
    private val sessionStartMs = clock()
    private var lastActivityMs = sessionStartMs
    private var currentStateId = flow.startState
    private var hopsOnCurrentState = 0
    private var financialCommitted = false
    private val visitedCommitStates = mutableSetOf<String>()
    private var terminal: FsmResult? = null

    fun preflightErrors(): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        for ((name, spec) in flow.variables) {
            val raw = variables[name]
            if (raw.isNullOrBlank()) {
                if (spec.required) {
                    errors += ValidationError("variables.$name", "missing required variable '$name'")
                }
                continue
            }
            if (spec.min != null || spec.max != null) {
                val number = raw.toDoubleOrNull()
                if (number == null) {
                    errors += ValidationError("variables.$name", "'$name' must be numeric")
                } else {
                    if (spec.min != null && number < spec.min) {
                        errors += ValidationError("variables.$name", "'$name' must be >= ${spec.min}")
                    }
                    if (spec.max != null && number > spec.max) {
                        errors += ValidationError("variables.$name", "'$name' must be <= ${spec.max}")
                    }
                }
            }
            if (spec.pattern != null && !Regex(spec.pattern).matches(raw)) {
                errors += ValidationError("variables.$name", "'$name' does not match required format")
            }
        }
        return errors
    }

    fun onScreen(screen: UssdScreen): FsmResult {
        terminal?.let { return it }

        // Mandatory PIN handoff always wins over any state rule.
        if (isPinScreen(screen)) {
            return FsmResult.StopForPin(
                stateId = currentStateId,
                message = "Enter your PIN directly on the carrier prompt.",
            ).also { terminal = it }
        }

        val now = clock()
        if (now - sessionStartMs > flow.guards.globalTimeoutMs) {
            return pause("Global timeout exceeded", screen.messageText, latch = true)
        }
        if (now - lastActivityMs > flow.guards.stepTimeoutMs) {
            val reason = if (financialCommitted) {
                "Timed out after financial step — check SMS before retrying"
            } else {
                "Step timeout exceeded"
            }
            return pause(reason, screen.messageText, latch = true)
        }

        val state = statesById[currentStateId]
            ?: return pause("Missing state '$currentStateId'", screen.messageText, latch = true)

        if (state.action is FsmAction.StopForPin) {
            return FsmResult.StopForPin(
                stateId = state.id,
                message = state.action.message ?: "Enter your PIN directly on the carrier prompt.",
            ).also { terminal = it }
        }

        if (state.matchText.isNotEmpty() && !matchesAnyText(screen.messageText, state.matchText)) {
            return pause("Screen did not match expected state '${state.id}'", screen.messageText, latch = false)
        }

        return when (val action = state.action) {
            is FsmAction.SelectOption -> handleSelectOption(state, action, screen, now)
            is FsmAction.SendNextPage -> handleNextPage(state, action, screen, now)
            is FsmAction.InputVar -> handleInputVar(state, action, screen, now)
            is FsmAction.ParseResult -> handleParseResult(state, action, screen)
            is FsmAction.StopForPin -> error("handled above")
        }
    }

    private fun handleSelectOption(
        state: FsmState,
        action: FsmAction.SelectOption,
        screen: UssdScreen,
        now: Long,
    ): FsmResult {
        if (flow.guards.noRetryOnFinancialCommit && action.marksFinancialCommit && state.id in visitedCommitStates) {
            return pause("Refusing retry after financial step — check SMS", screen.messageText, latch = true)
        }

        val chosenVar = action.synonymVar?.let { variables[it]?.trim() }?.takeIf { it.isNotEmpty() }
        if (chosenVar != null && chosenVar.equals("manual", ignoreCase = true)) {
            return pause("Pick your bundle on the prompt below.", screen.messageText, latch = true)
        }
        val targetSynonyms = if (chosenVar != null) listOf(chosenVar) else action.synonyms

        val matched = matchBySynonyms(screen.options, targetSynonyms)
        if (matched != null) {
            if (action.marksFinancialCommit) {
                financialCommitted = true
                visitedCommitStates += state.id
            }
            currentStateId = action.nextState
            hopsOnCurrentState = 0
            lastActivityMs = now
            return FsmResult.TapOption(state.id, matched.label, matched.index)
        }

        if (hopsOnCurrentState < flow.guards.maxHops) {
            val pageOption = matchBySynonyms(screen.options, action.pageLabels)
            if (pageOption != null) {
                hopsOnCurrentState++
                lastActivityMs = now
                return FsmResult.TapOption(state.id, pageOption.label, pageOption.index)
            }
        }

        return pause(
            "Option not found for '${state.id}' (${targetSynonyms.joinToString("/")})",
            screen.messageText,
            latch = false,
        )
    }

    private fun handleNextPage(
        state: FsmState,
        action: FsmAction.SendNextPage,
        screen: UssdScreen,
        now: Long,
    ): FsmResult {
        if (hopsOnCurrentState >= flow.guards.maxHops) {
            return pause("Reached max pagination hops (${flow.guards.maxHops})", screen.messageText, latch = false)
        }
        val pageOption = matchBySynonyms(screen.options, action.labels)
            ?: return pause("Pagination option not found", screen.messageText, latch = false)
        hopsOnCurrentState++
        lastActivityMs = now
        if (action.nextState != null) {
            currentStateId = action.nextState
            hopsOnCurrentState = 0
        }
        return FsmResult.TapOption(state.id, pageOption.label, pageOption.index)
    }

    private fun handleInputVar(
        state: FsmState,
        action: FsmAction.InputVar,
        screen: UssdScreen,
        now: Long,
    ): FsmResult {
        if (flow.guards.noRetryOnFinancialCommit && action.marksFinancialCommit && state.id in visitedCommitStates) {
            return pause("Refusing retry after financial step — check SMS", screen.messageText, latch = true)
        }
        if (screen.inputField == null) {
            return pause("Expected input prompt for '${action.varName}'", screen.messageText, latch = false)
        }
        val value = variables[action.varName]?.trim()
        if (value.isNullOrEmpty()) {
            return pause("Missing variable '${action.varName}'", screen.messageText, latch = true)
        }
        if (action.marksFinancialCommit) {
            financialCommitted = true
            visitedCommitStates += state.id
        }
        currentStateId = action.nextState
        hopsOnCurrentState = 0
        lastActivityMs = now
        return FsmResult.TypeText(state.id, value)
    }

    private fun handleParseResult(
        state: FsmState,
        action: FsmAction.ParseResult,
        screen: UssdScreen,
    ): FsmResult {
        val extracted = buildMap {
            for ((key, pattern) in action.patterns) {
                val match = Regex(pattern, RegexOption.IGNORE_CASE).find(screen.messageText) ?: continue
                val value = if (match.groupValues.size > 1) match.groupValues[1] else match.value
                put(key, value.trim())
            }
        }
        return FsmResult.Completed(
            stateId = state.id,
            rawMessage = screen.messageText,
            extracted = extracted,
        ).also { terminal = it }
    }

    private fun pause(reason: String, screenMessage: String, latch: Boolean): FsmResult {
        val result = FsmResult.PausedForGuide(currentStateId, reason, screenMessage)
        if (latch) terminal = result
        return result
    }

    private fun matchesAnyText(messageText: String, patterns: List<String>): Boolean {
        val normalizedMessage = normalize(messageText)
        return patterns.any { pattern ->
            val trimmed = pattern.trim()
            if (trimmed.isEmpty()) false
            else normalizedMessage.contains(normalize(trimmed)) ||
                Regex(trimmed, RegexOption.IGNORE_CASE).containsMatchIn(messageText)
        }
    }

    private fun matchBySynonyms(options: List<Option>, synonyms: List<String>): Option? {
        for (synonym in synonyms) {
            val target = normalize(stripNumericPrefix(synonym))
            if (target.isEmpty()) continue
            val exact = options.filter { normalize(stripNumericPrefix(it.label)) == target }
            if (exact.size == 1) return exact[0]
            if (exact.size > 1) return null
        }
        for (synonym in synonyms) {
            val target = normalize(stripNumericPrefix(synonym))
            if (target.isEmpty()) continue
            val boundaryRegex = Regex("(?<![0-9a-zA-Z])${Regex.escape(target)}(?![0-9a-zA-Z])")
            val partial = options.filter { boundaryRegex.containsMatchIn(normalize(it.label)) }
            if (partial.size == 1) return partial[0]
            if (partial.size > 1) return null
        }
        return null
    }

    private fun isPinScreen(screen: UssdScreen): Boolean {
        val field = screen.inputField
        if (field != null) {
            if (field.isPassword) return true
            val hint = field.hint
            if (hint != null && (hint.contains("pin", ignoreCase = true) || hint.contains("password", ignoreCase = true))) {
                return true
            }
        }
        return PIN_PHRASE_REGEX.containsMatchIn(screen.messageText) ||
            screen.options.any { PIN_PHRASE_REGEX.containsMatchIn(it.label) }
    }

    companion object {
        private val LEADING_INDEX_REGEX = Regex("^\\s*(?:[#*]|\\d{1,3}[.):\\-])\\s+(?=\\D)")
        private val MULTI_SPACE_REGEX = Regex("\\s+")
        private val TRAILING_PUNCT_REGEX = Regex("[.,:;!?]+$")
        private val PIN_PHRASE_REGEX = Regex(
            "\\b(?:pin(?:\\s+code)?|mm\\s+pin|password|passcode|secret(?:\\s+code)?|enter\\s+mm)\\b",
            RegexOption.IGNORE_CASE,
        )

        internal fun stripNumericPrefix(label: String): String =
            label.replaceFirst(LEADING_INDEX_REGEX, "").trim()

        internal fun normalize(text: String): String =
            text.trim()
                .lowercase()
                .replace(MULTI_SPACE_REGEX, " ")
                .replace(TRAILING_PUNCT_REGEX, "")
                .trim()
    }
}
