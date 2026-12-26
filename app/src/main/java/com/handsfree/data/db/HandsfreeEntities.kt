package com.handsfree.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "history_entries",
    indices = [
        Index(value = ["timestampMs"]),
        Index(value = ["txId"], unique = true),
    ],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val flowId: String,
    val flowTitle: String,
    val mccMnc: String,
    val entryCode: String,
    val timestampMs: Long,
    val status: String,
    val summary: String,
    val receiptText: String? = null,
    val txId: String? = null,
    val amountGhs: Double? = null,
    val feeGhs: Double? = null,
    val simLabel: String? = null,
)

@Entity(
    tableName = "saved_flows",
    indices = [Index(value = ["networkMccMnc"])],
)
data class SavedFlowEntity(
    @PrimaryKey val id: String,
    val name: String,
    val networkMccMnc: String,
    val entryCode: String,
    val category: String,
    val rawJson: String,
    val source: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastUsedAtMs: Long? = null,
)

@Entity(
    tableName = "favorites",
    indices = [Index(value = ["phoneNumber"], unique = true)],
)
data class FavoriteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val phoneNumber: String,
    val mccMnc: String? = null,
    val lastUsedAtMs: Long,
    val useCount: Int = 0,
)
