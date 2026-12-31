package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SettingsEntity::class,
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        RecurringEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DompetDatabase : RoomDatabase() {
    abstract fun dompetDao(): DompetDao

    companion object {
        private const val DB_NAME = "dompet_local.db"

        @Volatile
        private var instance: DompetDatabase? = null

        fun getInstance(context: Context): DompetDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DompetDatabase::class.java,
                    DB_NAME,
                ).build().also { instance = it }
            }
    }
}
