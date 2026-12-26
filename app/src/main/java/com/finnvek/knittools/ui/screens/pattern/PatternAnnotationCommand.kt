package com.finnvek.knittools.ui.screens.pattern

import com.finnvek.knittools.domain.model.PatternAnnotation
import com.finnvek.knittools.domain.model.PatternAnnotationOwner
import com.finnvek.knittools.domain.model.TextBoxPayload
import com.finnvek.knittools.repository.DeletedPatternAnnotations
import com.finnvek.knittools.repository.PatternAnnotationRepository

sealed interface PatternAnnotationCommand {
    suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand

    data class EditText(
        val owner: PatternAnnotationOwner,
        val before: PatternAnnotation,
        val text: String,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            val after = repository.updateText(owner, before, text)
            return EditText(owner, after, (before.payload as TextBoxPayload).text)
        }
    }

    data class Insert(
        val annotation: PatternAnnotation,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            val id = repository.insertAnnotation(annotation)
            return Delete(annotation.copy(id = id))
        }
    }

    data class Delete(
        val annotation: PatternAnnotation,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand =
            Restore(annotation, repository.deleteAnnotation(annotation.id))
    }

    data class Restore(
        val annotation: PatternAnnotation,
        val deleted: DeletedPatternAnnotations,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            repository.restoreDeleted(deleted)
            return Delete(annotation)
        }
    }

    data class Update(
        val before: PatternAnnotation,
        val after: PatternAnnotation,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            repository.replaceIfUnchanged(listOf(before), listOf(after))
            return Update(before = after, after = before)
        }
    }

    data class UpdateBatch(
        val before: List<PatternAnnotation>,
        val after: List<PatternAnnotation>,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            repository.replaceIfUnchanged(before, after)
            return UpdateBatch(before = after, after = before)
        }
    }

    data class ClearPage(
        val layerId: Long,
        val page: Int,
        val expected: DeletedPatternAnnotations? = null,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            val removed = repository.clearPage(layerId, page, expected)
            return RestorePage(layerId, page, removed)
        }
    }

    data class RestorePage(
        val layerId: Long,
        val page: Int,
        val annotations: DeletedPatternAnnotations,
    ) : PatternAnnotationCommand {
        override suspend fun apply(repository: PatternAnnotationRepository): PatternAnnotationCommand {
            repository.restoreDeleted(annotations)
            return ClearPage(layerId, page, annotations)
        }
    }
}
