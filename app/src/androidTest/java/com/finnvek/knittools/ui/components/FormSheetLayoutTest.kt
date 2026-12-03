package com.finnvek.knittools.ui.components

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FormSheetLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun confirmStaysTappableWhileLongFormScrolls() {
        var confirmations = 0
        compose.setContent {
            KnitToolsTheme {
                FormSheet(
                    title = "Yarn",
                    confirm = FormSheetConfirm("Save yarn", { confirmations++ }),
                    onDismiss = {},
                ) {
                    repeat(40) { Text("Field $it") }
                }
            }
        }

        val confirm = compose.onNodeWithText("Save yarn")
        confirm.assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText("Field 39").performScrollTo().assertIsDisplayed()
        confirm.assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(2, confirmations) }
    }
}
