package com.finnvek.knittools.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class PhotoCounterSnapshot(
    val rowNumber: Int,
    val historyId: Long,
)

data class ProjectPhotoCount(
    val projectId: Long,
    val count: Int,
)

@Dao
interface ProgressPhotoDao {
    @Query(
        "SELECT p.* FROM (SELECT DISTINCT projectId FROM progress_photos) projects " +
            "JOIN progress_photos p ON p.id = " +
            "(SELECT latest.id FROM progress_photos latest WHERE latest.projectId = projects.projectId " +
            "ORDER BY latest.createdAt DESC, latest.id DESC LIMIT 1)",
    )
    fun observeLatestPhotosPerProject(): Flow<List<ProgressPhotoEntity>>

    @Query("SELECT * FROM progress_photos WHERE projectId = :projectId ORDER BY createdAt DESC, id DESC")
    fun getPhotosForProject(projectId: Long): Flow<List<ProgressPhotoEntity>>

    @Query(
        "SELECT * FROM progress_photos WHERE projectId = :projectId " +
            "ORDER BY id DESC LIMIT :limit OFFSET :offset",
    )
    fun getLatestPhotos(
        projectId: Long,
        limit: Int = 5,
        offset: Int = 0,
    ): Flow<List<ProgressPhotoEntity>>

    @Query("SELECT COUNT(*) FROM progress_photos WHERE projectId = :projectId")
    fun getPhotoCount(projectId: Long): Flow<Int>

    @Query(
        "SELECT projectId, COUNT(*) AS count FROM progress_photos " +
            "WHERE projectId IN (:projectIds) GROUP BY projectId",
    )
    suspend fun getPhotoCountsByProjectIds(projectIds: List<Long>): List<ProjectPhotoCount>

    @Query("SELECT * FROM progress_photos ORDER BY createdAt DESC, id DESC")
    fun getAllPhotos(): Flow<List<ProgressPhotoEntity>>

    @Query("SELECT * FROM progress_photos")
    suspend fun getAllPhotosOnce(): List<ProgressPhotoEntity>

    @Query("SELECT COUNT(*) FROM progress_photos")
    fun getAllPhotoCount(): Flow<Int>

    @Query(
        "SELECT count AS rowNumber, " +
            "(SELECT COALESCE(MAX(id), 0) FROM counter_history WHERE projectId = :projectId) AS historyId " +
            "FROM counter_projects WHERE id = :projectId",
    )
    suspend fun photoCounterSnapshot(projectId: Long): PhotoCounterSnapshot

    @Insert
    suspend fun insert(photo: ProgressPhotoEntity): Long

    @Query("UPDATE progress_photos SET note = :note WHERE id = :id")
    suspend fun updateNote(
        id: Long,
        note: String?,
    )

    @Query("DELETE FROM progress_photos WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM progress_photos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM progress_photos WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<ProgressPhotoEntity>
}
