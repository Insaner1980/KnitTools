package com.finnvek.knittools.ui.screens.library

import com.finnvek.knittools.domain.model.BodyMeasurement
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.domain.model.CustomMeasurement
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class MeasurementDraftTest {
    private val finnish = Locale.forLanguageTag("fi-FI")

    @Test
    fun arabicDecimalInputRetainsItsValue() {
        assertEquals(125.0, LengthInput().edit("١٢٫٥", inches = false).mm)
    }

    @Test
    fun unitChangesAndRestoredDraftKeepUnroundedMeasurements() {
        val data =
            CardMeasurements(
                name = "Kaisa",
                clothing = "M",
                shoe = "38",
                lengths = mapOf(BodyMeasurement.CHEST to 925.0),
                custom = listOf(CustomMeasurement("Ranne", 162.5)),
                notes = "Väljä hiha",
            )
        var draft = MeasurementDraft(data).display(false, finnish)
        assertEquals("92,5", draft.lengths.first().raw)
        repeat(30) {
            draft = draft.display(true, Locale.US).display(false, finnish)
        }
        val restored = Json.decodeFromString<MeasurementDraft>(Json.encodeToString(draft))
        assertEquals(data, restored.measurements())
        val edited = restored.custom.single().edit("6.5", true)
        assertEquals(165.1, requireNotNull(edited.mm), 0.00001)
        assertEquals("16,51", edited.display(false, finnish).raw)
        assertEquals(165.1, requireNotNull(edited.edit("16,51", false).mm), 0.00001)
    }

    @Test
    fun onlyNameIsRequiredButEnteredMeasurementsMustBeValid() {
        assertFalse(MeasurementDraft(name = "  ").complete)
        val draft = MeasurementDraft(name = "  Kaisa ")
        assertEquals(CardMeasurements("Kaisa"), draft.measurements())
        val named = LengthInput(label = "Neck")
        assertFalse(draft.copy(custom = listOf(named)).complete)
        assertFalse(draft.copy(custom = listOf(LengthInput().edit("32", false))).complete)
        for (invalid in listOf("0", "-2", "1,5,5", "NaN", "200000")) {
            val invalidDraft = draft.copy(custom = listOf(named.edit(invalid, false)))
            assertFalse(invalidDraft.complete)
            assertFalse(invalidDraft.canChangeUnits)
        }
        assertTrue(draft.copy(custom = listOf(named.edit("32", false))).complete)
    }
}
