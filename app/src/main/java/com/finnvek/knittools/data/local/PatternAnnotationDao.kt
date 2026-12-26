package com.finnvek.knittools.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.finnvek.knittools.data.storage.PATTERN_PDF_EXPORT_MAX_ANNOTATIONS
import com.finnvek.knittools.data.storage.PATTERN_PDF_EXPORT_MAX_ANNOTATION_PAYLOAD_BYTES
import com.finnvek.knittools.domain.model.PatternAnnotation
import com.finnvek.knittools.domain.model.PatternAnnotationKind
import com.finnvek.knittools.domain.model.PatternAnnotationOwner
import com.finnvek.knittools.domain.model.PatternAnnotationPageBudget
import com.finnvek.knittools.domain.model.PatternAnnotationPageLimitException
import com.finnvek.knittools.domain.model.PatternAnnotationPayloadCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
abstract class PatternAnnotationDao {
    @Query("SELECT * FROM pattern_annotation_layers WHERE id = :layerId")
    abstract suspend fun getTextEditLayer(layerId: Long): PatternAnnotationLayerEntity?

    @Transaction
    open suspend fun updateText(
        owner: PatternAnnotationOwner,
        expected: PatternAnnotation,
        text: String,
    ): PatternAnnotation {
        getTextEditLayer(expected.layerId).requireTextEditOwner(owner)
        val current =
            getPageBounded(expected.layerId, expected.page).firstOrNull { it.id == expected.id }
                ?: throw PatternAnnotationTextConflict()
        // Undo can restore the same content with a newer modification timestamp.
        val currentContent = current.toDomain()?.copy(updatedAt = expected.updatedAt)
        if (expected.kind != PatternAnnotationKind.TEXT_BOX || currentContent != expected) {
            throw PatternAnnotationTextConflict()
        }
        val json =
            requireNotNull(
                PatternAnnotationPayloadCodec.replaceText(current.payloadVersion, current.payloadJson, text),
            ) {
                "Invalid annotation text"
            }
        val updated =
            current.copy(
                payloadJson = json,
                updatedAt =
                    maxOf(
                        System.currentTimeMillis(),
                        Math.addExact(current.updatedAt, 1L),
                    ),
            )
        updateUnchecked(updated)
        getPageBounded(updated.layerId, updated.page)
        return checkNotNull(updated.toDomain())
    }

    @Query("SELECT EXISTS(SELECT 1 FROM pattern_annotations WHERE layerId = :layerId AND page = :page)")
    abstract fun observePageChanges(
        layerId: Long,
        page: Int,
    ): Flow<Boolean>

    fun observePage(
        layerId: Long,
        page: Int,
    ): Flow<List<PatternAnnotationEntity>> = observePageChanges(layerId, page).map { getPageBounded(layerId, page) }

    @Query(
        """
        SELECT COUNT(*) AS annotationCount,
            COALESCE(SUM(LENGTH(CAST(payloadJson AS BLOB))), 0) AS payloadBytes
        FROM (SELECT payloadJson FROM pattern_annotations WHERE layerId = :layerId AND page = :page LIMIT :limit)
        """,
    )
    protected abstract suspend fun getPageStats(
        layerId: Long,
        page: Int,
        limit: Long,
    ): PatternAnnotationExportStats

    @Query(
        """
        SELECT * FROM pattern_annotations
        WHERE layerId = :layerId AND page = :page
        ORDER BY zIndex ASC, id ASC
        LIMIT :limit
        """,
    )
    protected abstract suspend fun getPageRows(
        layerId: Long,
        page: Int,
        limit: Long,
    ): List<PatternAnnotationEntity>

    @Transaction
    open suspend fun getPageBounded(
        layerId: Long,
        page: Int,
    ): List<PatternAnnotationEntity> {
        val limit = PatternAnnotationPageBudget.MAX_WORK + 1
        val stats = getPageStats(layerId, page, limit)
        if (stats.annotationCount > PatternAnnotationPageBudget.MAX_WORK ||
            stats.payloadBytes > PatternAnnotationPageBudget.MAX_PAYLOAD_BYTES
        ) {
            throw PatternAnnotationPageLimitException()
        }
        return getPageRows(layerId, page, limit).also(::validatePages)
    }

    @Query(
        """
        SELECT * FROM pattern_annotations
        WHERE layerId IN (:layerIds)
        ORDER BY page ASC, zIndex ASC, id ASC
        LIMIT :limit
        """,
    )
    protected abstract suspend fun getForLayersLimited(
        layerIds: List<Long>,
        limit: Int,
    ): List<PatternAnnotationEntity>

    @Query(
        """
        SELECT COUNT(*) AS annotationCount,
            COALESCE(SUM(LENGTH(CAST(payloadJson AS BLOB))), 0) AS payloadBytes
        FROM (SELECT payloadJson FROM pattern_annotations WHERE layerId IN (:layerIds) LIMIT :limit)
        """,
    )
    protected abstract suspend fun getExportStats(
        layerIds: List<Long>,
        limit: Int,
    ): PatternAnnotationExportStats

    @Transaction
    open suspend fun getForLayersBounded(
        layerIds: List<Long>,
        maxAnnotations: Int,
        maxPayloadBytes: Long,
    ): List<PatternAnnotationEntity> {
        require(maxAnnotations in 0..PATTERN_PDF_EXPORT_MAX_ANNOTATIONS)
        require(maxPayloadBytes in 0L..PATTERN_PDF_EXPORT_MAX_ANNOTATION_PAYLOAD_BYTES)
        val stats = getExportStats(layerIds, maxAnnotations + 1)
        check(stats.annotationCount <= maxAnnotations) {
            "Pattern annotation export limit exceeded"
        }
        check(stats.payloadBytes <= maxPayloadBytes) { "Pattern annotation export payload limit exceeded" }
        val annotations = getForLayersLimited(layerIds, maxAnnotations + 1)
        check(annotations.size <= maxAnnotations) { "Pattern annotation export limit exceeded" }
        validatePages(annotations)
        return annotations
    }

    @Insert
    protected abstract suspend fun insertUnchecked(annotation: PatternAnnotationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun restoreUnchecked(annotations: List<PatternAnnotationEntity>)

    @Update
    protected abstract suspend fun updateUnchecked(annotation: PatternAnnotationEntity)

    @Query(
        """
        SELECT payloadJson FROM pattern_annotations
        WHERE id = :id AND kind = :kind AND payloadVersion = :payloadVersion
            AND LENGTH(CAST(payloadJson AS BLOB)) <= :maxPayloadBytes
        """,
    )
    protected abstract suspend fun getCompatiblePayload(
        id: Long,
        kind: String,
        payloadVersion: Int,
        maxPayloadBytes: Int,
    ): String?

    @Transaction
    open suspend fun insert(annotation: PatternAnnotationEntity): Long {
        requireEditableLayer(annotation.layerId)
        val id = insertUnchecked(annotation)
        getPageBounded(annotation.layerId, annotation.page)
        return id
    }

    @Transaction
    open suspend fun update(annotation: PatternAnnotationEntity) {
        requireEditableLayer(annotation.layerId)
        getAnnotationLayerId(annotation.id)?.let { requireEditableLayer(it) }
        updateUnchecked(preserveStoredPayloadFields(annotation))
        getPageBounded(annotation.layerId, annotation.page)
    }

    @Transaction
    open suspend fun replaceIfUnchanged(
        expected: List<PatternAnnotationEntity>,
        replacements: List<PatternAnnotationEntity>,
    ) {
        require(expected.map { it.id }.toSet() == replacements.map { it.id }.toSet())
        for ((location, snapshots) in expected.groupBy { it.layerId to it.page }) {
            val current = getPageBounded(location.first, location.second).associateBy { it.id }
            for (snapshot in snapshots) {
                val stored = current[snapshot.id]?.toDomain()
                if (stored == null || stored.copy(updatedAt = snapshot.updatedAt) != snapshot.toDomain()) {
                    throw PatternAnnotationTextConflict()
                }
            }
        }
        if (replacements.size == 1) update(replacements.single()) else restoreBatch(replacements)
    }

    @Transaction
    open suspend fun restoreBatch(annotations: List<PatternAnnotationEntity>) {
        val editableLayers = annotations.mapTo(mutableSetOf()) { it.layerId }
        for (id in annotations.map { it.id }.distinct()) {
            getAnnotationLayerId(id)?.let(editableLayers::add)
        }
        editableLayers.forEach { requireEditableLayer(it) }
        restoreUnchecked(annotations.map { preserveStoredPayloadFields(it) })
        // Tarkistetaan REPLACE-erän lopputila myös toistuvilla ID-arvoilla ja sivun tai tason vaihtuessa.
        annotations.map { it.layerId to it.page }.distinct().forEach { (layerId, page) ->
            getPageBounded(layerId, page)
        }
    }

    private suspend fun preserveStoredPayloadFields(annotation: PatternAnnotationEntity): PatternAnnotationEntity {
        val storedJson =
            getCompatiblePayload(
                annotation.id,
                annotation.kind,
                annotation.payloadVersion,
                PatternAnnotationPayloadCodec.MAX_PAYLOAD_BYTES,
            ) ?: return annotation
        if (storedJson == annotation.payloadJson) return annotation
        return annotation.copy(
            payloadJson = PatternAnnotationPayloadCodec.preserveUnknownFields(storedJson, annotation.payloadJson),
        )
    }

    @Query("DELETE FROM pattern_annotations WHERE layerId = :layerId AND page = :page")
    protected abstract suspend fun deleteForPageUnchecked(
        layerId: Long,
        page: Int,
    )

    @Query("DELETE FROM pattern_annotations WHERE id = :id")
    protected abstract suspend fun deleteByIdUnchecked(id: Long)

    @Query("SELECT layerId FROM pattern_annotations WHERE id = :id")
    protected abstract suspend fun getAnnotationLayerId(id: Long): Long?

    @Transaction
    open suspend fun deleteForPage(
        layerId: Long,
        page: Int,
        expected: List<PatternAnnotationEntity>? = null,
    ): List<PatternAnnotationEntity> {
        requireEditableLayer(layerId)
        val annotations = getPageBounded(layerId, page)
        if (expected != null && !matchesPageSnapshot(annotations, expected)) throw PatternAnnotationTextConflict()
        deleteForPageUnchecked(layerId, page)
        return annotations
    }

    @Query("SELECT * FROM pattern_annotations WHERE id = :id AND LENGTH(CAST(payloadJson AS BLOB)) <= :maxBytes")
    protected abstract suspend fun getForDeletion(
        id: Long,
        maxBytes: Int,
    ): PatternAnnotationEntity?

    @Transaction
    open suspend fun deleteById(id: Long): PatternAnnotationEntity {
        val row = checkNotNull(getForDeletion(id, PatternAnnotationPayloadCodec.MAX_PAYLOAD_BYTES))
        requireEditableLayer(row.layerId)
        checkNotNull(row.toDomain())
        deleteByIdUnchecked(id)
        return row
    }
}

private fun matchesPageSnapshot(
    current: List<PatternAnnotationEntity>,
    expected: List<PatternAnnotationEntity>,
): Boolean =
    current.size == expected.size &&
        current.indices.all { index ->
            val snapshot = expected[index]
            current[index].copy(updatedAt = snapshot.updatedAt) == snapshot
        }

private suspend fun PatternAnnotationDao.requireEditableLayer(layerId: Long) {
    val layer = checkNotNull(getTextEditLayer(layerId)) { "Annotation layer no longer exists" }
    check(layer.projectId == null || layer.isActive) { "Annotation layer is not editable" }
}

private fun PatternAnnotationLayerEntity?.requireTextEditOwner(owner: PatternAnnotationOwner) {
    val layer = this ?: throw PatternAnnotationTextConflict()
    val editable =
        when (owner) {
            is PatternAnnotationOwner.Project -> layer.projectId == owner.projectId && layer.isActive
            is PatternAnnotationOwner.SavedPattern -> layer.savedPatternId == owner.savedPatternId
        }
    if (!editable || layer.documentKey != owner.documentKey) throw PatternAnnotationTextConflict()
}

private fun validatePages(annotations: List<PatternAnnotationEntity>) {
    val budgets = mutableMapOf<Pair<Long, Int>, PatternAnnotationPageBudget>()
    for (entity in annotations) {
        if (entity.payloadJson.length > PatternAnnotationPayloadCodec.MAX_PAYLOAD_BYTES) {
            throw PatternAnnotationPageLimitException()
        }
        val annotation = entity.toDomain() ?: throw PatternAnnotationPageLimitException()
        budgets
            .getOrPut(entity.layerId to entity.page) { PatternAnnotationPageBudget() }
            .add(
                annotation.payload,
                entity.payloadJson
                    .encodeToByteArray()
                    .size
                    .toLong(),
            )
    }
}

data class PatternAnnotationExportStats(
    val annotationCount: Long,
    val payloadBytes: Long,
)

internal class PatternAnnotationTextConflict : IllegalStateException("Annotation changed while editing")
