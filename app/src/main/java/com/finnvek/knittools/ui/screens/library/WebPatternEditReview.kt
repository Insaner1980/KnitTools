package com.finnvek.knittools.ui.screens.library

import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.webPatternUrlOrNull
import java.io.Serializable

data class WebPatternEditVersion(
    val updatedAt: Long,
    val title: String,
    val designer: String,
    val url: String,
) : Serializable {
    internal operator fun get(field: WebPatternEditorField): String =
        when (field) {
            WebPatternEditorField.Title -> title
            WebPatternEditorField.Url -> url
            WebPatternEditorField.Designer -> designer
        }

    private companion object {
        const val serialVersionUID = 1L
    }
}

internal fun SavedPattern.editVersion() =
    WebPatternEditVersion(updatedAt, name, designerName.orEmpty(), webPatternUrlOrNull?.originalUrl.orEmpty())

internal operator fun WebPatternEditorUiState.get(field: WebPatternEditorField): String =
    when (field) {
        WebPatternEditorField.Title -> title
        WebPatternEditorField.Url -> url
        WebPatternEditorField.Designer -> designer
    }

enum class WebPatternValueChoice { Draft, Saved }

data class WebPatternEditReview(
    val latest: WebPatternEditVersion,
    val choices: Map<WebPatternEditorField, WebPatternValueChoice?>,
) : Serializable {
    val ready: Boolean get() = WebPatternEditorField.entries.all { choices[it] != null }

    internal fun selectedValue(
        field: WebPatternEditorField,
        draft: WebPatternEditorUiState,
    ): String =
        when (requireNotNull(choices[field])) {
            WebPatternValueChoice.Draft -> draft[field]
            WebPatternValueChoice.Saved -> latest[field]
        }

    companion object {
        private const val serialVersionUID = 1L

        internal fun compare(
            base: WebPatternEditVersion?,
            draft: WebPatternEditorUiState,
            latest: WebPatternEditVersion,
        ): WebPatternEditReview {
            val choices =
                WebPatternEditorField.entries.associateWith { field ->
                    val mine = draft[field].trim()
                    val saved = latest[field]
                    val original = base?.get(field)
                    when {
                        mine == saved || mine == original -> WebPatternValueChoice.Saved
                        saved == original -> WebPatternValueChoice.Draft
                        else -> null
                    }
                }
            return WebPatternEditReview(latest, choices)
        }
    }
}
