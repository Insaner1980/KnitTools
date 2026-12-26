package com.finnvek.knittools.ui.screens.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideContentTest {
    @Test
    fun topicKeysRoundTripAndUnknownKeysFallBackToRoot() {
        val expected =
            "start projects continue extra pattern reader markup yarn " +
                "details time tools library widget backup settings pro faq"
        assertEquals(expected.split(" "), GuideTopic.entries.map { it.key })
        GuideTopic.entries.forEach { assertEquals(it.key, it.analyticsDetail.value) }
        GuideTopic.entries.forEach { assertEquals(it, GuideTopic.fromKey(it.key)) }
        listOf(null, "", "unknown", "CONTINUE", " continue").forEach { assertNull(GuideTopic.fromKey(it)) }
    }

    @Test
    fun allArticlesBelongToTheirOrderedTopicsAndAllCrossLinksResolve() {
        assertEquals(
            listOf(8, 14, 9, 10, 15, 11, 15, 15, 8, 9, 9, 5, 3, 4, 8, 7, 5),
            GuideTopic.entries.map { it.items.size },
        )
        val items = GuideTopic.entries.flatMap { it.items }
        assertEquals(155, items.size)
        assertEquals(items.size, items.map { it.title }.distinct().size)
        assertEquals(items.size, items.map { it.steps }.distinct().size)
        assertEquals(items.size, items.map { it.result }.distinct().size)
        assertEquals(items.size, GuideTopic.byId.size)
        assertEquals(18, guideQuestions.size + GuideTopic.FAQ.items.size)
        (items.flatMap { it.related } + guideQuestions.keys).forEach {
            assertEquals(it, GuideTopic.byId.getValue(it).id)
        }
    }

    @Test
    fun bundledActionsCoverEverySupportedDestination() {
        val actions = GuideTopic.entries.flatMap { topic -> topic.items.mapNotNull { it.action } }
        assertEquals(GuideAction.entries.toSet(), actions.toSet())
    }
}
