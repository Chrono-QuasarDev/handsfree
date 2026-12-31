package com.handsfree.data

import com.handsfree.core.engine.FsmFlowJson
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.engine.UssdOutcomeStatus
import com.handsfree.data.db.FavoriteEntity
import com.handsfree.data.db.HandsfreeDatabase
import com.handsfree.data.db.HistoryEntity
import com.handsfree.data.db.SavedFlowEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed interface SaveFlowResult {
    data class Success(val flowId: String, val flowName: String, val stateCount: Int) : SaveFlowResult
    data class Error(val message: String) : SaveFlowResult
}

/**
 * Single offline repository wrapping the SQLCipher-encrypted Room database.
 */
class HandsfreeRepository(private val db: HandsfreeDatabase) {

    val history: Flow<List<HistoryEntry>> = db.historyDao().observeAll().map { rows ->
        rows.map { row ->
            HistoryEntry(
                id = row.id,
                flowId = row.flowId,
                flowTitle = row.flowTitle,
                mccMnc = row.mccMnc,
                entryCode = row.entryCode,
                timestampMs = row.timestampMs,
                status = runCatching { HistoryStatus.valueOf(row.status) }.getOrDefault(HistoryStatus.UNKNOWN),
                summary = row.summary,
                receiptText = row.receiptText,
                txId = row.txId,
                amountGhs = row.amountGhs,
                feeGhs = row.feeGhs,
                simLabel = row.simLabel,
            )
        }
    }

    val savedFlows: Flow<List<CatalogFlow>> = db.savedFlowDao().observeAll().map { rows ->
        rows.mapNotNull { row ->
            when (val parsed = FsmFlowJson.parse(row.rawJson)) {
                is FsmParseResult.Success -> FlowCatalog.fromSavedFsm(parsed.flow)
                is FsmParseResult.Failure -> null
            }
        }
    }

    val favorites: Flow<List<FavoriteRecipient>> = db.favoriteDao().observeAll().map { rows ->
        rows.map { row ->
            FavoriteRecipient(
                id = row.id,
                label = row.label,
                phoneNumber = row.phoneNumber,
                mccMnc = row.mccMnc,
                lastUsedAtMs = row.lastUsedAtMs,
                useCount = row.useCount,
            )
        }
    }

    suspend fun recordHistory(entry: HistoryEntry): Long {
        if (!entry.txId.isNullOrBlank()) {
            val existing = db.historyDao().findByTxId(entry.txId)
            if (existing != null) return existing.id
        }
        return db.historyDao().insert(
            HistoryEntity(
                flowId = entry.flowId,
                flowTitle = entry.flowTitle,
                mccMnc = entry.mccMnc,
                entryCode = entry.entryCode,
                timestampMs = entry.timestampMs,
                status = entry.status.name,
                summary = entry.summary,
                receiptText = entry.receiptText,
                txId = entry.txId?.takeIf { it.isNotBlank() },
                amountGhs = entry.amountGhs,
                feeGhs = entry.feeGhs,
                simLabel = entry.simLabel,
            )
        )
    }

    suspend fun deleteHistory(id: Long) {
        db.historyDao().deleteById(id)
    }

    suspend fun clearHistory() {
        db.historyDao().clearAll()
    }

    suspend fun saveFlowFromJson(
        rawJson: String,
        source: String,
        nowMs: Long = System.currentTimeMillis(),
    ): SaveFlowResult {
        val parsed = FsmFlowJson.parse(rawJson)
        return when (parsed) {
            is FsmParseResult.Failure -> {
                val reason = parsed.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                SaveFlowResult.Error("Invalid flow JSON: $reason")
            }
            is FsmParseResult.Success -> {
                val flow = parsed.flow
                val existing = db.savedFlowDao().getById(flow.id)
                db.savedFlowDao().upsert(
                    SavedFlowEntity(
                        id = flow.id,
                        name = flow.name,
                        networkMccMnc = flow.networkMccMnc,
                        entryCode = flow.entry,
                        category = flow.category,
                        rawJson = FsmFlowJson.encode(flow),
                        source = source,
                        createdAtMs = existing?.createdAtMs ?: nowMs,
                        updatedAtMs = nowMs,
                        lastUsedAtMs = existing?.lastUsedAtMs,
                    )
                )
                SaveFlowResult.Success(flow.id, flow.name, flow.states.size)
            }
        }
    }

    suspend fun getSavedFlowJson(id: String): String? = db.savedFlowDao().getById(id)?.rawJson

    suspend fun markSavedFlowUsed(id: String, nowMs: Long = System.currentTimeMillis()) {
        db.savedFlowDao().markUsed(id, nowMs)
    }

    suspend fun deleteSavedFlow(id: String) {
        db.savedFlowDao().deleteById(id)
    }

    suspend fun pruneAtlasFlows(mccMnc: String, keepIds: List<String>) {
        val source = "atlas:$mccMnc"
        if (keepIds.isEmpty()) {
            db.savedFlowDao().deleteBySource(source)
        } else {
            db.savedFlowDao().deleteBySourceNotIn(source, keepIds)
        }
    }

    suspend fun saveFavorite(
        label: String,
        phoneNumber: String,
        mccMnc: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val normalizedPhone = phoneNumber.replace(Regex("[\\s\\-()]"), "").trim()
        if (normalizedPhone.isBlank()) return
        val existing = db.favoriteDao().findByPhone(normalizedPhone)
        db.favoriteDao().upsert(
            FavoriteEntity(
                id = existing?.id ?: 0L,
                label = label.ifBlank { normalizedPhone },
                phoneNumber = normalizedPhone,
                mccMnc = mccMnc ?: existing?.mccMnc,
                lastUsedAtMs = nowMs,
                useCount = existing?.useCount ?: 0,
            )
        )
    }

    suspend fun bumpFavoriteUsage(id: Long, nowMs: Long = System.currentTimeMillis()) {
        db.favoriteDao().bumpUsage(id, nowMs)
    }

    suspend fun deleteFavorite(id: Long) {
        db.favoriteDao().deleteById(id)
    }
}

fun UssdOutcomeStatus.toHistoryStatus(): HistoryStatus = when (this) {
    UssdOutcomeStatus.CONFIRMED -> HistoryStatus.CONFIRMED
    UssdOutcomeStatus.FAILED -> HistoryStatus.FAILED
    UssdOutcomeStatus.PENDING -> HistoryStatus.PENDING
    UssdOutcomeStatus.HALTED -> HistoryStatus.HALTED
    UssdOutcomeStatus.STOPPED -> HistoryStatus.STOPPED
    UssdOutcomeStatus.UNKNOWN -> HistoryStatus.UNKNOWN
}
