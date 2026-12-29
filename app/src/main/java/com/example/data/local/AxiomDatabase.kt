package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [HistoryEntity::class, CustomUnitEntity::class, OfflineFxRateEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AxiomDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun customUnitDao(): CustomUnitDao
    abstract fun offlineFxRateDao(): OfflineFxRateDao

    companion object {
        @Volatile
        private var INSTANCE: AxiomDatabase? = null

        fun getInstance(context: Context): AxiomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AxiomDatabase::class.java,
                    "axiom_calc.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
