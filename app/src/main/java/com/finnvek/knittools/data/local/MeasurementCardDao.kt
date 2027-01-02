package com.finnvek.knittools.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "measurement_cards")
data class MeasurementCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardJson: String,
)

@Dao
interface MeasurementCardDao {
    @Query("SELECT * FROM measurement_cards ORDER BY id")
    fun observeAll(): Flow<List<MeasurementCardEntity>>

    @Query("SELECT COUNT(*) FROM measurement_cards")
    fun observeCount(): Flow<Int>

    @Query("SELECT EXISTS(SELECT 1 FROM measurement_cards)")
    suspend fun hasCards(): Boolean

    @Insert
    suspend fun insert(card: MeasurementCardEntity): Long

    @Query("UPDATE measurement_cards SET cardJson = :replacement WHERE id = :id AND cardJson = :original")
    suspend fun update(
        id: Long,
        original: String,
        replacement: String,
    ): Int

    @Query("DELETE FROM measurement_cards WHERE id = :id AND cardJson = :original")
    suspend fun delete(
        id: Long,
        original: String,
    ): Int
}
