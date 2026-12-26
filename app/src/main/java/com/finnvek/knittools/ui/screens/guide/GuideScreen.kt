package com.finnvek.knittools.ui.screens.guide

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.di.AppDispatchers
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.ui.LocalUsageAnalytics
import com.finnvek.knittools.ui.components.OverviewLinkRow
import com.finnvek.knittools.ui.components.OverviewTextAction
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.SearchTextField
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.theme.ProjectOverviewDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import kotlinx.coroutines.withContext

@Composable
fun GuideScreen(
    topic: GuideTopic?,
    proState: ProState?,
    onBack: () -> Unit,
    onTopicSelected: (GuideTopic) -> Unit,
    onAction: (GuideAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var history by rememberSaveable(topic) { mutableStateOf(listOf<String>()) }
    val current = history.lastOrNull()?.let { GuideTopic.byId[it] }
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val open: (String) -> Unit = { id ->
        focus.clearFocus()
        history = history.takeWhile { it != id } + id
    }
    val back: () -> Unit = {
        if (history.isEmpty()) {
            onBack()
        } else {
            holder.removeState(history.last())
            history = history.dropLast(1)
        }
    }
    BackHandler(enabled = current != null, onBack = back)
    val analytics = LocalUsageAnalytics.current

    fun trackTopic(selected: GuideTopic) {
        analytics.track(UsageEvent.GUIDE_TOPIC_OPENED, selected.analyticsDetail)
    }
    val title =
        when (current?.id) {
            "repeat", "stripes" -> R.string.manual_repeat_title
            else -> GuideTopic.byArticle[current?.id]?.title ?: topic?.title ?: R.string.guide_screen_title
        }
    ToolScreenScaffold(title = stringResource(title), onBack = back, modifier = modifier, wrapTitle = true) {
        holder.SaveableStateProvider(current?.id ?: "index") {
            val layout =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = ProjectOverviewDimens.ScreenHorizontalPadding)
            if (topic == null && current == null) {
                GuideHome(
                    onTopicSelected = { selected ->
                        trackTopic(selected)
                        onTopicSelected(selected)
                    },
                    open = { id ->
                        trackTopic(GuideTopic.byArticle.getValue(id))
                        open(id)
                    },
                    modifier = layout,
                )
            } else {
                Column(
                    layout
                        .verticalScroll(rememberScrollState())
                        .padding(
                            top = ProjectOverviewDimens.TopContentGap,
                            bottom = ProjectOverviewDimens.ContentBottomPadding,
                        ),
                ) {
                    if (current != null) {
                        GuideArticle(current, proState, open, onAction)
                    } else if (topic != null) {
                        GuideIndex(topic, open)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideHome(
    onTopicSelected: (GuideTopic) -> Unit,
    open: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val resources = LocalResources.current
    val index =
        key(resources.configuration.locales) {
            produceState<Map<GuideItem, String>?>(null, resources) {
                value = withContext(AppDispatchers.IO) { guideSearchIndex { resources.getString(it) } }
            }.value
        }
    Column(modifier) {
        SearchTextField(
            value = query,
            onValueChange = { query = it },
            label = stringResource(R.string.manual_search),
            clearLabel = stringResource(R.string.manual_clear),
        )
        if (term.isEmpty()) {
            LazyColumn {
                items(GuideTopic.entries, key = { it.key }) { section ->
                    OverviewLinkRow(
                        title = stringResource(section.title),
                        subtitle = stringResource(section.subtitle),
                        glyph = section.glyph,
                        onClick = { onTopicSelected(section) },
                    )
                    GuideDivider()
                }
            }
        } else if (index == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val results = remember(term, index) { searchGuide(index, term) { resources.getString(it.title) } }
            SectionLabel(
                text = stringResource(R.string.manual_results) + " (${results.size})",
                modifier = Modifier.padding(vertical = ProjectOverviewDimens.ContentGap),
            )
            GuideDivider()
            if (results.isEmpty()) {
                Text(
                    stringResource(R.string.manual_empty),
                    Modifier.padding(vertical = ProjectOverviewDimens.ContentGap),
                )
                OverviewTextAction(stringResource(R.string.manual_topics), onClick = { query = "" })
            } else {
                androidx.compose.runtime.key(term) {
                    LazyColumn {
                        items(results, key = { it.id }) { result ->
                            SearchResult(result, term) { open(result.id) }
                            GuideDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResult(
    article: GuideItem,
    term: String,
    onClick: () -> Unit,
) {
    val title = stringResource(article.title)
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    val highlighted =
        buildAnnotatedString {
            append(title)
            val words = guideSearchWords(term)
            for (match in Regex("""[\p{L}\p{M}\p{N}]+""").findAll(title)) {
                if (words.any(normalizedGuideText(match.value)::contains)) {
                    addStyle(SpanStyle(color = accent), match.range.first, match.range.last + 1)
                }
            }
        }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = ProjectOverviewDimens.DetailRowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(highlighted, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(GuideTopic.byArticle.getValue(article.id).title),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
private fun GuideIndex(
    topic: GuideTopic,
    open: (String) -> Unit,
) {
    if (topic == GuideTopic.EXTRA) {
        Text(stringResource(R.string.manual_intro_choose), style = MaterialTheme.typography.bodyLarge)
    }
    topic.items.forEach { item ->
        if (item.id == "stripes") return@forEach
        if (item.id == "choose" || item.id == "add") {
            SectionLabel(
                stringResource(if (item.id == "choose") R.string.manual_choose else R.string.manual_manage),
                Modifier.padding(top = ProjectOverviewDimens.SectionTopGap, bottom = ProjectOverviewDimens.ContentGap),
            )
        }
        GuideDivider()
        OverviewLinkRow(
            title = stringResource(item.title),
            subtitle = item.subtitle?.let { stringResource(it) },
            glyph = null,
            onClick = { open(item.id) },
        )
    }
    if (topic == GuideTopic.FAQ) {
        guideQuestions.forEach { (id, label) ->
            GuideDivider()
            OverviewLinkRow(stringResource(label), null, null, onClick = { open(id) })
        }
    }
    GuideDivider()
}

@Composable
private fun GuideArticle(
    item: GuideItem,
    proState: ProState?,
    open: (String) -> Unit,
    onAction: (GuideAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.DetailRowGap)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.ContentGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(if (item.id == "repeat") R.string.manual_heading_repeat else item.title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            if (item.proFeature != null) {
                val guideAccess = proActionAccess(proState ?: ProState(), proState != null, item.proFeature)
                ProMarker(guideAccess)
            }
        }
        item.introduction?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (item.id ==
                        "restore"
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
        if (item.id == "restore") {
            Text(stringResource(R.string.backup_privacy), style = MaterialTheme.typography.bodyLarge)
        }
        GuideExample(item.id)
        stringResource(item.steps).lines().forEachIndexed { index, step ->
            if (item.id == "restore" && index == 4) BackupPreview()
            GuideStep(index + 1, step)
        }
        if (item.id == "step") MainButtons(2)
        if (item.result != item.introduction) {
            Text(
                guideText(stringResource(item.result)),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OverviewTextAction(
                stringResource(item.action.label),
                onClick = { onAction(item.action) },
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            )
        }
        ArticleLinks(item, open)
    }
}

@Composable
private fun ArticleLinks(
    item: GuideItem,
    open: (String) -> Unit,
) {
    val group = GuideTopic.byArticle.getValue(item.id).items
    val links =
        if (item.related.isEmpty()) {
            group.getOrNull(group.indexOf(item) + 1)?.let { listOf(it.id) }.orEmpty()
        } else {
            item.related
        }
    Column {
        links.forEachIndexed { index, id ->
            val next = index == 0 && item.id != "stripes"
            if (!next && (index == 0 || (index == 1 && item.id != "stripes"))) {
                SectionLabel(
                    stringResource(R.string.manual_also),
                    Modifier.padding(vertical = ProjectOverviewDimens.ContentGap),
                )
            }
            GuideDivider()
            val label = stringResource(GuideTopic.byId.getValue(id).title)
            OverviewLinkRow(
                title = if (next) stringResource(R.string.manual_next) else label,
                subtitle = if (next) label else null,
                glyph = null,
                onClick = { open(id) },
            )
        }
    }
}

@Composable
private fun GuideStep(
    number: Int,
    step: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.ContentGap)) {
        Text(
            "$number.",
            color = MaterialTheme.knitToolsColors.primaryReadable,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            guideText(step),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

private fun guideText(text: String) =
    buildAnnotatedString {
        text.split("**").forEachIndexed { index, part ->
            if (index % 2 == 0) append(part) else withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
        }
    }

@Composable
internal fun GuideDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
