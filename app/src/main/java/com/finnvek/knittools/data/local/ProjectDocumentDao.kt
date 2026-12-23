package com.finnvek.knittools.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ProjectDocumentProgress(
    val documentId: Long,
    val rowCount: Int,
    val page: Int,
    val followsCurrentRow: Boolean,
)

@Dao
interface ProjectDocumentDao :
    ProjectDocumentObservations,
    ProjectDocumentQueries,
    ProjectDocumentMutations

interface ProjectDocumentObservations {
    @Query("SELECT * FROM project_documents WHERE projectId = :projectId ORDER BY sortOrder, id")
    fun observeForProject(projectId: Long): Flow<List<ProjectDocumentEntity>>

    @Query("SELECT * FROM project_documents WHERE projectId IN (:projectIds) ORDER BY projectId, sortOrder, id")
    fun observeForProjects(projectIds: List<Long>): Flow<List<ProjectDocumentEntity>>

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId AND isPrimary = 1 LIMIT 1")
    fun observePrimary(projectId: Long): Flow<ProjectDocumentEntity?>

    @Query(
        """
        SELECT document.* FROM project_documents AS document
        LEFT JOIN pattern_annotation_layers AS layer ON layer.projectId = document.projectId
            AND layer.documentKey = document.documentKey AND layer.isActive = 1
        WHERE document.projectId = :projectId AND (layer.id IS NOT NULL OR document.isPrimary = 1)
        ORDER BY layer.id IS NULL, document.sortOrder, document.id
        LIMIT 1
        """,
    )
    fun observeActiveDocument(projectId: Long): Flow<ProjectDocumentEntity?>

    @Query(
        """
        SELECT document.id AS documentId, MAX(project.count, 0) AS rowCount,
            MAX(document.currentPage, 0) AS page, document.readingLineFollowCurrentRow AS followsCurrentRow
        FROM counter_projects AS project
        JOIN project_documents AS document ON document.projectId = project.id
        LEFT JOIN pattern_annotation_layers AS layer ON layer.projectId = project.id
            AND layer.documentKey = document.documentKey AND layer.isActive = 1
        WHERE project.id = :projectId AND (layer.id IS NOT NULL OR document.isPrimary = 1)
        ORDER BY layer.id IS NULL, document.id
        LIMIT 1
        """,
    )
    fun observeActiveDocumentProgress(projectId: Long): Flow<ProjectDocumentProgress?>
}

interface ProjectDocumentQueries {
    @Query(
        """
        SELECT documentKey FROM (
            SELECT documentKey, 0 AS priority FROM project_documents WHERE projectId = :projectId
            UNION ALL
            SELECT documentKey, 1 FROM pattern_bookmarks WHERE projectId = :projectId
            UNION ALL
            SELECT documentKey, CASE WHEN EXISTS (
                SELECT 1 FROM pattern_annotations WHERE layerId = layer.id
            ) THEN 1 ELSE 2 END FROM pattern_annotation_layers AS layer WHERE projectId = :projectId
        ) GROUP BY documentKey ORDER BY MIN(priority), documentKey
        """,
    )
    suspend fun preferredImportKeys(projectId: Long): List<String>

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId ORDER BY sortOrder, id")
    suspend fun getForProject(projectId: Long): List<ProjectDocumentEntity>

    @Query("SELECT * FROM project_documents WHERE projectId IN (:projectIds) ORDER BY projectId, sortOrder, id")
    suspend fun getForProjects(projectIds: List<Long>): List<ProjectDocumentEntity>

    @Query("SELECT * FROM project_documents WHERE id = :documentId")
    suspend fun getById(documentId: Long): ProjectDocumentEntity?

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId AND isPrimary = 1 LIMIT 1")
    suspend fun getPrimary(projectId: Long): ProjectDocumentEntity?

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId AND documentKey = :documentKey")
    suspend fun getByDocumentKey(
        projectId: Long,
        documentKey: String,
    ): ProjectDocumentEntity?

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId AND localPdfUri = :localPdfUri")
    suspend fun getByUri(
        projectId: Long,
        localPdfUri: String,
    ): ProjectDocumentEntity?

    @Query("SELECT projectId FROM project_documents WHERE localPdfUri = :localPdfUri ORDER BY id LIMIT 1")
    suspend fun getFirstProjectIdByUri(localPdfUri: String): Long?

    @Query("SELECT * FROM project_documents WHERE projectId = :projectId AND savedPatternId = :savedPatternId")
    suspend fun getBySavedPatternId(
        projectId: Long,
        savedPatternId: Long,
    ): ProjectDocumentEntity?

    @Query("SELECT COUNT(*) FROM project_documents WHERE projectId = :projectId")
    suspend fun countForProject(projectId: Long): Int

    @Query("SELECT MAX(sortOrder) FROM project_documents WHERE projectId = :projectId")
    suspend fun getHighestSortOrder(projectId: Long): Int?

    @Query("SELECT DISTINCT localPdfUri FROM project_documents WHERE projectId = :projectId")
    suspend fun getDistinctUris(projectId: Long): List<String>

    @Query("SELECT DISTINCT localPdfUri FROM project_documents WHERE projectId IN (:projectIds)")
    suspend fun getDistinctUris(projectIds: List<Long>): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM project_documents WHERE localPdfUri = :localPdfUri)")
    suspend fun isUriReferenced(localPdfUri: String): Boolean
}

interface ProjectDocumentMutations {
    @Insert
    suspend fun insert(document: ProjectDocumentEntity): Long

    @Query(
        "UPDATE project_documents SET label = :label, updatedAt = :updatedAt WHERE id = :documentId AND projectId = :projectId",
    )
    suspend fun updateLabel(
        documentId: Long,
        projectId: Long,
        label: String,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE project_documents SET sortOrder = :sortOrder, updatedAt = :updatedAt WHERE id = :documentId AND projectId = :projectId",
    )
    suspend fun updateSortOrder(
        documentId: Long,
        projectId: Long,
        sortOrder: Int,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE project_documents SET isPrimary = 0, updatedAt = :updatedAt WHERE projectId = :projectId AND isPrimary = 1",
    )
    suspend fun clearPrimary(
        projectId: Long,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE project_documents SET isPrimary = 1, updatedAt = :updatedAt WHERE id = :documentId AND projectId = :projectId",
    )
    suspend fun setPrimary(
        documentId: Long,
        projectId: Long,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE project_documents SET
            currentPage = :currentPage,
            rowMapping = :rowMapping,
            readingLineEnabled = :readingLineEnabled,
            readingLineYFraction = :readingLineYFraction,
            readingLineFollowCurrentRow = :readingLineFollowCurrentRow,
            verticalReadingGuideEnabled = :verticalReadingGuideEnabled,
            verticalReadingGuideXFraction = :verticalReadingGuideXFraction,
            updatedAt = :updatedAt
        WHERE id = :documentId AND projectId = :projectId
        """,
    )
    @Suppress("kotlin:S107") // Room-päivitys välittää yhden dokumenttitilan sarakkeet eksplisiittisesti.
    suspend fun updateViewerState(
        documentId: Long,
        projectId: Long,
        currentPage: Int,
        rowMapping: String?,
        readingLineEnabled: Boolean,
        readingLineYFraction: Float,
        readingLineFollowCurrentRow: Boolean,
        verticalReadingGuideEnabled: Boolean,
        verticalReadingGuideXFraction: Float,
        updatedAt: Long,
    ): Int

    @Query("DELETE FROM project_documents WHERE id = :documentId AND projectId = :projectId")
    suspend fun delete(
        documentId: Long,
        projectId: Long,
    ): Int
}
