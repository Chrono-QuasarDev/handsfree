package com.handsfree.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

const val DEFAULT_ATLAS_BASE_URL = "https://handfree-atlas.vercel.app"

data class AtlasFetchedBundle(
    val mccMnc: String,
    val notModified: Boolean,
    val etag: String?,
    val flowsJson: List<String>,
)

data class AtlasSyncResult(
    val syncedCount: Int,
    val skippedCount: Int,
    val unchangedCarriers: Int,
    val failedCarriers: Int,
    val errors: List<String>,
) {
    fun toSummaryMessage(): String = when {
        syncedCount > 0 && failedCarriers == 0 ->
            "Synced $syncedCount flow${if (syncedCount == 1) "" else "s"} from Atlas."
        syncedCount > 0 ->
            "Synced $syncedCount flow${if (syncedCount == 1) "" else "s"} ($failedCarriers carrier offline)."
        failedCarriers > 0 && unchangedCarriers == 0 ->
            "Atlas unavailable — using saved offline flows."
        unchangedCarriers > 0 ->
            "Flows are already up to date."
        else ->
            "No published flows found on Atlas yet."
    }
}

/**
 * Lightweight, zero-dependency HTTPS client that pulls read-only published FsmFlow bundles
 * from Handfree Atlas (`GET /api/v1/bundles/{mccMnc}/latest`) with ETag (`If-None-Match`) caching.
 */
class AtlasBundleClient(
    private val baseUrl: String = DEFAULT_ATLAS_BASE_URL,
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 12_000,
) {
    private val normalizedBase = baseUrl.trim().trimEnd('/')
    private val envelopeJson = Json { ignoreUnknownKeys = true }

    fun fetchLatestBundle(mccMnc: String, cachedEtag: String? = null): AtlasFetchedBundle {
        val url = URL("$normalizedBase/api/v1/bundles/$mccMnc/latest")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Accept", "application/json")
            if (!cachedEtag.isNullOrBlank()) {
                setRequestProperty("If-None-Match", cachedEtag)
            }
        }
        try {
            val code = conn.responseCode
            val etag = conn.getHeaderField("ETag")
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return AtlasFetchedBundle(
                    mccMnc = mccMnc,
                    notModified = true,
                    etag = etag ?: cachedEtag,
                    flowsJson = emptyList(),
                )
            }
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return AtlasFetchedBundle(
                    mccMnc = mccMnc,
                    notModified = false,
                    etag = null,
                    flowsJson = emptyList(),
                )
            }
            if (code !in 200..299) {
                throw IOException("Atlas returned HTTP $code for $mccMnc")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = envelopeJson.parseToJsonElement(body).jsonObject
            val flows = (root["flows"] as? JsonArray)
                ?.map { it.toString() }
                .orEmpty()
            val bundleHash = root["bundleHash"]?.jsonPrimitive?.content
            return AtlasFetchedBundle(
                mccMnc = mccMnc,
                notModified = false,
                etag = etag ?: bundleHash?.let { "\"$it\"" },
                flowsJson = flows,
            )
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Coordinates automatic ETag-cached bundle sync from Atlas into the encrypted Room [HandsfreeRepository].
 */
object AtlasBundleSync {
    private const val PREFS_NAME = "atlas_bundle_sync_prefs"
    private const val KEY_ETAG_PREFIX = "etag_"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

    suspend fun syncCarriers(
        context: Context,
        repository: HandsfreeRepository,
        mccMncList: List<String>,
        force: Boolean = false,
        client: AtlasBundleClient = AtlasBundleClient(),
    ): AtlasSyncResult {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val targets = mccMncList
            .map { it.trim() }
            .filter { Regex("^[0-9]{3}-[0-9]{2,3}$").matches(it) }
            .distinct()

        var synced = 0
        var skipped = 0
        var unchanged = 0
        var failed = 0
        val errors = mutableListOf<String>()

        for (mccMnc in targets) {
            val cachedEtag = if (force) null else prefs.getString("$KEY_ETAG_PREFIX$mccMnc", null)
            try {
                val fetched = client.fetchLatestBundle(mccMnc, cachedEtag)
                if (fetched.notModified) {
                    unchanged += 1
                    continue
                }
                val keepIds = mutableListOf<String>()
                var hadParseError = false
                for (rawFlow in fetched.flowsJson) {
                    when (val saved = repository.saveFlowFromJson(rawFlow, source = "atlas:$mccMnc")) {
                        is SaveFlowResult.Success -> {
                            synced += 1
                            keepIds += saved.flowId
                        }
                        is SaveFlowResult.Error -> {
                            skipped += 1
                            hadParseError = true
                            errors += "${mccMnc}: ${saved.message}"
                        }
                    }
                }
                if (!hadParseError) {
                    repository.pruneAtlasFlows(mccMnc, keepIds)
                }
                if (!fetched.etag.isNullOrBlank()) {
                    prefs.edit().putString("$KEY_ETAG_PREFIX$mccMnc", fetched.etag).apply()
                }
            } catch (err: Exception) {
                failed += 1
                errors += "$mccMnc: ${err.message ?: "sync failed"}"
            }
        }

        if (failed < targets.size) {
            prefs.edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply()
        }

        return AtlasSyncResult(
            syncedCount = synced,
            skippedCount = skipped,
            unchangedCarriers = unchanged,
            failedCarriers = failed,
            errors = errors,
        )
    }

    fun lastSyncMs(context: Context): Long =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SYNC_MS, 0L)
}
