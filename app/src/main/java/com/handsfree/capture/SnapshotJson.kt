package com.handsfree.capture

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SnapshotJson {

    const val MAX_BYTES = 256 * 1024

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }
    private val compactJson = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    }

    fun encode(dump: CaptureDump, maxBytes: Int = MAX_BYTES): String {
        encodeIfFits(dump, maxBytes)?.let { return it }
        val truncatedDump = dump.copy(
            nodeCount = 1,
            truncated = true,
            root = dump.root.copy(children = emptyList()),
            frames = dump.frames?.take(1)?.map {
                it.copy(nodeCount = 1, root = it.root.copy(children = emptyList()))
            },
        )
        return compactJson.encodeToString(truncatedDump)
    }

    fun encodeIfFits(dump: CaptureDump, maxBytes: Int = MAX_BYTES): String? {
        val pretty = prettyJson.encodeToString(dump)
        if (pretty.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return pretty
        }
        val compact = compactJson.encodeToString(dump)
        if (compact.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return compact
        }
        return null
    }

    fun decode(raw: String): CaptureDump = compactJson.decodeFromString(raw)
}
