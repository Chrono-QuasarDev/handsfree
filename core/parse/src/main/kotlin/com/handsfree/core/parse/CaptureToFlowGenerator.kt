package com.handsfree.core.parse

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class CaptureFlowOptions(
    val id: String? = null,
    val name: String? = null,
    val entry: String? = null,
    val networkMccMnc: String? = null,
    val category: String = "data",
    /**
     * Optional override mapping non-transient state index (0-based) -> option key (e.g. "1")
     * for older captures that did not record `selectedOptionKey` during capture.
     */
    val selectedKeysByStep: Map<Int, String> = emptyMap(),
)

data class GeneratedFlowDraft(
    val json: String,
    val networkMccMnc: String,
    val stateCount: Int,
    val variableNames: List<String>,
    val unresolvedMenuStates: List<String>,
)

/**
 * Converts a recorded [ParsedCaptureDump] directly into a validated FSM flow JSON graph
 * matching `:core:engine`'s `FsmFlowJson` schema — eliminating hand-typed USSD JSON flows.
 */
object CaptureToFlowGenerator {

    private val prettyJson = Json { prettyPrint = true }

    private val AMOUNT_RANGE_REGEX = Regex(
        "\\(\\s*([0-9]+(?:\\.[0-9]+)?)\\s*-\\s*([0-9]+(?:\\.[0-9]+)?)\\s*\\)",
    )
    private val PURCHASE_RESULT_REGEX = Regex(
        "purchased\\s+[0-9.]+\\s*[KMGT]?B",
        RegexOption.IGNORE_CASE,
    )
    private val PAYMENT_OPTION_REGEX = Regex(
        "\\b(?:pay\\s+with|confirm|airtime|telecel\\s+cash|momo\\s+pay|approve)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val PIN_PHRASE_REGEX = Regex(
        "\\b(?:pin(?:\\s+code)?|mm\\s+pin|password|passcode|secret(?:\\s+code)?|enter\\s+mm)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val DYNAMIC_AMOUNT_TITLE_REGEX = Regex(
        "\\bGHs?\\s*[0-9]+(?:\\.[0-9]+)?",
        RegexOption.IGNORE_CASE,
    )

    fun generate(
        dump: ParsedCaptureDump,
        options: CaptureFlowOptions = CaptureFlowOptions(),
    ): GeneratedFlowDraft {
        val frames = dump.effectiveFrames()
            .map { frame -> frame to ScreenParser.parse(frame.root, dump.sourcePackage) }
            .filter { (_, screen) -> screen.screenClass != ScreenClass.Transient }

        val deduped = mutableListOf<Pair<ParsedCaptureFrame, ClassifiedScreen>>()
        var lastHash: String? = null
        for (pair in frames) {
            val hash = StabilityTracker.structureHash(pair.second)
            if (hash != lastHash) {
                deduped += pair
                lastHash = hash
            }
        }

        val allText = deduped.joinToString("\n") { it.second.rawText }
        val networkMccMnc = options.networkMccMnc ?: detectMccMnc(allText)
        val entry = options.entry ?: dump.entryCode ?: defaultEntryFor(networkMccMnc)
        val datePrefix = dump.capturedAt.take(10).ifBlank { "unverified" }
        val id = options.id ?: "${networkSlug(networkMccMnc)}-captured-$datePrefix"
        val name = options.name ?: inferFlowName(deduped.map { it.second }, networkMccMnc)

        val variables = linkedMapOf<String, JsonObject>()
        val variableNames = mutableListOf<String>()
        val unresolvedMenuStates = mutableListOf<String>()
        val statesJson = mutableListOf<JsonObject>()

        val stateIds = deduped.indices.map { idx ->
            val screen = deduped[idx].second
            when {
                idx == 0 -> "root"
                screen.screenClass == ScreenClass.Result -> "result"
                isPinLike(screen) -> "pin_handoff"
                else -> "step_$idx"
            }
        }.let { raw ->
            val seen = mutableMapOf<String, Int>()
            raw.map { base ->
                val count = seen.getOrDefault(base, 0)
                seen[base] = count + 1
                if (count == 0) base else "${base}_$count"
            }
        }

        for (idx in deduped.indices) {
            val (frame, screen) = deduped[idx]
            val stateId = stateIds[idx]
            val nextStateId = stateIds.getOrNull(idx + 1)
            val matchText = if (
                screen.title.isNotBlank() &&
                screen.screenClass != ScreenClass.Result &&
                !DYNAMIC_AMOUNT_TITLE_REGEX.containsMatchIn(screen.title)
            ) {
                listOf(shortMatchSnippet(screen.title))
            } else {
                emptyList()
            }

            if (isPinLike(screen)) {
                statesJson += buildState(
                    id = stateId,
                    matchText = matchText,
                    promptHint = "Manual PIN entry required",
                    action = buildJsonObject {
                        put("type", "stopForPin")
                        put("message", "Enter your PIN directly on the carrier prompt.")
                    },
                )
                break
            }

            when (screen.screenClass) {
                ScreenClass.Menu -> {
                    if (nextStateId == null) {
                        statesJson += buildState(
                            id = stateId,
                            matchText = matchText,
                            action = buildJsonObject { put("type", "parseResult") },
                        )
                    } else {
                        val realOptions = screen.options.filterNot { it.key == "0" || it.label.equals("Back", true) }
                        val recordedKey = options.selectedKeysByStep[idx] ?: frame.selectedOptionKey
                        val chosenOption = recordedKey?.let { key ->
                            realOptions.firstOrNull { it.key == key }
                        }
                        if (chosenOption == null) {
                            unresolvedMenuStates += stateId
                        }
                        val synonym = chosenOption?.label
                            ?: realOptions.firstOrNull()?.label
                            ?: screen.options.firstOrNull()?.label
                            ?: "Continue"
                        val marksCommit = PAYMENT_OPTION_REGEX.containsMatchIn(synonym)
                        val hint = if (chosenOption == null) {
                            "Review choice (capture did not record selected key): " +
                                realOptions.joinToString(", ") { "${it.key}=${it.label}" }
                        } else {
                            null
                        }
                        statesJson += buildState(
                            id = stateId,
                            matchText = matchText,
                            promptHint = hint,
                            action = buildJsonObject {
                                put("type", "selectOption")
                                putJsonArray("synonyms") { add(synonym) }
                                put("nextState", nextStateId)
                                if (marksCommit) put("marksFinancialCommit", true)
                            },
                        )
                    }
                }
                is ScreenClass.Input -> {
                    if (nextStateId == null) {
                        statesJson += buildState(
                            id = stateId,
                            matchText = matchText,
                            action = buildJsonObject {
                                put("type", "stopForPin")
                                put("message", "Complete this input directly on the carrier prompt.")
                            },
                        )
                    } else {
                        val spec = inferVariable(screen.title, variableNames.size)
                        var varName = spec.name
                        if (varName in variables) {
                            varName = "${spec.name}_${variableNames.size + 1}"
                        }
                        variables[varName] = spec.toJson()
                        variableNames += varName
                        statesJson += buildState(
                            id = stateId,
                            matchText = matchText,
                            promptHint = screen.title.ifBlank { null },
                            action = buildJsonObject {
                                put("type", "inputVar")
                                put("varName", varName)
                                put("nextState", nextStateId)
                                put("marksFinancialCommit", spec.marksFinancialCommit)
                            },
                        )
                    }
                }
                ScreenClass.Result -> {
                    statesJson += buildState(
                        id = stateId,
                        matchText = emptyList(),
                        action = buildJsonObject {
                            put("type", "parseResult")
                            val patterns = inferResultPatterns(screen.title)
                            if (patterns.isNotEmpty()) {
                                putJsonObject("patterns") {
                                    for ((k, v) in patterns) put(k, v)
                                }
                            }
                        },
                    )
                }
                ScreenClass.Error,
                ScreenClass.Unknown,
                ScreenClass.Transient,
                -> {
                    statesJson += buildState(
                        id = stateId,
                        matchText = matchText,
                        promptHint = "Unclassified screen during capture — review before enabling",
                        action = buildJsonObject { put("type", "parseResult") },
                    )
                }
            }
        }

        if (statesJson.isEmpty()) {
            statesJson += buildState(
                id = "root",
                matchText = emptyList(),
                action = buildJsonObject { put("type", "parseResult") },
            )
        }

        val rootObject = buildJsonObject {
            put("id", id)
            put("version", 1)
            put("networkMccMnc", networkMccMnc)
            put("name", name)
            put("entry", entry)
            put("category", options.category)
            if (dump.capturedAt.isNotBlank()) put("verifiedAt", dump.capturedAt.take(10))
            putJsonObject("variables") {
                for ((k, v) in variables) put(k, v)
            }
            put("startState", stateIds.firstOrNull() ?: "root")
            putJsonArray("states") {
                statesJson.forEach { add(it) }
            }
            putJsonObject("guards") {
                put("maxHops", 3)
                put("stepTimeoutMs", 15_000L)
                put("globalTimeoutMs", 90_000L)
                put("noRetryOnFinancialCommit", true)
            }
        }

        return GeneratedFlowDraft(
            json = prettyJson.encodeToString(rootObject),
            networkMccMnc = networkMccMnc,
            stateCount = statesJson.size,
            variableNames = variableNames,
            unresolvedMenuStates = unresolvedMenuStates,
        )
    }

    private fun buildState(
        id: String,
        matchText: List<String>,
        action: JsonObject,
        promptHint: String? = null,
    ): JsonObject = buildJsonObject {
        put("id", id)
        if (matchText.isNotEmpty()) {
            put("matchText", buildJsonArray { matchText.forEach { add(it) } })
        }
        put("action", action)
        if (!promptHint.isNullOrBlank()) {
            put("promptHint", promptHint)
        }
    }

    private fun isPinLike(screen: ClassifiedScreen): Boolean =
        screen.screenClass == ScreenClass.Input(isPassword = true) ||
            screen.inputField?.isPassword == true ||
            PIN_PHRASE_REGEX.containsMatchIn(screen.title)

    private fun shortMatchSnippet(title: String): String {
        val firstLine = title.lineSequence().firstOrNull()?.trim().orEmpty()
        return firstLine.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
    }

    private fun detectMccMnc(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("telecel") -> "620-02"
            lower.contains("airteltigo") || lower.contains("at money") || lower.contains("big time") -> "620-03"
            else -> "620-01"
        }
    }

    private fun networkSlug(mccMnc: String): String = when (mccMnc) {
        "620-02" -> "telecel-gh"
        "620-03" -> "at-gh"
        else -> "mtn-gh"
    }

    private fun defaultEntryFor(mccMnc: String): String = when (mccMnc) {
        "620-02" -> "*700#"
        "620-03" -> "*111#"
        else -> "*138#"
    }

    private fun inferFlowName(screens: List<ClassifiedScreen>, mccMnc: String): String {
        val networkName = when (mccMnc) {
            "620-02" -> "Telecel Ghana"
            "620-03" -> "AT Ghana"
            else -> "MTN Ghana"
        }
        val firstTitle = screens.firstOrNull { it.title.isNotBlank() }?.title
        return if (firstTitle != null) firstTitle.lineSequence().first().trim() else "$networkName USSD Flow"
    }

    private data class VariableSpec(
        val name: String,
        val type: String,
        val label: String,
        val min: Double? = null,
        val max: Double? = null,
        val marksFinancialCommit: Boolean = false,
    ) {
        fun toJson(): JsonObject = buildJsonObject {
            put("type", type)
            put("label", label)
            if (min != null) put("min", min)
            if (max != null) put("max", max)
            put("required", true)
        }
    }

    private fun inferVariable(prompt: String, existingCount: Int): VariableSpec {
        val lower = prompt.lowercase()
        val range = AMOUNT_RANGE_REGEX.find(prompt)
        val min = range?.groupValues?.get(1)?.toDoubleOrNull()
        val max = range?.groupValues?.get(2)?.toDoubleOrNull()
        return when {
            lower.contains("amount") || lower.contains("ghs") -> VariableSpec(
                name = "amount_ghs",
                type = "amount_ghs",
                label = "Amount (GHS)",
                min = min,
                max = max,
                marksFinancialCommit = true,
            )
            lower.contains("phone") || lower.contains("recipient") || lower.contains("number") -> VariableSpec(
                name = "gh_phone",
                type = "gh_phone",
                label = "Phone Number",
            )
            lower.contains("merchant") -> VariableSpec(
                name = "merchant_id",
                type = "merchant_id",
                label = "Merchant ID",
            )
            lower.contains("ref") -> VariableSpec(
                name = "reference",
                type = "reference",
                label = "Reference",
            )
            else -> VariableSpec(
                name = "input_${existingCount + 1}",
                type = "text",
                label = prompt.ifBlank { "Value" },
            )
        }
    }

    private fun inferResultPatterns(text: String): Map<String, String> {
        val patterns = linkedMapOf<String, String>()
        if (PURCHASE_RESULT_REGEX.containsMatchIn(text)) {
            patterns["bundle"] = "purchased\\s+([0-9.]+\\s*[KMGT]?B)"
        }
        if (text.contains("GHs", ignoreCase = true) || text.contains("GHS", ignoreCase = true)) {
            patterns["amount"] = "@?\\s*GHs?\\s*([0-9.]+)"
        }
        if (text.contains("valid for", ignoreCase = true)) {
            patterns["validity"] = "valid\\s+for\\s+([^.]+)"
        }
        if (text.contains("transaction id", ignoreCase = true) || text.contains("txid", ignoreCase = true)) {
            patterns["txId"] = "(?:transaction\\s+id|txid)[:\\s]+([A-Za-z0-9-]+)"
        }
        return patterns
    }
}
