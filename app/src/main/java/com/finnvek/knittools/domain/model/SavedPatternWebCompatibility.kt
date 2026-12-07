package com.finnvek.knittools.domain.model

val SavedPattern.webPatternUrlOrNull: WebPatternUrl?
    get() {
        if (!localPdfUri.isNullOrBlank()) return null
        if (source != SavedPatternSource.WebLink && source != SavedPatternSource.Other) return null
        val validation =
            validateWebPatternUrl(originalUrl) as? WebPatternUrlValidation.Valid
                ?: validateWebPatternUrl(canonicalUrl) as? WebPatternUrlValidation.Valid
        return validation?.value?.takeIf { source == SavedPatternSource.WebLink || !it.isRavelryPattern }
    }

val SavedPattern.isWebPatternCompatible: Boolean
    get() = webPatternUrlOrNull != null
