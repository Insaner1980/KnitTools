package com.finnvek.knittools.data.local

import androidx.room.*

internal data class ChartSummary(
    val id: Long, val name: String, val revision: Long, val created: Long, val updated: Long,
    val projectId: Long? = null,
)

@Entity(tableName = "charts")
internal data class StoredChart(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val revision: Long,
    val created: Long,
    val updated: Long,
    val payload: ByteArray,
) {
    val summary get() = ChartSummary(id, name, revision, created, updated)
}

@Dao
internal interface LabChartDao {
    @Query("SELECT id, name, revision, created, updated, NULL AS projectId FROM charts ORDER BY updated DESC, id DESC")
    suspend fun list(): List<ChartSummary>

    @Query("SELECT * FROM charts WHERE id = :id")
    suspend fun get(id: Long): StoredChart?

    @Insert
    suspend fun create(chart: StoredChart): Long

    @Query("UPDATE charts SET payload = :payload, updated = :time, revision = revision + 1 WHERE id = :id AND revision = :revision")
    suspend fun save(id: Long, revision: Long, payload: ByteArray, time: Long): Int

    @Query("UPDATE charts SET name = :name, updated = :time, revision = revision + 1 WHERE id = :id AND revision = :revision")
    suspend fun rename(id: Long, revision: Long, name: String, time: Long): Int

    @Query("DELETE FROM charts WHERE id = :id AND revision = :revision")
    suspend fun delete(id: Long, revision: Long): Int
}

// First standalone Lab schema. No production tables or destructive fallback.
@Database(entities = [StoredChart::class], version = 1, exportSchema = false)
internal abstract class LabChartDatabase : RoomDatabase() {
    abstract fun charts(): LabChartDao
}
