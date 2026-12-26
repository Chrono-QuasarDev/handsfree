package com.handsfree.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        HistoryEntity::class,
        SavedFlowEntity::class,
        FavoriteEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class HandsfreeDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun savedFlowDao(): SavedFlowDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        const val DB_NAME = "handsfree_encrypted.db"

        @Volatile
        private var instance: HandsfreeDatabase? = null

        fun getInstance(context: Context): HandsfreeDatabase =
            instance ?: synchronized(this) {
                instance ?: buildWithRecovery(context.applicationContext).also { instance = it }
            }

        private fun buildWithRecovery(context: Context): HandsfreeDatabase {
            System.loadLibrary("sqlcipher")
            val db = buildDatabase(context)
            return try {
                // Force open eagerly so corrupted DB/key errors trigger recovery immediately.
                db.openHelper.writableDatabase
                db
            } catch (_: Exception) {
                runCatching { db.close() }
                DatabaseKeyManager.resetKeyAndDatabase(context, DB_NAME)
                buildDatabase(context)
            }
        }

        private fun buildDatabase(context: Context): HandsfreeDatabase {
            val passphrase = DatabaseKeyManager.getOrCreatePassphrase(context)
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(context, HandsfreeDatabase::class.java, DB_NAME)
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
