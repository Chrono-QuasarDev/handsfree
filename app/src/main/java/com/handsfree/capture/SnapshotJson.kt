package com.handsfree.capture

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SnapshotJson {

    const val MAX_BYTES = 256 * 1024

    private val prettyJson = Json { prettyPrint = true }
    private val compactJson = Json { prettyPrint = false }

    fun encode(dump: CaptureDump, maxBytes: Int = MAX_BYTES): String {
        val pretty = prettyJson.encodeToString(dump)
        if (pretty.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return pretty
        }
        val compact = compactJson.encodeToString(dump)
        if (compact.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return compact
        }
        val truncatedDump = dump.copy(
            nodeCount = 1,
            truncated = true,
            root = dump.root.copy(children = emptyList()),
        )
        return compactJson.encodeToString(truncatedDump)
    }
}
