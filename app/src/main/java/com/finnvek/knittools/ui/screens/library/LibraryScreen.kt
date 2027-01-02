package com.finnvek.knittools.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.formatIntegerForDisplay
import com.finnvek.knittools.ui.components.HubListItem
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.layout.contentWidth
import com.finnvek.knittools.ui.navigation.Screen
import com.finnvek.knittools.ui.theme.TitleAccent
import com.finnvek.knittools.ui.theme.knitToolsColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onNavigate: (Screen) -> Unit,
    viewModelProvider: @Composable () -> LibraryViewModel = { hiltViewModel() },
) {
    val viewModel = viewModelProvider()
    val locale = rememberCurrentLocale()
    val cardCount by viewModel.measurementCardCount.collectAsStateWithLifecycle(initialValue = 0)
    val savedPatternCount by viewModel.savedPatternCount.collectAsStateWithLifecycle(initialValue = 0)
    val yarnCardCount by viewModel.yarnCardCount.collectAsStateWithLifecycle(initialValue = 0)
    val photoCount by viewModel.photoCount.collectAsStateWithLifecycle(initialValue = 0)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPhotoAvailability() }

    Scaffold(
        modifier = Modifier.fillMaxSize().wrapContentWidth().contentWidth(ContentWidthPolicy.ListDetail),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // MY COLLECTION -osio
            item {
                SectionLabel(
                    text = stringResource(R.string.library_my_collection),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.saved_patterns_title),
                    description = stringResource(R.string.desc_saved_patterns),
                    onClick = { onNavigate(Screen.SavedPatterns) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Primary),
                    trailingText = formatIntegerForDisplay(savedPatternCount.toLong(), locale),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.my_yarn_title),
                    description = stringResource(R.string.desc_my_yarn),
                    onClick = { onNavigate(Screen.MyYarn) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Secondary),
                    trailingText = formatIntegerForDisplay(yarnCardCount.toLong(), locale),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.all_photos_title),
                    description = stringResource(R.string.desc_all_photos),
                    onClick = {
                        onNavigate(Screen.AllPhotos)
                    },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Tertiary),
                    trailingText = formatIntegerForDisplay(photoCount.toLong(), locale),
                )
            }

            item {
                HubListItem(
                    title = stringResource(R.string.measure_card_title),
                    description = stringResource(R.string.measure_card_desc),
                    onClick = { onNavigate(Screen.MeasurementCards) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Teal),
                    trailingText = formatIntegerForDisplay(cardCount.toLong(), locale),
                )
            }

            // REFERENCE -osio
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionLabel(
                    text = stringResource(R.string.library_reference),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.tool_needle_sizes),
                    description = stringResource(R.string.desc_needle_sizes),
                    onClick = { onNavigate(Screen.Needles) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Primary),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.size_charts_title),
                    description = stringResource(R.string.desc_size_charts),
                    onClick = { onNavigate(Screen.SizeCharts) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Secondary),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.abbreviations_title),
                    description = stringResource(R.string.desc_abbreviations),
                    onClick = { onNavigate(Screen.Abbreviations) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Tertiary),
                )
            }
            item {
                HubListItem(
                    title = stringResource(R.string.chart_symbols_title),
                    description = stringResource(R.string.desc_chart_symbols),
                    onClick = { onNavigate(Screen.ChartSymbols) },
                    titleColor = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Rose),
                )
            }
        }
    }
}
