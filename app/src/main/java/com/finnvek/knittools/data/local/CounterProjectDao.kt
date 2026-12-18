package com.finnvek.knittools.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CounterProjectDao {
    @Query("SELECT projectId FROM onboarding_projects WHERE draftId = :draftId")
    suspend fun findOnboardingProjectId(draftId: String): Long?

    @Insert
    suspend fun insertOnboardingProject(receipt: OnboardingProjectEntity)

    @Query("SELECT * FROM project_creation_receipts WHERE attemptId = :attemptId")
    suspend fun findProjectCreationReceipt(attemptId: String): ProjectCreationReceiptEntity?

    @Insert
    suspend fun insertProjectCreationReceipt(receipt: ProjectCreationReceiptEntity)

    @Insert
    suspend fun insertCompletion(event: ProjectCompletionEntity): Long

    @Query(
        "SELECT * FROM project_completions WHERE (:projectId IS NULL OR projectId = :projectId) ORDER BY completedAt DESC, id DESC",
    )
    fun observeCompletions(projectId: Long?): Flow<List<ProjectCompletionEntity>>

    @Query("SELECT * FROM counter_projects ORDER BY updatedAt DESC")
    fun getAllProjects(): Flow<List<CounterProjectEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM counter_projects)")
    fun observeHasAnyProject(): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM counter_projects)")
    suspend fun hasAnyProject(): Boolean

    @Query("SELECT * FROM counter_projects")
    suspend fun getAllProjectsOnce(): List<CounterProjectEntity>

    @Query("SELECT * FROM counter_projects WHERE id = :id")
    suspend fun getProject(id: Long): CounterProjectEntity?

    @Query("SELECT * FROM counter_projects WHERE id = :id")
    fun observeProject(id: Long): Flow<CounterProjectEntity?>

    @Insert
    suspend fun insert(project: CounterProjectEntity): Long

    @Update
    suspend fun update(project: CounterProjectEntity)

    @Query("UPDATE counter_projects SET nextStep = :nextStep WHERE id = :id AND nextStep IS :expected")
    suspend fun updateNextStep(
        id: Long,
        expected: String?,
        nextStep: String?,
    ): Int

    @Query(
        """
        UPDATE counter_projects
        SET count = :count,
            stepSize = :stepSize,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateCounterState(
        id: Long,
        count: Int,
        stepSize: Int,
        updatedAt: Long,
    )

    @Query("UPDATE counter_projects SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateName(
        id: Long,
        name: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET name = :name,
            craftType = :craftType,
            mainCounterLabelType = :mainCounterLabelType,
            mainCounterCustomLabel = :mainCounterCustomLabel,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateProjectDetails(
        id: Long,
        name: String,
        craftType: String,
        mainCounterLabelType: String,
        mainCounterCustomLabel: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET notes = :notes,
            notesCreated = CASE WHEN :hasNotes THEN 1 ELSE notesCreated END,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateNotes(
        id: Long,
        notes: String,
        updatedAt: Long,
        hasNotes: Boolean = notes.isNotBlank(),
    )

    @Query(
        """
        UPDATE counter_projects
        SET secondaryCount = :secondaryCount,
            secondaryCounterUsed = CASE
                WHEN secondaryCount != :secondaryCount THEN 1
                ELSE secondaryCounterUsed
            END,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateSecondaryCount(
        id: Long,
        secondaryCount: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET stitchCount = :stitchCount,
            stitchTrackingEnabled = :trackingEnabled,
            currentStitch = :currentStitch,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateStitchState(
        id: Long,
        stitchCount: Int?,
        trackingEnabled: Boolean,
        currentStitch: Int,
        updatedAt: Long,
    )

    @Query("UPDATE counter_projects SET currentStitch = :stitch, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCurrentStitch(
        id: Long,
        stitch: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET patternUri = :patternUri,
            patternName = :patternName,
            currentPatternPage = :currentPatternPage,
            patternRowMapping = :patternRowMapping,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePattern(
        id: Long,
        patternUri: String?,
        patternName: String?,
        currentPatternPage: Int,
        patternRowMapping: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET linkedPatternId = :linkedPatternId,
            patternName = :patternName,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePatternInformation(
        id: Long,
        linkedPatternId: Long?,
        patternName: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET patternName = :patternName,
            updatedAt = :updatedAt
        WHERE linkedPatternId = :savedPatternId
        """,
    )
    suspend fun updateLinkedPatternName(
        savedPatternId: Long,
        patternName: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET linkedPatternId = NULL,
            patternName = NULL,
            updatedAt = :updatedAt
        WHERE id = :projectId AND linkedPatternId = :expectedSavedPatternId
        """,
    )
    suspend fun clearPatternInformationIfLinked(
        projectId: Long,
        expectedSavedPatternId: Long,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE counter_projects
        SET currentPatternPage = :page,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateCurrentPatternPage(
        id: Long,
        page: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET patternRowMapping = :mapping,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePatternRowMapping(
        id: Long,
        mapping: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET linkedPatternId = :linkedPatternId,
            patternUri = :patternUri,
            patternName = :patternName,
            currentPatternPage = :currentPatternPage,
            patternRowMapping = :patternRowMapping,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePatternAttachment(
        id: Long,
        linkedPatternId: Long?,
        patternUri: String?,
        patternName: String?,
        currentPatternPage: Int,
        patternRowMapping: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET readingLineEnabled = :enabled,
            readingLineYFraction = :yFraction,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateReadingLine(
        id: Long,
        enabled: Boolean,
        yFraction: Float,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET readingLineEnabled = :enabled,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateReadingLineVisibility(
        id: Long,
        enabled: Boolean,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET currentPatternPage = :page,
            readingLineYFraction = :yFraction,
            readingLineFollowCurrentRow = :followCurrentRow,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePatternViewerLocation(
        id: Long,
        page: Int,
        yFraction: Float,
        followCurrentRow: Boolean,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET readingLineFollowCurrentRow = :followCurrentRow,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateReadingLineFollowState(
        id: Long,
        followCurrentRow: Boolean,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET verticalReadingGuideEnabled = :enabled,
            verticalReadingGuideXFraction = :xFraction,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateVerticalReadingGuide(
        id: Long,
        enabled: Boolean,
        xFraction: Float,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET stepSize = :stepSize,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateStepSize(
        id: Long,
        stepSize: Int,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET yarnCardIds = :yarnCardIds,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateYarnCardIds(
        id: Long,
        yarnCardIds: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET linkedPatternId = NULL,
            patternName = NULL,
            updatedAt = :updatedAt
        WHERE linkedPatternId IN (:patternIds)
        """,
    )
    suspend fun clearLinkedPatternIds(
        patternIds: List<Long>,
        updatedAt: Long,
    )

    @Query("SELECT COUNT(*) FROM counter_projects WHERE patternUri = :patternUri")
    suspend fun countProjectsUsingPatternUri(patternUri: String): Int

    @Query("UPDATE counter_projects SET patternUri = NULL WHERE id = :projectId AND patternUri = :patternUri")
    suspend fun clearLegacyPatternUriIfMatching(
        projectId: Long,
        patternUri: String,
    )

    @Query(
        """
        UPDATE counter_projects
        SET targetRows = :targetRows,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateTargetRows(
        id: Long,
        targetRows: Int?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET isCompleted = 1,
            totalRows = :totalRows,
            completedAt = :completedAt,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun archiveProject(
        id: Long,
        totalRows: Int,
        completedAt: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE counter_projects
        SET isCompleted = 0,
            totalRows = NULL,
            completedAt = NULL,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun reactivateProject(
        id: Long,
        updatedAt: Long,
    )

    @Query("DELETE FROM counter_projects WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM counter_projects")
    suspend fun getProjectCount(): Int

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 0 ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestActiveProject(): CounterProjectEntity?

    @Insert
    suspend fun insertHistory(entry: CounterHistoryEntity)

    @Transaction
    suspend fun updateCounterStateWithHistory(
        projectId: Long,
        count: Int,
        stepSize: Int,
        action: String,
        previousValue: Int,
        updatedAt: Long,
        linkedCounterDeltasJson: String? = null,
    ) {
        updateCounterState(projectId, count, stepSize, updatedAt)
        insertHistory(
            CounterHistoryEntity(
                projectId = projectId,
                action = action,
                previousValue = previousValue,
                newValue = count,
                linkedCounterDeltasJson = linkedCounterDeltasJson,
            ),
        )
    }

    @Query(
        "SELECT * FROM counter_history WHERE projectId = :projectId " +
            "ORDER BY id DESC LIMIT 1",
    )
    suspend fun getLatestHistory(projectId: Long): CounterHistoryEntity?

    @Query(
        "UPDATE counter_history SET sessionUndoJson = :snapshot " +
            "WHERE id = (SELECT id FROM counter_history WHERE projectId = :projectId ORDER BY id DESC LIMIT 1)",
    )
    suspend fun updateLatestHistorySessionUndo(
        projectId: Long,
        snapshot: String,
    )

    @Query("SELECT * FROM counter_history WHERE projectId = :projectId ORDER BY timestamp DESC, id DESC")
    fun observeCounterHistory(projectId: Long): Flow<List<CounterHistoryEntity>>

    @Query("DELETE FROM counter_history WHERE id = :id")
    suspend fun deleteHistoryById(id: Long)

    @Query("UPDATE counter_projects SET count = :count, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCount(
        id: Long,
        count: Int,
        updatedAt: Long,
    )

    @Transaction
    suspend fun undoLastChange(
        projectId: Long,
        updatedAt: Long,
    ) {
        val entry = getLatestHistory(projectId) ?: return
        updateCount(projectId, entry.previousValue, updatedAt)
        deleteHistoryById(entry.id)
    }

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 0 ORDER BY updatedAt DESC, id DESC")
    fun getActiveProjects(): Flow<List<CounterProjectEntity>>

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 0 ORDER BY name COLLATE NOCASE ASC, id DESC")
    fun getActiveProjectsByName(): Flow<List<CounterProjectEntity>>

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 0 ORDER BY createdAt DESC, id DESC")
    fun getActiveProjectsByCreated(): Flow<List<CounterProjectEntity>>

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 1 ORDER BY completedAt DESC, id DESC")
    fun getCompletedProjects(): Flow<List<CounterProjectEntity>>

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 1 ORDER BY name COLLATE NOCASE ASC, id DESC")
    fun getCompletedProjectsByName(): Flow<List<CounterProjectEntity>>

    @Query("SELECT * FROM counter_projects WHERE isCompleted = 1 ORDER BY createdAt DESC, id DESC")
    fun getCompletedProjectsByCreated(): Flow<List<CounterProjectEntity>>

    @Query("SELECT COUNT(*) FROM counter_projects WHERE isCompleted = 0")
    suspend fun getActiveProjectCount(): Int
}
