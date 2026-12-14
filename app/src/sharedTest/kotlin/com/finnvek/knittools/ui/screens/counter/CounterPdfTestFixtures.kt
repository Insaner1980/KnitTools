package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.domain.model.ProjectDocument

internal fun counterPdfTestDocument(
    id: Long,
    primary: Boolean,
) = ProjectDocument(
    id = id,
    projectId = 7L,
    savedPatternId = null,
    documentKey = "document-$id",
    label = "Pattern $id",
    localPdfUri = "file:///pattern-$id.pdf",
    sortOrder = if (primary) 1 else 0,
    isPrimary = primary,
    currentPage = 0,
    rowMapping = null,
    readingLineEnabled = false,
    readingLineYFraction = 0.5f,
    readingLineFollowCurrentRow = false,
    verticalReadingGuideEnabled = false,
    verticalReadingGuideXFraction = 0.5f,
    createdAt = 1L,
    updatedAt = 1L,
)
