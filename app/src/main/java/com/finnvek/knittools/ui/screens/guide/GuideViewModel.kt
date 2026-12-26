package com.finnvek.knittools.ui.screens.guide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.repository.CounterRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.text.Normalizer
import javax.inject.Inject

@HiltViewModel
class GuideViewModel
    @Inject
    constructor(
        private val repository: CounterRepository,
        proManager: ProManager,
        private val analytics: UsageAnalytics,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        val proState =
            combine(proManager.proState, proManager.initialStateReady) { state, ready ->
                state.takeIf { ready }
            }

        private val mutableProjectChoice = MutableStateFlow<GuideProjectChoice?>(null)
        internal val projectChoice = mutableProjectChoice.asStateFlow()

        internal fun setProjectChoice(choice: GuideProjectChoice?) {
            mutableProjectChoice.value = choice
        }

        private var opened = false

        fun onOpened() {
            if (opened) return
            opened = true
            analytics.track(UsageEvent.GUIDE_OPENED)
        }

        fun projectsForAction(action: GuideAction): Deferred<List<CounterProject>> =
            viewModelScope.async(ioDispatcher) {
                when (action) {
                    GuideAction.OpenCounter -> repository.getActiveProjects().first()
                    GuideAction.OpenProject -> repository.getAllProjects().first()
                    else -> emptyList()
                }
            }
    }

internal data class GuideProjectChoice(
    val action: GuideAction,
    val projects: List<CounterProject>,
)

internal fun guideSearchIndex(label: (Int) -> String): Map<GuideItem, String> =
    GuideTopic.byId.values.associateWith { article ->
        val labels =
            listOfNotNull(
                article.title,
                article.introduction,
                article.steps,
                article.result,
                article.subtitle,
                guideQuestions[article.id],
            ) + article.keywords
        normalizedGuideText(labels.joinToString("\n") { label(it).replace("**", "") })
    }

internal fun guideSearchWords(term: String): List<String> =
    normalizedGuideText(term).split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()

internal fun searchGuide(
    index: Map<GuideItem, String>,
    term: String,
    title: (GuideItem) -> String,
): List<GuideItem> {
    val words = guideSearchWords(term)
    if (words.isEmpty()) return emptyList()
    return index
        .filterValues { body -> words.all(body::contains) }
        .keys
        .sortedByDescending { item ->
            val heading = normalizedGuideText(title(item))
            words.count(heading::contains)
        }
}

private val combiningMarks = Regex("\\p{M}+")

internal fun normalizedGuideText(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "")

internal fun projectForGuide(
    projects: List<CounterProject>,
    origin: Long?,
): Long? =
    if (origin != null) {
        projects.find { it.id == origin }?.id
    } else {
        projects.singleOrNull()?.id
    }
