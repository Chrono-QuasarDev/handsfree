package com.handsfree.core.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class FsmFlow(
    val id: String,
    val version: Int = 1,
    val networkMccMnc: String,
    val name: String,
    val entry: String,
    val category: String = "general",
    val verifiedAt: String? = null,
    val variables: Map<String, FlowVariable> = emptyMap(),
    val startState: String,
    val states: List<FsmState>,
    val guards: FsmGuards = FsmGuards(),
)

@Serializable
data class FlowVariable(
    val type: String,
    val label: String = "",
    val min: Double? = null,
    val max: Double? = null,
    val pattern: String? = null,
    val required: Boolean = true,
)

@Serializable
data class FsmGuards(
    val maxHops: Int = 3,
    val stepTimeoutMs: Long = 15_000L,
    val globalTimeoutMs: Long = 90_000L,
    val noRetryOnFinancialCommit: Boolean = true,
)

@Serializable
data class FsmState(
    val id: String,
    val matchText: List<String> = emptyList(),
    val action: FsmAction,
    val promptHint: String? = null,
)

@Serializable
sealed interface FsmAction {

    @Serializable
    @SerialName("selectOption")
    data class SelectOption(
        val synonyms: List<String>,
        val nextState: String,
        val marksFinancialCommit: Boolean = false,
        val pageLabels: List<String> = DEFAULT_PAGE_LABELS,
        val synonymVar: String? = null,
    ) : FsmAction

    @Serializable
    @SerialName("sendNextPage")
    data class SendNextPage(
        val labels: List<String> = DEFAULT_PAGE_LABELS,
        val nextState: String? = null,
    ) : FsmAction

    @Serializable
    @SerialName("inputVar")
    data class InputVar(
        val varName: String,
        val nextState: String,
        val marksFinancialCommit: Boolean = false,
    ) : FsmAction

    @Serializable
    @SerialName("stopForPin")
    data class StopForPin(
        val message: String? = null,
    ) : FsmAction

    @Serializable
    @SerialName("parseResult")
    data class ParseResult(
        val patterns: Map<String, String> = emptyMap(),
    ) : FsmAction

    companion object {
        val DEFAULT_PAGE_LABELS = listOf("More", "Next", "for next")
    }
}

sealed interface FsmParseResult {
    data class Success(val flow: FsmFlow) : FsmParseResult
    data class Failure(val errors: List<ValidationError>) : FsmParseResult
}

object FsmFlowJson {
    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        prettyPrint = true
    }

    private val DIAL_CODE_REGEX = Regex("^[*#][0-9*#]{1,23}#$")
    private val MCC_MNC_REGEX = Regex("^[0-9]{3}-[0-9]{2,3}$")

    fun encode(flow: FsmFlow): String = json.encodeToString(flow)

    fun parse(rawJson: String): FsmParseResult {
        val flow = try {
            json.decodeFromString<FsmFlow>(rawJson)
        } catch (e: SerializationException) {
            return FsmParseResult.Failure(
                listOf(ValidationError(path = "$", reason = e.message ?: "Malformed FSM JSON"))
            )
        } catch (e: IllegalArgumentException) {
            return FsmParseResult.Failure(
                listOf(ValidationError(path = "$", reason = e.message ?: "Invalid FSM JSON"))
            )
        }

        val errors = validate(flow)
        return if (errors.isEmpty()) FsmParseResult.Success(flow) else FsmParseResult.Failure(errors)
    }

    fun validate(flow: FsmFlow): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        if (flow.id.isBlank()) errors += ValidationError("id", "id must not be blank")
        if (flow.name.isBlank()) errors += ValidationError("name", "name must not be blank")
        if (flow.version < 1) errors += ValidationError("version", "version must be >= 1")
        if (!MCC_MNC_REGEX.matches(flow.networkMccMnc)) {
            errors += ValidationError("networkMccMnc", "networkMccMnc must match ^NNN-NN(N)?$")
        }
        if (!DIAL_CODE_REGEX.matches(flow.entry)) {
            errors += ValidationError("entry", "entry must match ^[*#][0-9*#]{1,23}#$")
        }
        if (flow.guards.maxHops !in 0..10) {
            errors += ValidationError("guards.maxHops", "maxHops must be between 0 and 10")
        }
        if (flow.guards.stepTimeoutMs !in 1_000L..60_000L) {
            errors += ValidationError("guards.stepTimeoutMs", "stepTimeoutMs must be between 1000 and 60000")
        }
        if (flow.guards.globalTimeoutMs !in flow.guards.stepTimeoutMs..300_000L) {
            errors += ValidationError("guards.globalTimeoutMs", "globalTimeoutMs must be >= stepTimeoutMs and <= 300000")
        }

        val stateIds = flow.states.map { it.id }
        val stateIdSet = stateIds.toSet()
        if (flow.states.isEmpty()) {
            errors += ValidationError("states", "states must not be empty")
        }
        if (stateIds.size != stateIdSet.size) {
            errors += ValidationError("states", "duplicate state ids found")
        }
        if (flow.startState !in stateIdSet) {
            errors += ValidationError("startState", "startState '${flow.startState}' does not exist")
        }

        flow.states.forEachIndexed { idx, state ->
            val prefix = "states[$idx]"
            if (state.id.isBlank()) errors += ValidationError("$prefix.id", "state id must not be blank")
            when (val action = state.action) {
                is FsmAction.SelectOption -> {
                    if (action.synonyms.isEmpty() || action.synonyms.all { it.isBlank() }) {
                        errors += ValidationError("$prefix.action.synonyms", "synonyms must not be empty")
                    }
                    if (action.synonymVar != null && action.synonymVar !in flow.variables) {
                        errors += ValidationError("$prefix.action.synonymVar", "undeclared variable '${action.synonymVar}'")
                    }
                    if (action.nextState !in stateIdSet) {
                        errors += ValidationError("$prefix.action.nextState", "unknown nextState '${action.nextState}'")
                    }
                }
                is FsmAction.SendNextPage -> {
                    if (action.labels.isEmpty() || action.labels.all { it.isBlank() }) {
                        errors += ValidationError("$prefix.action.labels", "labels must not be empty")
                    }
                    if (action.nextState != null && action.nextState !in stateIdSet) {
                        errors += ValidationError("$prefix.action.nextState", "unknown nextState '${action.nextState}'")
                    }
                }
                is FsmAction.InputVar -> {
                    if (action.varName !in flow.variables) {
                        errors += ValidationError("$prefix.action.varName", "undeclared variable '${action.varName}'")
                    }
                    if (action.nextState !in stateIdSet) {
                        errors += ValidationError("$prefix.action.nextState", "unknown nextState '${action.nextState}'")
                    }
                }
                is FsmAction.StopForPin -> Unit
                is FsmAction.ParseResult -> {
                    for ((key, regex) in action.patterns) {
                        try {
                            Regex(regex)
                        } catch (e: IllegalArgumentException) {
                            errors += ValidationError("$prefix.action.patterns.$key", "invalid regex: ${e.message}")
                        }
                    }
                }
            }
        }

        return errors
    }
}
