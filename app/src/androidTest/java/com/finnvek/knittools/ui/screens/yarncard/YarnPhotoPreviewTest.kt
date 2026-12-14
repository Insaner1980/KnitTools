package com.finnvek.knittools.ui.screens.yarncard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.net.toUri
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.pinchZoomIn
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class YarnPhotoPreviewTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dark = InstrumentationRegistry.getArguments().getString("photoDark", "false").toBoolean()
    private val dialog get() = compose.onNode(isDialog())
    private val viewport get() = compose.onNodeWithTag("photo-viewport")
    private val open get() = compose.onNodeWithContentDescription(label(R.string.open_yarn_photo))
    private val close get() = compose.onNodeWithContentDescription(label(R.string.close_yarn_photo))
    private val change get() = compose.onNodeWithText(label(R.string.change_yarn_photo))

    @Test
    fun emptyPhotoOffersOnlyAdd() {
        var picks = 0
        showPhoto("") { picks++ }
        open.assertDoesNotExist()
        change.assertDoesNotExist()
        compose.onNodeWithText(label(R.string.add_yarn_photo)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, picks) }
        dialog.assertDoesNotExist()
    }

    @Test
    fun photoTapPreviewsAndOnlyChangeLaunchesPicker() =
        withPhoto { photo ->
            var picks = 0
            showPhoto(photo.toUri().toString()) { picks++ }

            open.assertIsDisplayed().performClick()
            dialog.assertIsDisplayed()
            viewport.assertIsDisplayed()
            compose.onNodeWithContentDescription(label(R.string.share_photo)).assertDoesNotExist()
            compose.onNodeWithContentDescription(label(R.string.delete_photo)).assertDoesNotExist()
            compose.runOnIdle { assertEquals(0, picks) }

            close.performClick()
            dialog.assertDoesNotExist()
            change.assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(1, picks) }
            dialog.assertDoesNotExist()
        }

    @Test
    fun backClosesPreviewWithoutPicking() =
        withPhoto { photo ->
            var picks = 0
            showPhoto(photo.toUri().toString()) { picks++ }
            open.performClick()
            viewport.assertIsDisplayed()
            pressBack()
            dialog.assertDoesNotExist()
            change.assertIsDisplayed()
            compose.runOnIdle { assertEquals(0, picks) }
        }

    @Test
    fun changingCardOrPhotoClosesOldPreview() =
        withPhoto { photo ->
            withPhoto { replacement ->
                val uri = photo.toUri().toString()
                var cardId by mutableStateOf<Long?>(31L)
                var currentUri by mutableStateOf(uri)
                compose.setContent {
                    KnitToolsTheme { Column { YarnPhoto(cardId, currentUri) { error("Picker opened") } } }
                }
                for (
                (nextCardId, nextUri) in
                listOf(31L to replacement.toUri().toString(), 32L to uri, 31L to "", null to uri)
                ) {
                    compose.runOnIdle {
                        cardId = 31L
                        currentUri = uri
                    }
                    open.performClick()
                    viewport.assertIsDisplayed()
                    compose.runOnIdle {
                        cardId = nextCardId
                        currentUri = nextUri
                    }
                    dialog.assertDoesNotExist()
                }
            }
        }

    @Test
    fun unreadablePhotoCanBeClosedAndReplaced() =
        withPhoto { photo ->
            val uri = photo.toUri().toString()
            check(photo.delete())
            var picks = 0
            showPhoto(uri) { picks++ }

            open.performClick()
            val message = label(R.string.yarn_photo_unavailable)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(message)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(message).assertIsDisplayed()
            viewport.assertDoesNotExist()
            captureClosedTestingEvidence("03-yarn-photo-unavailable")
            close.assertIsDisplayed().performClick()
            change.performClick()
            compose.runOnIdle { assertEquals(1, picks) }
            dialog.assertDoesNotExist()
        }

    @Test
    fun fittedPhotoShowsAllEdgesAndReopensWithoutThePreviousPanOrZoom() =
        withPhoto { photo ->
            showPhoto(photo.toUri().toString()) { error("Picker opened") }
            open.performClick()
            waitForFittedPhoto()
            captureClosedTestingEvidence("03-yarn-photo-fit")

            viewport.pinchZoomIn()
            assertNotEquals(fixtureEdges, edgeColors())
            val zoomed = sampleFrame()
            viewport.performTouchInput {
                down(center)
                moveTo(center + Offset(70f, 0f))
                up()
            }
            assertNotEquals(zoomed, sampleFrame())
            close.assertIsDisplayed()
            captureClosedTestingEvidence("03-yarn-photo-zoom")

            close.performClick()
            open.performClick()
            waitForFittedPhoto()
            close.performClick()
        }

    @Test
    fun restoringTheSameCardKeepsTheOpenPreviewAndCurrentPhoto() =
        withPhoto { photo ->
            val restoration = StateRestorationTester(compose)
            restoration.setContent {
                KnitToolsTheme {
                    Column { YarnPhoto(31L, photo.toUri().toString()) { error("Picker opened") } }
                }
            }
            open.performClick()
            waitForFittedPhoto()
            restoration.emulateSavedInstanceStateRestore()
            dialog.assertIsDisplayed()
            waitForFittedPhoto()
            close.performClick()
        }

    private fun showPhoto(
        uri: String,
        onPickPhoto: () -> Unit,
    ) {
        compose.setContent {
            KnitToolsTheme(isDarkTheme = dark) {
                Column { YarnPhoto(31L, uri, onPickPhoto) }
            }
        }
    }

    private fun label(id: Int) = context.getString(id)

    private fun waitForFittedPhoto() {
        compose.waitUntil(10_000) { edgeColors() == fixtureEdges }
    }

    private fun edgeColors(): List<Color> {
        val image = viewport.captureToImage()
        val pixels = image.toPixelMap()
        val scale = minOf(image.width / 600f, image.height / 400f)
        val width = scale * 600f
        val height = scale * 400f
        val left = (image.width - width) / 2f
        val top = (image.height - height) / 2f
        return listOf(
            pixels[(left + width * 0.06f).toInt(), image.height / 2],
            pixels[(left + width * 0.94f).toInt(), image.height / 2],
            pixels[image.width / 2, (top + height * 0.06f).toInt()],
            pixels[image.width / 2, (top + height * 0.94f).toInt()],
        )
    }

    private fun sampleFrame(): List<Color> {
        val image = viewport.captureToImage()
        val pixels = image.toPixelMap()
        return (1..9).flatMap { x -> (1..9).map { y -> pixels[image.width * x / 10, image.height * y / 10] } }
    }

    private fun withPhoto(test: (File) -> Unit) {
        val file = File.createTempFile("yarn-preview-", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                val paint = Paint()
                canvas.drawColor(android.graphics.Color.WHITE)
                paint.color = android.graphics.Color.RED
                canvas.drawRect(0f, 0f, 80f, 400f, paint)
                paint.color = android.graphics.Color.GREEN
                canvas.drawRect(520f, 0f, 600f, 400f, paint)
                paint.color = android.graphics.Color.BLUE
                canvas.drawRect(80f, 0f, 520f, 60f, paint)
                paint.color = android.graphics.Color.YELLOW
                canvas.drawRect(80f, 340f, 520f, 400f, paint)
                paint.color = android.graphics.Color.BLACK
                canvas.drawRect(300f, 180f, 390f, 260f, paint)
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            test(file)
        } finally {
            file.delete()
        }
    }

    private companion object {
        val fixtureEdges = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow)
    }
}
