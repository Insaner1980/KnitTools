package com.finnvek.knittools.ui.screens.gauge

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.repository.CounterRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class GaugeScreenParsingTest {
    private lateinit var viewModel: GaugeViewModel
    private val store = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val preferences = mockk<PreferencesManager>()
        every { preferences.preferences } returns flowOf(AppPreferences())
        viewModel = GaugeViewModel(SavedStateHandle(), preferences, mockk<CounterRepository>())
        store.put("gauge", viewModel)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `conversion rejects zero or negative personal gauge without blocking the valid axis`() {
        validAdjustment()
        listOf("0", "-1").forEach { invalid ->
            edit(GaugeField.ACTUAL_STITCHES, invalid)
            assertNull(viewModel.state.value.stitchAdjustment)
            assertNotNull(viewModel.state.value.rowAdjustment)
        }
        edit(GaugeField.ACTUAL_STITCHES, "22")
        edit(GaugeField.ACTUAL_ROWS, "0")
        assertNotNull(viewModel.state.value.stitchAdjustment)
        assertNull(viewModel.state.value.rowAdjustment)
    }

    @Test
    fun `conversion rejects zero or negative pattern instruction counts independently`() {
        validAdjustment()
        listOf("0", "-1").forEach { invalid ->
            edit(GaugeField.PATTERN_STITCH_COUNT, invalid)
            assertNull(viewModel.state.value.stitchAdjustment)
            assertNotNull(viewModel.state.value.rowAdjustment)
        }
        edit(GaugeField.PATTERN_STITCH_COUNT, "100")
        edit(GaugeField.PATTERN_ROW_COUNT, "0")
        assertNotNull(viewModel.state.value.stitchAdjustment)
        assertNull(viewModel.state.value.rowAdjustment)
    }

    private fun validAdjustment() {
        edit(GaugeField.PATTERN_STITCHES, "20")
        edit(GaugeField.PATTERN_ROWS, "30")
        edit(GaugeField.ACTUAL_STITCHES, "22")
        edit(GaugeField.ACTUAL_ROWS, "32")
        edit(GaugeField.PATTERN_STITCH_COUNT, "100")
        edit(GaugeField.PATTERN_ROW_COUNT, "80")
    }

    private fun edit(
        field: GaugeField,
        value: String,
    ) {
        viewModel.onAction(GaugeAction.Edit(field, value), Locale.US)
    }
}
