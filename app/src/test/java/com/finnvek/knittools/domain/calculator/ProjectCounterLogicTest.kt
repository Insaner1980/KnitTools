package com.finnvek.knittools.domain.calculator

import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectCounterLogicTest {
    private fun counter(
        count: Int = 0,
        stepSize: Int = 1,
        repeatAt: Int? = null,
        counterType: ProjectCounterType = ProjectCounterType.COUNT_UP,
        shapeEveryN: Int? = null,
        linkedToMainCounter: Boolean = false,
    ) = ProjectCounter(
        id = 1,
        projectId = 1,
        name = "Test",
        count = count,
        stepSize = stepSize,
        repeatAt = repeatAt,
        counterType = counterType,
        shapeEveryN = shapeEveryN,
        linkedToMainCounter = linkedToMainCounter,
    )

    @Test
    fun `increment adds step size`() {
        val result = ProjectCounterLogic.increment(counter(count = 5, stepSize = 1))
        assertEquals(6, result.count)
    }

    @Test
    fun `increment with step size 3`() {
        val result = ProjectCounterLogic.increment(counter(count = 5, stepSize = 3))
        assertEquals(8, result.count)
    }

    @Test
    fun `decrement subtracts step size`() {
        val result = ProjectCounterLogic.decrement(counter(count = 5, stepSize = 1))
        assertEquals(4, result.count)
    }

    @Test
    fun `decrement at 0 stays at 0`() {
        val result = ProjectCounterLogic.decrement(counter(count = 0))
        assertEquals(0, result.count)
    }

    @Test
    fun `decrement does not go negative`() {
        val result = ProjectCounterLogic.decrement(counter(count = 1, stepSize = 3))
        assertEquals(0, result.count)
    }

    @Test
    fun `repeat cycling retains the completed final row`() {
        val result =
            ProjectCounterLogic.increment(
                counter(count = 7, stepSize = 1, repeatAt = 8, counterType = ProjectCounterType.REPEATING),
            )
        assertEquals(8, result.count)
        assertEquals(CounterValueDisplay.Cycle(8, 8), CounterValueFormatter.forExtraCounter(result))
        assertEquals(1, ProjectCounterLogic.increment(result).count)
    }

    @Test
    fun `repeat cycling at exact boundary`() {
        val result =
            ProjectCounterLogic.increment(
                counter(count = 6, stepSize = 2, repeatAt = 8, counterType = ProjectCounterType.REPEATING),
            )
        assertEquals(8, result.count)
    }

    @Test
    fun `repeat cycling preserves overflow when step skips boundary`() {
        val result =
            ProjectCounterLogic.increment(
                counter(count = 7, stepSize = 2, repeatAt = 8, counterType = ProjectCounterType.REPEATING),
            )
        assertEquals(1, result.count)
    }

    @Test
    fun `no repeat cycling when below repeatAt`() {
        val result = ProjectCounterLogic.increment(counter(count = 5, stepSize = 1, repeatAt = 8))
        assertEquals(6, result.count)
    }

    @Test
    fun `no repeat cycling when repeatAt is null`() {
        val result = ProjectCounterLogic.increment(counter(count = 100, stepSize = 1, repeatAt = null))
        assertEquals(101, result.count)
    }

    @Test
    fun `shaping increment tracks total count without interval reset`() {
        val result =
            ProjectCounterLogic.increment(
                counter(
                    count = 4,
                    stepSize = 1,
                    counterType = ProjectCounterType.SHAPING,
                    shapeEveryN = 4,
                ),
            )

        assertEquals(5, result.count)
    }

    @Test
    fun `main-counter link rule clears repeat-section link state`() {
        val result =
            ProjectCounterLogic.enforceMainCounterLinkRules(
                counter(
                    counterType = ProjectCounterType.REPEAT_SECTION,
                    linkedToMainCounter = true,
                ),
            )

        assertFalse(result.linkedToMainCounter)
    }

    @Test
    fun `main-counter link rule preserves supported linked counters`() {
        val result =
            ProjectCounterLogic.enforceMainCounterLinkRules(
                counter(linkedToMainCounter = true),
            )

        assertTrue(result.linkedToMainCounter)
    }

    @Test
    fun `count-up arithmetic is bounded and normalizes invalid step`() {
        assertEquals(Int.MAX_VALUE, ProjectCounterLogic.increment(counter(count = Int.MAX_VALUE, stepSize = 2)).count)
        assertEquals(6, ProjectCounterLogic.increment(counter(count = 5, stepSize = 0)).count)
        assertEquals(0, ProjectCounterLogic.decrement(counter(count = 0, stepSize = Int.MAX_VALUE)).count)
    }

    @Test
    fun `repeating arithmetic preserves overflow without integer wrap`() {
        val result =
            ProjectCounterLogic.increment(
                counter(
                    count = Int.MAX_VALUE - 1,
                    stepSize = Int.MAX_VALUE,
                    repeatAt = 10,
                    counterType = ProjectCounterType.REPEATING,
                ),
            )

        assertEquals(3, result.count)
    }

    @Test
    fun `count-up ignores stale repeating metadata`() {
        val result = ProjectCounterLogic.increment(counter(count = 8, stepSize = 1, repeatAt = 8))

        assertEquals(9, result.count)
    }

    @Test
    fun `persistence validation clears fields unrelated to counter type`() {
        val result =
            ProjectCounterLogic.validatedForPersistence(
                counter(repeatAt = 4).copy(
                    name = "  Sleeve  ",
                    startingStitches = 20,
                    stitchChange = -2,
                    shapeEveryN = 4,
                ),
            )

        assertEquals("Sleeve", requireNotNull(result).name)
        assertEquals(null, result.repeatAt)
        assertEquals(null, result.startingStitches)
        assertEquals(null, result.stitchChange)
        assertEquals(null, result.shapeEveryN)
    }

    @Test
    fun `persistence validation does not retain half of a surrogate pair`() {
        val name = "x".repeat(ProjectCounterLogic.MAX_NAME_LENGTH - 1) + "🧶"

        val result = ProjectCounterLogic.validatedForPersistence(counter().copy(name = name))

        assertEquals("x".repeat(ProjectCounterLogic.MAX_NAME_LENGTH - 1), requireNotNull(result).name)
    }
}
