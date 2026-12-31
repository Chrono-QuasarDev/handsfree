package com.handsfree.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries ORDER BY timestampMs DESC, id DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history_entries WHERE txId = :txId LIMIT 1")
    suspend fun findByTxId(txId: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: HistoryEntity): Long

    @Query("DELETE FROM history_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history_entries")
    suspend fun clearAll()
}

@Dao
interface SavedFlowDao {
    @Query("SELECT * FROM saved_flows ORDER BY COALESCE(lastUsedAtMs, updatedAtMs) DESC")
    fun observeAll(): Flow<List<SavedFlowEntity>>

    @Query("SELECT * FROM saved_flows WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedFlowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedFlowEntity)

    @Query("UPDATE saved_flows SET lastUsedAtMs = :nowMs WHERE id = :id")
    suspend fun markUsed(id: String, nowMs: Long)

    @Query("DELETE FROM saved_flows WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM saved_flows WHERE source = :source")
    suspend fun deleteBySource(source: String)

    @Query("DELETE FROM saved_flows WHERE source = :source AND id NOT IN (:keepIds)")
    suspend fun deleteBySourceNotIn(source: String, keepIds: List<String>)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY useCount DESC, lastUsedAtMs DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE phoneNumber = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): FavoriteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteEntity)

    @Query("UPDATE favorites SET useCount = useCount + 1, lastUsedAtMs = :nowMs WHERE id = :id")
    suspend fun bumpUsage(id: Long, nowMs: Long)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: Long)
}
