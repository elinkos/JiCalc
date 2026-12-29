package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM calc_history ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: HistoryEntity)

    @Query("UPDATE calc_history SET isFavorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("DELETE FROM calc_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM calc_history WHERE isFavorite = 0")
    suspend fun clearNonFavorites()
}

@Dao
interface CustomUnitDao {
    @Query("SELECT * FROM custom_units ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CustomUnitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(unit: CustomUnitEntity)

    @Query("DELETE FROM custom_units WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OfflineFxRateDao {
    @Query("SELECT * FROM offline_fx_rates ORDER BY code ASC")
    fun observeAll(): Flow<List<OfflineFxRateEntity>>

    @Query("SELECT COUNT(*) FROM offline_fx_rates")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<OfflineFxRateEntity>)
}
