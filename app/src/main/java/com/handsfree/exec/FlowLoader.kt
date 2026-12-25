package com.handsfree.exec

import android.content.Context
import com.handsfree.core.engine.FlowEngine
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.FlowParser
import com.handsfree.core.engine.FsmFlowJson
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.engine.ParsedFlow

object FlowLoader {

    const val DATA_BALANCE_ASSET = "flows/mtn-gh-data-balance.json"
    const val TELECEL_FLEXI_ASSET = "flows/telecel-gh-buy-flexi-data.fsm.json"

    fun parseJson(rawJson: String): FlowParseResult = FlowParser().parse(rawJson)

    fun parseFsmJson(rawJson: String): FsmParseResult = FsmFlowJson.parse(rawJson)

    fun loadFromAssets(context: Context, assetPath: String = DATA_BALANCE_ASSET): FlowParseResult {
        val rawJson = try {
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            return FlowParseResult.Failure(
                listOf(
                    com.handsfree.core.engine.ValidationError(
                        path = assetPath,
                        reason = "Failed to read flow asset: ${e.message ?: "unknown error"}",
                    )
                )
            )
        }
        return parseJson(rawJson)
    }

    fun loadFsmFromAssets(context: Context, assetPath: String = TELECEL_FLEXI_ASSET): FsmParseResult {
        val rawJson = try {
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            return FsmParseResult.Failure(
                listOf(
                    com.handsfree.core.engine.ValidationError(
                        path = assetPath,
                        reason = "Failed to read FSM flow asset: ${e.message ?: "unknown error"}",
                    )
                )
            )
        }
        return parseFsmJson(rawJson)
    }

    fun createEngine(flow: ParsedFlow, clock: () -> Long = { 0L }): FlowEngine =
        FlowEngine(
            flow = flow.definition,
            clock = clock,
            timeoutMs = flow.timeoutMs,
            maxActions = flow.maxActions,
        )
}
