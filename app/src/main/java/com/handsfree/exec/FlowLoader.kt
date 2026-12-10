package com.handsfree.exec

import android.content.Context
import com.handsfree.core.engine.FlowEngine
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.FlowParser
import com.handsfree.core.engine.ParsedFlow

object FlowLoader {

    const val DATA_BALANCE_ASSET = "flows/mtn-gh-data-balance.json"

    fun parseJson(rawJson: String): FlowParseResult = FlowParser().parse(rawJson)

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

    fun createEngine(flow: ParsedFlow, clock: () -> Long = { 0L }): FlowEngine =
        FlowEngine(
            flow = flow.definition,
            clock = clock,
            timeoutMs = flow.timeoutMs,
            maxActions = flow.maxActions,
        )
}
