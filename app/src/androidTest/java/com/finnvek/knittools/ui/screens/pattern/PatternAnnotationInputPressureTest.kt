package com.finnvek.knittools.ui.screens.pattern

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.domain.calculator.PatternPageCoordinateTransform
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PatternAnnotationInputPressureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun stylusPressureIsNormalizedForHighlighterAndPreservedForPenAcrossToolSwitches() {
        val tool = mutableStateOf(PatternAnnotationTool.PEN)
        val points = mutableListOf<NormalizedPatternPoint>()
        var commits = 0
        showInput(
            tool,
            PatternAnnotationInputActions(
                onBeginStroke = { point, _ -> points += point },
                onAppendStrokePoint = { points += it },
                onCommitStroke = { commits++ },
                onCancelStroke = {},
                onEraseStroke = {},
                onSelectAnnotation = {},
            ),
        )
        for (next in listOf(PatternAnnotationTool.PEN, PatternAnnotationTool.HIGHLIGHTER, PatternAnnotationTool.PEN)) {
            composeRule.runOnIdle {
                tool.value = next
                points.clear()
            }
            val bounds = composeRule.onNodeWithTag("input").fetchSemanticsNode().boundsInRoot
            val downTime = SystemClock.uptimeMillis()
            val properties =
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_STYLUS
                }
            val actions = listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)
            actions.forEachIndexed { index, action ->
                val coordinates =
                    MotionEvent.PointerCoords().apply {
                        x = bounds.left + bounds.width * (0.2f + index * 0.2f)
                        y = bounds.center.y
                        pressure = if (index == 0) 0.2f else 0.9f
                        size = 1f
                    }
                dispatchPointers(downTime, index, action, arrayOf(properties), arrayOf(coordinates))
            }
            composeRule.runOnIdle {
                assertTrue("No stroke points for $next", points.size >= 2)
                assertEquals(if (next == PatternAnnotationTool.PEN) 0.2f else 1f, points.first().pressure, 0.001f)
                assertEquals(if (next == PatternAnnotationTool.PEN) 0.9f else 1f, points.last().pressure, 0.001f)
            }
        }
        composeRule.runOnIdle { assertEquals(3, commits) }
    }

    @Test
    fun activeStylusCommitsWhenLiftedEvenWhileFingerRemainsPressed() {
        val callbacks = mutableListOf<String>()
        showInput(
            mutableStateOf(PatternAnnotationTool.PEN),
            PatternAnnotationInputActions(
                onBeginStroke = { _, _ -> callbacks += "begin" },
                onAppendStrokePoint = {},
                onCommitStroke = { callbacks += "commit" },
                onCancelStroke = { callbacks += "cancel" },
                onEraseStroke = {},
                onSelectAnnotation = {},
            ),
        )
        val bounds = composeRule.onNodeWithTag("input").fetchSemanticsNode().boundsInRoot
        val stylus =
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_STYLUS
            }
        val finger =
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        val penPoint =
            MotionEvent.PointerCoords().apply {
                x = bounds.left + bounds.width * 0.25f
                y = bounds.center.y
                pressure = 0.5f
            }
        val fingerPoint =
            MotionEvent.PointerCoords().apply {
                x = bounds.left + bounds.width * 0.75f
                y = bounds.center.y
                pressure = 1f
            }
        val both = arrayOf(stylus, finger)
        val points = arrayOf(penPoint, fingerPoint)
        val start = SystemClock.uptimeMillis()
        dispatchPointers(start, 0, MotionEvent.ACTION_DOWN, arrayOf(stylus), arrayOf(penPoint))
        val fingerDown = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        dispatchPointers(start, 1, fingerDown, both, points)
        penPoint.x = bounds.center.x
        dispatchPointers(start, 2, MotionEvent.ACTION_MOVE, both, points)
        composeRule.runOnIdle { assertEquals(listOf("begin"), callbacks) }
        dispatchPointers(start, 3, MotionEvent.ACTION_POINTER_UP, both, points)
        composeRule.runOnIdle { assertEquals(listOf("begin", "commit"), callbacks) }
        dispatchPointers(start, 4, MotionEvent.ACTION_MOVE, arrayOf(finger), arrayOf(fingerPoint))
        dispatchPointers(start, 5, MotionEvent.ACTION_UP, arrayOf(finger), arrayOf(fingerPoint))
        composeRule.runOnIdle { assertEquals(listOf("begin", "commit"), callbacks) }
    }

    private fun showInput(
        tool: State<PatternAnnotationTool>,
        actions: PatternAnnotationInputActions,
    ) {
        composeRule.setContent {
            val pageSize = 200.dp
            val pagePixels = with(LocalDensity.current) { pageSize.toPx() }
            PatternAnnotationInputOverlay(
                activeTool = tool.value,
                coordinateTransform = PatternPageCoordinateTransform(0f, 0f, pagePixels, pagePixels, scale = 1f),
                viewportScale = 1f,
                pressureEnabled = tool.value == PatternAnnotationTool.PEN,
                actions = actions,
                modifier = Modifier.size(pageSize).testTag("input"),
            )
        }
    }

    private fun dispatchPointers(
        downTime: Long,
        index: Int,
        action: Int,
        properties: Array<MotionEvent.PointerProperties>,
        coordinates: Array<MotionEvent.PointerCoords>,
    ) {
        composeRule.runOnUiThread {
            val event =
                MotionEvent.obtain(
                    downTime,
                    downTime + index * 20L,
                    action,
                    properties.size,
                    properties,
                    coordinates,
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    InputDevice.SOURCE_STYLUS,
                    0,
                )
            try {
                composeRule.activity.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }
}
