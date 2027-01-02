package com.finnvek.knittools.data.backup

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.data.local.LinkedCounterDeltas
import com.finnvek.knittools.domain.model.YARN_CARD_IDS_MAX_CHARACTERS
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun backupCursor(rows: List<List<Any?>>): Cursor {
    var position = -1
    return mockk(relaxed = true) {
        every { moveToFirst() } answers {
            position = 0
            rows.isNotEmpty()
        }
        every { moveToNext() } answers { ++position < rows.size }
        every { getLong(any()) } answers { (rows[position][firstArg<Int>()] as Number).toLong() }
        every { getInt(any()) } answers { (rows[position][firstArg<Int>()] as Number).toInt() }
        every { getDouble(any()) } answers { (rows[position][firstArg<Int>()] as Number).toDouble() }
        every { getString(any()) } answers { rows[position][firstArg<Int>()] as String }
        every { getType(any()) } answers {
            when (rows[position][firstArg<Int>()]) {
                null -> Cursor.FIELD_TYPE_NULL
                is Long, is Int -> Cursor.FIELD_TYPE_INTEGER
                is Double -> Cursor.FIELD_TYPE_FLOAT
                is String -> Cursor.FIELD_TYPE_STRING
                else -> Cursor.FIELD_TYPE_BLOB
            }
        }
    }
}

class BackupIdentityMapTest {
    @Test fun photoHistoryPreservesLegacyAndRebasesSurvivingEntriesAfterUndo() {
        val base = 1L shl 40
        val identities = BackupIdentityMap(database(), database(), minimumId = base)
        for ((old, expected) in listOf(null to null, 0L to 0L, 1L to base + 1, 3L to base + 2)) {
            val row = mutableMapOf<String, JsonElement>("historyIdAtCapture" to JsonPrimitive(old))
            identities.apply("progress_photos", row)
            assertEquals(JsonPrimitive(expected), row["historyIdAtCapture"])
        }
        val invalid = mutableMapOf<String, JsonElement>("historyIdAtCapture" to JsonPrimitive(-1))
        assertThrows(BackupException::class.java) { identities.apply("progress_photos", invalid) }
    }

    @Test fun linkedUndoDeltasRemapCounterIdsAndDropDeletedCounters() {
        val identities = BackupIdentityMap(database(), database())
        for ((photoId, expectedId) in listOf(null to null, 2L to 52L, 999L to null)) {
            val deltas = LinkedCounterDeltas.encode(mapOf(1L to -2, 999L to 3), photoId)
            val row =
                mutableMapOf<String, JsonElement>(
                    "linkedCounterDeltasJson" to JsonPrimitive(deltas),
                    "sessionUndoJson" to JsonPrimitive("old-session-snapshot"),
                )

            identities.apply("counter_history", row)
            assertEquals(JsonNull, row["sessionUndoJson"])
            val restored = row.getValue("linkedCounterDeltasJson").jsonPrimitive.content
            assertEquals(mapOf(51L to -2), LinkedCounterDeltas.decode(restored))
            assertEquals(expectedId, LinkedCounterDeltas.decodeSnapshot(restored).photoId)
            assertEquals(false, LinkedCounterDeltas.decodeSnapshot(restored).lineTracked)
        }
    }

    @Test fun legacyLineOriginSurvivesDocumentRebasing() {
        val identities = BackupIdentityMap(database(), database())
        val legacy = """{"documentId":1,"page":2,"lineYBits":${0.5f.toBits()},"2":-3}"""
        val row = mutableMapOf<String, JsonElement>("linkedCounterDeltasJson" to JsonPrimitive(legacy))
        identities.apply("counter_history", row)
        val restored = LinkedCounterDeltas.decodeSnapshot(row.getValue("linkedCounterDeltasJson").jsonPrimitive.content)
        assertEquals(LinkedCounterDeltas.ReadingLineUndo(51L, 2, 0.5f, 2, null), restored.line)
        assertEquals(mapOf(52L to -3), restored.deltas)
        assertEquals(true, restored.lineTracked)
    }

    @Test fun readingLineOriginOfDeletedDocumentStaysMarkedAsTracked() {
        val identities = BackupIdentityMap(database(), database())
        val line = LinkedCounterDeltas.ReadingLineUndo(999L, 0, 0.5f, 1, 0.18f)
        val deltas = LinkedCounterDeltas.encode(emptyMap(), line = line)
        assertEquals(LinkedCounterDeltas.Snapshot(emptyMap(), null, line), LinkedCounterDeltas.decodeSnapshot(deltas))
        val row = mutableMapOf<String, JsonElement>("linkedCounterDeltasJson" to JsonPrimitive(deltas))

        identities.apply("counter_history", row)
        val restored = LinkedCounterDeltas.decodeSnapshot(row.getValue("linkedCounterDeltasJson").jsonPrimitive.content)
        assertEquals(null, restored.line)
        assertEquals(true, restored.lineTracked)
    }

    private fun database(maximum: Long = 40): SupportSQLiteDatabase =
        mockk(relaxed = true) {
            every { query(any<String>()) } answers {
                val query = firstArg<String>()
                when {
                    query.startsWith("SELECT COALESCE") -> {
                        backupCursor(listOf(listOf(maximum)))
                    }

                    query.startsWith("SELECT id") -> {
                        backupCursor(listOf(listOf(1L), listOf(2L)))
                    }

                    else -> {
                        backupCursor(
                            listOf(
                                listOf("""{"extraCounterId":7}"""),
                                listOf("""{"extraCounterId":7}"""),
                                listOf("{}"),
                                listOf("""{"extraCounterId":null}"""),
                            ),
                        )
                    }
                }
            }
            every { query(any<String>(), any<Array<Any?>>()) } answers { backupCursor(listOf(listOf(50L))) }
        }

    @Test fun editableRowsGetUsableRevisionsWithoutChangingOrdinaryTimestamps() {
        val identities = BackupIdentityMap(database(), database())
        for (table in listOf("saved_patterns", "pattern_annotations", "project_yarn_usage")) {
            for (timestamp in listOf(42L, Long.MAX_VALUE - 1, Long.MAX_VALUE)) {
                val row =
                    mutableMapOf<String, JsonElement>(
                        "id" to JsonPrimitive(1),
                        "updatedAt" to JsonPrimitive(timestamp),
                    )
                identities.apply(table, row)
                val restored =
                    row
                        .getValue("updatedAt")
                        .jsonPrimitive.content
                        .toLong()
                if (timestamp == 42L) assertEquals(timestamp, restored)
                assertTrue(restored in 1..System.currentTimeMillis())
            }
        }
    }

    @Test fun remapsIdentitiesLinksAndRetainedChartCounterIdsAboveDestinationSequence() {
        val source = database()
        val destination = database()
        val identities = BackupIdentityMap(source, destination)
        val row =
            mutableMapOf<String, JsonElement>(
                "id" to JsonPrimitive(1),
                "projectId" to JsonPrimitive(2),
                "linkedProjectId" to JsonPrimitive(999),
                "linkedPatternId" to JsonNull,
                "savedPatternId" to JsonPrimitive(1),
                "savedYarnCardId" to JsonPrimitive(2),
                "yarnCardId" to JsonPrimitive(1),
                "projectYarnNoteId" to JsonPrimitive(2),
                "layerId" to JsonPrimitive(1),
                "folderId" to JsonPrimitive(2),
                "yarnCardIds" to
                    JsonPrimitive(" 1,invalid,2,1,9223372036854775808,-1,0,999 "),
                "documentKey" to JsonPrimitive("saved:1:v1"),
                "kind" to JsonPrimitive("CHART_TRACKER"),
                "payloadJson" to JsonPrimitive("""{"extraCounterId":7}"""),
            )
        identities.apply("pattern_annotations", row)
        assertEquals(JsonPrimitive(51), row["id"])
        assertEquals(JsonPrimitive(52), row["projectId"])
        assertEquals(JsonNull, row["linkedProjectId"])
        assertEquals(JsonNull, row["linkedPatternId"])
        assertEquals(JsonPrimitive("51,52"), row["yarnCardIds"])
        assertEquals(JsonPrimitive("saved:51:v1"), row["documentKey"])
        assertEquals(
            JsonPrimitive(53),
            BackupFormat.json
                .parseToJsonElement(
                    row.getValue("payloadJson").jsonPrimitive.content,
                ).jsonObject["extraCounterId"],
        )
        identities.reserveIds(destination)
        verify {
            destination.execSQL(
                "UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = ?",
                arrayOf<Any>(53L, "project_counters"),
            )
        }
    }

    @Test fun oversizedYarnCardIdsAreRejectedBeforeIdentityRemapping() {
        val identities = BackupIdentityMap(database(), database())
        val oversized = "x".repeat(YARN_CARD_IDS_MAX_CHARACTERS + 1)
        val row =
            mutableMapOf<String, JsonElement>(
                "id" to JsonPrimitive(1),
                "yarnCardIds" to JsonPrimitive(oversized),
            )

        val failure =
            assertThrows(BackupException::class.java) {
                identities.apply("counter_projects", row)
            }

        assertEquals(BackupError.VALIDATION, failure.error)
        assertEquals(JsonPrimitive(1), row["id"])
        assertEquals(JsonPrimitive(oversized), row["yarnCardIds"])
    }

    @Test fun nullYarnCardIdsRemainNullForRequiredColumnValidation() {
        val identities = BackupIdentityMap(database(), database())
        val row = mutableMapOf<String, JsonElement>("yarnCardIds" to JsonNull)

        identities.apply("counter_projects", row)

        assertEquals(JsonNull, row["yarnCardIds"])
    }

    @Test fun documentKeysRemainConsistentWhileOrphanKeysCannotCollideWithLiveKeys() {
        val identities = BackupIdentityMap(database(), database())
        for ((key, expected) in listOf("legacy-project:2" to "legacy-project:52", "content:abc" to "content:abc")) {
            val row = mutableMapOf<String, JsonElement>("documentKey" to JsonPrimitive(key))
            identities.apply("project_documents", row)
            assertEquals(JsonPrimitive(expected), row["documentKey"])
        }
        val restoredKeys = mutableSetOf<String>()
        for (key in listOf(
            "saved:999:v1",
            "legacy-project:999",
            "saved:9223372036854775808:v1",
            "legacy-project:9223372036854775808",
        )) {
            val first = mutableMapOf<String, JsonElement>("documentKey" to JsonPrimitive(key))
            val second = first.toMutableMap()
            identities.apply("pattern_bookmarks", first)
            identities.apply("pattern_annotation_layers", second)
            assertEquals(first, second)
            val restored = first.getValue("documentKey").jsonPrimitive.content
            assertTrue(restored.startsWith("restored-key:"))
            assertTrue(restoredKeys.add(restored))
        }
    }

    @Test fun activeSessionsLoseTrustedAnchorsAndReceiveFreshTokens() {
        val identities = BackupIdentityMap(database(), database())
        val row = mutableMapOf<String, JsonElement>("id" to JsonPrimitive(1), "sessionToken" to JsonPrimitive("old"))
        identities.apply("active_sessions", row)
        assertEquals(JsonPrimitive(1), row["id"])
        assertEquals(JsonNull, row["bootCount"])
        assertEquals(JsonPrimitive("BOOT_IDENTITY_UNAVAILABLE"), row["recoveryReason"])
        assertEquals(JsonNull, row["recoverySuggestedDurationSeconds"])
        assertEquals(JsonPrimitive(0), row["recoveryPromptShown"])
        val sessionToken = requireNotNull(row.getValue("sessionToken").jsonPrimitive.contentOrNull)
        assertTrue(sessionToken.isNotBlank())
        assertNotEquals("old", sessionToken)
        assertNotEquals(JsonPrimitive(sessionToken), row["recoveryIntervalToken"])
    }

    @Test fun missingRequiredReferencesAndOverflowAreRejected() {
        val identities = BackupIdentityMap(database(), database())
        assertThrows(BackupException::class.java) {
            identities.apply("sessions", mutableMapOf("projectId" to JsonPrimitive(999)))
        }
        assertThrows(BackupException::class.java) { BackupIdentityMap(database(), database(Long.MAX_VALUE)) }
        for (payload in listOf("{}", """{"extraCounterId":null}""")) {
            val row =
                mutableMapOf<String, JsonElement>(
                    "kind" to JsonPrimitive("CHART_TRACKER"),
                    "payloadJson" to JsonPrimitive(payload),
                )
            identities.apply("pattern_annotations", row)
            assertEquals(JsonPrimitive(payload), row["payloadJson"])
        }
        assertThrows(BackupException::class.java) {
            identities.apply(
                "pattern_annotations",
                mutableMapOf(
                    "kind" to JsonPrimitive("CHART_TRACKER"),
                    "payloadJson" to JsonPrimitive("""{"extraCounterId":999}"""),
                ),
            )
        }
    }

    @Test fun directConstructionEnforcesPerTableAndAggregateIdentityBudgets() {
        val source = database()
        val destination = database()
        assertThrows(BackupException::class.java) {
            BackupIdentityMap(
                source,
                destination,
                BackupLimits(maxIdentitiesPerTable = 1, maxTotalIdentities = 100),
            )
        }
        BackupIdentityMap(
            source,
            destination,
            BackupLimits(maxIdentitiesPerTable = 3, maxTotalIdentities = 35),
        )
        assertThrows(BackupException::class.java) {
            BackupIdentityMap(
                source,
                destination,
                BackupLimits(maxIdentitiesPerTable = 3, maxTotalIdentities = 34),
            )
        }
    }
}
