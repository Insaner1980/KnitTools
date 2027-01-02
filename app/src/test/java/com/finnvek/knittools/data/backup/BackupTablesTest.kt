package com.finnvek.knittools.data.backup

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import com.finnvek.knittools.data.local.KNITTOOLS_DATABASE_VERSION
import com.finnvek.knittools.data.local.MAX_COMPLETED_SESSIONS
import com.finnvek.knittools.domain.model.YARN_CARD_IDS_MAX_CHARACTERS
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupTablesTest {
    @Test fun restoredPatternsKeepTheirMetadataAndOnlyTrustedThumbnails() {
        val directory = temporary.newFolder()
        val file = File(directory, "tables/saved_patterns.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        val allowed = "https://images4-f.ravelrycache.com/pattern.png"
        val urls = listOf("https://printer.local/preview", allowed, null)
        file.bufferedWriter().use { output ->
            output.appendLine("""["name","thumbnailUrl"]""")
            urls.forEachIndexed { index, url ->
                output.appendLine(JsonArray(listOf(JsonPrimitive("Pattern $index"), JsonPrimitive(url))).toString())
            }
        }
        val restored = mutableMapOf<String, JsonElement>()
        BackupTables.read(directory, "saved_patterns", listOf("name", "thumbnailUrl")) { row ->
            restored[row.getValue("name").jsonPrimitive.content] = row.getValue("thumbnailUrl")
        }
        val expected = mapOf("Pattern 0" to JsonNull, "Pattern 1" to JsonPrimitive(allowed), "Pattern 2" to JsonNull)
        assertEquals(expected, restored)
    }

    @Test fun schema27HistoryHeaderDefaultsOnlyTheNewSessionSnapshot() {
        val directory = schema27HistoryFixture()
        val restored = readCounterHistory(directory, schemaVersion = 27)
        assertEquals(JsonPrimitive("{}"), restored["linkedCounterDeltasJson"])
        assertEquals(JsonNull, restored["sessionUndoJson"])
    }

    @Test fun malformedSessionUndoSnapshotIsRejectedBeforeImport() {
        val directory = temporary.newFolder()
        val file = counterHistoryFile(directory)
        for (value in listOf("not-json", "{}")) {
            file.writeText("[\"sessionUndoJson\"]\n${JsonArray(listOf(JsonPrimitive(value)))}\n")
            assertThrows(BackupException::class.java) {
                BackupTables.read(directory, "counter_history", listOf("sessionUndoJson")) {}
            }
        }
    }

    @Test fun legacyHistoryHeadersRemainReadableWithoutInventingLinkedDeltas() {
        val directory = temporary.newFolder()
        val file = counterHistoryFile(directory)
        file.writeText("[\"id\",\"projectId\"]\n[1,7]\n")
        for (schemaVersion in listOf(25, 26)) {
            val restored = readCounterHistory(directory, schemaVersion)
            assertEquals(JsonNull, restored["linkedCounterDeltasJson"])
            assertEquals(JsonNull, restored["sessionUndoJson"])
            assertEquals(JsonPrimitive(7), restored["projectId"])
        }
        assertThrows(BackupException::class.java) { readCounterHistory(directory, schemaVersion = 27) }
    }

    @Test fun currentHistoryHeaderMustIncludeBothSnapshotColumns() {
        val directory = schema27HistoryFixture()
        assertThrows(BackupException::class.java) { readCounterHistory(directory) }
    }

    @Test fun oldCounterBackupsDoNotInventNamesTargetsOrUnits() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/project_counters.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        file.writeText("[\"id\",\"count\"]\n[7,36]\n")
        val columns = listOf("id", "count", "target", "unitType", "customUnit")
        for (version in 25..34) {
            BackupTables.read(folder, "project_counters", columns, schemaVersion = version) {
                assertEquals(JsonPrimitive(36), it["count"])
                assertEquals(JsonNull, it["target"])
                assertEquals(JsonNull, it["unitType"])
                assertEquals(JsonNull, it["customUnit"])
            }
        }
        assertThrows(BackupException::class.java) {
            BackupTables.read(folder, "project_counters", columns) { error("Missing column accepted") }
        }
    }

    @Test fun projectLayoutsBeforeSchema32RestoreAnEmptyNextStep() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/counter_projects.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        file.writeText("[\"id\",\"name\"]\n[7,\"Wool\"]\n")
        val columns = listOf("id", "name", "nextStep", "mainCounterName")
        for (version in 25..31) {
            BackupTables.read(folder, "counter_projects", columns, schemaVersion = version) {
                assertEquals(JsonNull, it["nextStep"])
                assertEquals(JsonNull, it["mainCounterName"])
                assertEquals(JsonPrimitive(7), it["id"])
            }
        }
        assertThrows(BackupException::class.java) {
            BackupTables.read(folder, "counter_projects", columns) { error("Invalid header was accepted") }
        }
    }

    private fun schema27HistoryFixture(): File {
        val directory = temporary.newFolder()
        counterHistoryFile(directory).writeText("[\"id\",\"linkedCounterDeltasJson\",\"projectId\"]\n[1,\"{}\",7]\n")
        return directory
    }

    private fun counterHistoryFile(directory: File): File =
        File(directory, "tables/counter_history.jsonl").apply { requireNotNull(parentFile).mkdirs() }

    private fun readCounterHistory(
        directory: File,
        schemaVersion: Int = KNITTOOLS_DATABASE_VERSION,
    ): Map<String, JsonElement> {
        var restored: Map<String, JsonElement>? = null
        BackupTables.read(
            directory,
            "counter_history",
            listOf("id", "linkedCounterDeltasJson", "projectId", "sessionUndoJson"),
            schemaVersion = schemaVersion,
        ) {
            restored = it
        }
        return requireNotNull(restored)
    }

    @Test fun malformedLinkedUndoDeltasAreRejectedBeforeImport() {
        val directory = temporary.newFolder()
        val file = File(directory, "tables/counter_history.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        val invalid =
            listOf(
                "not-json",
                """{"0":1}""",
                """{"1":-2147483648}""",
                """{"lineTracked":0}""",
                """{"lineTracked":1,"documentId":1,"page":0,"lineYBits":${0.5f.toBits()}}""",
                """{"lineTracked":1,"documentId":1,"page":0,"lineYBits":${0.5f.toBits()},"movedPage":1}""",
            )
        for (value in invalid) {
            file.writeText("[\"linkedCounterDeltasJson\"]\n${JsonArray(listOf(JsonPrimitive(value)))}\n")
            assertThrows(BackupException::class.java) {
                BackupTables.read(directory, "counter_history", listOf("linkedCounterDeltasJson")) {}
            }
        }
    }

    @Test fun sessionTablesAcceptOldAndNativeBoundariesAndRejectTheNextRow() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/sessions.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        val names = listOf("durationSeconds", "id", "projectId", "zoneId")
        for (count in listOf(10_000L, 10_001L, MAX_COMPLETED_SESSIONS)) {
            file.bufferedWriter().use { writer ->
                writer.appendLine(JsonArray(names.map(::JsonPrimitive)).toString())
                for (id in 1L..count) writer.appendLine("[60,$id,1,\"Europe/Helsinki\"]")
            }
            var consumed = 0L
            BackupTables.read(folder, "sessions", names) { row ->
                consumed++
                assertEquals(consumed, row.getValue("id").jsonPrimitive.long)
                assertEquals(60L, row.getValue("durationSeconds").jsonPrimitive.long)
            }
            assertEquals(count, consumed)
        }
        file.appendText("[60,${MAX_COMPLETED_SESSIONS + 1},1,\"Europe/Helsinki\"]\n")
        var consumed = 0L
        val failure =
            assertThrows(BackupException::class.java) {
                BackupTables.read(folder, "sessions", names) { consumed++ }
            }
        assertEquals(MAX_COMPLETED_SESSIONS, consumed)
        assertEquals(BackupError.CORRUPT, failure.error)
    }

    @Test fun sessionReadAndExportShareTheExactBoundaryIncludingDirectReads() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/sessions.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        file.writeText("[\"id\"]\n[1]\n[2]\n")
        var consumed = 0
        BackupTables.read(folder, "sessions", listOf("id"), budget = BackupBudget(BackupLimits(maxSessionRows = 2))) {
            consumed++
        }
        assertEquals(2, consumed)
        file.appendText("[3]\n")
        consumed = 0
        assertThrows(BackupException::class.java) {
            BackupTables.read(
                folder,
                "sessions",
                listOf("id"),
                budget = BackupBudget(BackupLimits(maxSessionRows = 2)),
            ) {
                consumed++
            }
        }
        assertEquals(2, consumed)
        val db = database()
        every { db.query("SELECT * FROM `sessions`") } answers {
            backupCursor(List(3) { listOf(1L, "Wool", 2.5, null) }).also { cursor ->
                every { cursor.getColumnIndexOrThrow(any()) } answers
                    { columns.indexOfFirst { it[1] == firstArg<String>() } }
            }
        }
        assertThrows(BackupException::class.java) {
            BackupTables.export(db, folder, { _, _ -> }, BackupBudget(BackupLimits(maxSessionRows = 2))) {}
        }
    }

    @Test fun directDatabaseVerificationCannotBypassTheSessionCeiling() {
        val db = database()
        every { db.query("SELECT 1 FROM sessions LIMIT 1 OFFSET ${BackupLimits.MAX_SESSION_ROWS}") } returns
            backupCursor(listOf(listOf(1)))
        assertThrows(BackupException::class.java) { BackupTables.verify(db) }
    }

    @Test fun databaseVerificationRejectsInvalidFolderNamesAndNormalization() {
        val invalidNames =
            listOf(
                "Wool" to "different-key",
                "Wool" to "WOOL",
                " " to "",
                " Wool " to "wool",
                "Wool\n" to "wool",
                "Wool\u2028" to "wool",
                "a".repeat(51) to "a".repeat(51),
            )
        for ((name, normalizedName) in invalidNames) {
            val db = database()
            every { db.query("SELECT name, normalizedName FROM project_folders") } returns
                backupCursor(listOf(listOf(name, normalizedName)))

            assertThrows(BackupException::class.java) { BackupTables.verify(db) }
        }
    }

    @Test fun databaseVerificationAcceptsCanonicalFolderNamesWithoutChangingDisplayText() {
        val db = database()
        every { db.query("SELECT name, normalizedName FROM project_folders") } returns
            backupCursor(
                listOf(
                    listOf("Wool", "wool"),
                    listOf("A".repeat(50), "a".repeat(50)),
                    listOf("A\u0308iti", "äiti"),
                ),
            )

        BackupTables.verify(db)

        verify(exactly = 0) { db.execSQL(any<String>()) }
        verify(exactly = 0) { db.compileStatement(any()) }
    }

    @get:Rule val temporary = TemporaryFolder()
    private val statement = mockk<SupportSQLiteStatement>(relaxed = true)
    private val columns =
        listOf(
            listOf(0, "id", "INTEGER", 1),
            listOf(1, "name", "TEXT", 1),
            listOf(2, "amount", "REAL", 0),
            listOf(3, "optional", "TEXT", 0),
        )

    private fun database(): SupportSQLiteDatabase =
        mockk(relaxed = true) {
            every { version } returns KNITTOOLS_DATABASE_VERSION
            every { compileStatement(any()) } returns statement
            every { query(any<String>()) } answers {
                when {
                    firstArg<String>().startsWith("PRAGMA table_info") -> {
                        backupCursor(columns)
                    }

                    firstArg<String>() == "PRAGMA quick_check" -> {
                        backupCursor(listOf(listOf("ok")))
                    }

                    firstArg<String>() == "SELECT * FROM `pattern_annotations`" -> {
                        backupCursor(emptyList())
                    }

                    firstArg<String>().startsWith("SELECT *") -> {
                        backupCursor(listOf(listOf(1L, "Wool", 2.5, null))).also {
                            every { it.getColumnIndexOrThrow(any()) } answers
                                { columns.indexOfFirst { it[1] == firstArg<String>() } }
                        }
                    }

                    firstArg<String>().startsWith("SELECT DISTINCT") -> {
                        backupCursor(listOf(listOf("files/shared.bin")))
                    }

                    else -> {
                        backupCursor(emptyList())
                    }
                }
            }
        }

    @Test fun recoveryImportAcceptsZeroAndRebasedPhotoHistory() {
        val db = database()
        val folder = temporary.newFolder()
        BackupTables.export(db, folder, { _, _ -> }) {}
        val boundary = (1L shl 40) + 1
        every { db.query("PRAGMA table_info(`progress_photos`)") } answers {
            backupCursor(listOf(listOf(0, "historyIdAtCapture", "INTEGER", 0)))
        }
        File(folder, "tables/progress_photos.jsonl").writeText("[\"historyIdAtCapture\"]\n[0]\n[$boundary]\n[null]\n")
        BackupTables.import(db, folder)
        verifyOrder {
            statement.bindLong(1, 0L)
            statement.bindLong(1, boundary)
            statement.bindNull(1)
        }
    }

    @Test fun exportAndImportPreserveTypesNullsAndTransformations() {
        val db = database()
        val folder = temporary.newFolder()
        BackupTables.export(db, folder, { _, row -> row["name"] = JsonPrimitive("Renamed") }) {}
        assertEquals(
            "[\"amount\",\"id\",\"name\",\"optional\"]\n[2.5,1,\"Renamed\",null]\n",
            File(folder, "tables/sessions.jsonl").readText(),
        )
        BackupTables.import(db, folder)
        verify(exactly = BackupFormat.tables.size - 1) { statement.bindDouble(1, 2.5) }
        verify(exactly = BackupFormat.tables.size - 1) { statement.bindLong(2, 1) }
        verify(exactly = BackupFormat.tables.size - 1) { statement.bindString(3, "Renamed") }
        verify(exactly = BackupFormat.tables.size - 1) { statement.bindNull(4) }
        verify(exactly = BackupFormat.tables.size - 1) { statement.executeInsert() }
        assertEquals(setOf("files/shared.bin"), BackupTables.references(db))
        BackupTables.clear(db)
        verifyOrder {
            db.execSQL("DELETE FROM `project_completions`")
            db.execSQL("DELETE FROM `counter_projects`")
        }
    }

    @Test fun importPreservesFiniteFloatMetadataBoundariesAndNulls() {
        val db = database()
        val folder = temporary.newFolder()
        BackupTables.export(db, folder, { _, _ -> }) {}
        every { db.query("PRAGMA table_info(`saved_patterns`)") } answers {
            backupCursor(
                listOf(
                    listOf(0, "difficulty", "REAL", 0),
                    listOf(1, "gaugeRows", "REAL", 0),
                    listOf(2, "gaugeStitches", "REAL", 0),
                    listOf(3, "id", "INTEGER", 1),
                    listOf(4, "ravelryPatternId", "INTEGER", 0),
                ),
            )
        }
        File(folder, "tables/saved_patterns.jsonl").writeText(
            "[\"difficulty\",\"gaugeRows\",\"gaugeStitches\",\"id\",\"ravelryPatternId\"]\n" +
                "[${Float.MAX_VALUE},${Float.MIN_VALUE},${-Float.MAX_VALUE},7,${Int.MAX_VALUE}]\n" +
                "[null,null,0,8,null]\n",
        )

        BackupTables.import(db, folder)

        verify(exactly = 1) { statement.bindDouble(1, Float.MAX_VALUE.toString().toDouble()) }
        verify(exactly = 1) { statement.bindDouble(2, Float.MIN_VALUE.toString().toDouble()) }
        verify(exactly = 1) { statement.bindDouble(3, (-Float.MAX_VALUE).toString().toDouble()) }
        verify(exactly = 1) { statement.bindLong(5, Int.MAX_VALUE.toLong()) }
        verify(exactly = 1) { statement.bindNull(1) }
        verify(exactly = 1) { statement.bindNull(2) }
        verify(exactly = 1) { statement.bindNull(5) }
    }

    @Test fun malformedRowsHeadersAndUnterminatedLinesAreRejected() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/sessions.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        for (text in listOf("", "[\"wrong\"]\n", "[\"id\"]\n[1,2]\n", "[\"id\"]\n[{}]\n", "[\"id\"]\n[1]")) {
            file.writeText(text)
            assertThrows(Exception::class.java) { BackupTables.read(folder, "sessions", listOf("id")) {} }
        }
        file.writeText("[\"id\"]\n[1]\n")
        val rows = mutableListOf<Map<String, JsonElement>>()
        BackupTables.read(folder, "sessions", listOf("id")) { rows.add(it) }
        assertEquals(listOf(mapOf("id" to JsonPrimitive(1))), rows)
    }

    @Test fun jsonRowAndDecodedFieldUseUtf16WhileTableUsesUtf8Bytes() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/sessions.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        val header = """["label"]"""
        val plain = """["🧶"]"""
        val escaped = """["\ud83e\uddf6"]"""

        fun read(
            line: String,
            rowLimit: Int,
            fieldLimit: Int = 2,
            tableLimit: Long? = null,
        ): JsonElement {
            file.writeText("$header\n$line\n")
            val limits =
                BackupLimits(
                    maxRowCharacters = rowLimit,
                    maxFieldCharacters = fieldLimit,
                    maxTableBytes = tableLimit ?: file.length(),
                )
            var field: JsonElement = JsonNull
            BackupTables.read(folder, "sessions", listOf("label"), budget = BackupBudget(limits)) {
                field = it.getValue("label")
            }
            return field
        }

        assertEquals(JsonPrimitive("🧶"), read(plain, header.length))
        assertEquals(JsonPrimitive("🧶"), read(escaped, escaped.length))
        assertThrows(BackupException::class.java) { read(escaped, escaped.length - 1) }
        assertThrows(BackupException::class.java) { read(escaped, escaped.length, fieldLimit = 1) }
        assertThrows(BackupException::class.java) {
            read(plain, header.length, tableLimit = "$header\n$plain\n".length.toLong())
        }
    }

    @Test fun importRejectsInvalidColumnValuesBeforeExecutingInsert() {
        val cases =
            listOf(
                Triple("id", "INTEGER", "0"),
                Triple("projectId", "INTEGER", "-1"),
                Triple("ravelryPatternId", "INTEGER", "2147483648"),
                Triple("ravelryPatternId", "INTEGER", "9223372036854775807"),
                Triple("isPrimary", "INTEGER", "2"),
                Triple("count", "INTEGER", "2147483648"),
                Triple("count", "INTEGER", "1.5"),
                Triple("count", "INTEGER", "\"1\""),
                Triple("value", "REAL", "\"1.0\""),
                Triple("value", "REAL", "true"),
                Triple("value", "REAL", "1e999"),
                Triple("difficulty", "REAL", "1e300"),
                Triple("gaugeStitches", "REAL", "-1e300"),
                Triple("gaugeRows", "REAL", "1e300"),
                Triple("readingLineYFraction", "REAL", "1e300"),
                Triple("verticalReadingGuideXFraction", "REAL", "-1e300"),
                Triple("yFraction", "REAL", "1e300"),
                Triple("name", "TEXT", "1"),
                Triple("name", "TEXT", "null"),
                Triple("value", "BLOB", "1"),
            )
        for ((name, type, value) in cases) {
            val db = database()
            every { db.query(match<String> { it.startsWith("PRAGMA table_info") }) } answers {
                backupCursor(listOf(listOf(0, name, type, 1)))
            }
            val folder = temporary.newFolder()
            File(folder, "tables/counter_projects.jsonl").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("[\"$name\"]\n[$value]\n")
            }
            assertThrows(BackupException::class.java) { BackupTables.import(db, folder) }
            verify(exactly = 0) { statement.executeInsert() }
        }
    }

    @Test fun yarnCardIdsPreflightRejectsOversizedValueBeforeDatabaseMutation() {
        val folder = temporary.newFolder()
        val oversized = "x".repeat(YARN_CARD_IDS_MAX_CHARACTERS + 1)
        File(folder, "tables/counter_projects.jsonl").apply {
            requireNotNull(parentFile).mkdirs()
            writeText("[\"yarnCardIds\"]\n${JsonArray(listOf(JsonPrimitive(oversized)))}\n")
        }

        val failure =
            assertThrows(BackupException::class.java) {
                BackupTables.preflightYarnCardIds(folder, listOf("yarnCardIds"))
            }

        assertEquals(BackupError.VALIDATION, failure.error)
        verify(exactly = 0) { statement.executeInsert() }
    }

    @Test fun timestampsKeepLongPrecisionAndNullableValuesRemainUnknown() {
        val db = database()
        every { db.query(match<String> { it.startsWith("PRAGMA table_info") }) } answers {
            backupCursor(listOf(listOf(0, "timestamp", "INTEGER", 0)))
        }
        val folder = temporary.newFolder()
        BackupFormat.tables.forEach {
            File(folder, "tables/$it.jsonl").apply {
                requireNotNull(parentFile).mkdirs()
                writeText(
                    if (it ==
                        "pattern_annotations"
                    ) {
                        "[\"timestamp\"]\n"
                    } else {
                        "[\"timestamp\"]\n[9223372036854775807]\n[null]\n"
                    },
                )
            }
        }
        BackupTables.import(db, folder, budget = BackupBudget(trackEmbeddedIdentities = false))
        verify { statement.bindLong(1, Long.MAX_VALUE) }
        verify { statement.bindNull(1) }
    }

    @Test fun databaseIntegrityAndAnnotationFailuresAreRejected() {
        val failures =
            listOf(
                "PRAGMA foreign_key_check" to listOf(listOf<Any?>(1)),
                "PRAGMA quick_check" to emptyList(),
                "PRAGMA quick_check" to listOf(listOf<Any?>("corrupt")),
                "SELECT projectId FROM project_documents GROUP BY projectId HAVING SUM(isPrimary) != 1" to
                    listOf(listOf<Any?>(1)),
                "SELECT kind, payloadVersion, payloadJson, layerId, page FROM pattern_annotations" to
                    listOf(listOf<Any?>("UNKNOWN", 1, "{}")),
                "SELECT kind, payloadVersion, payloadJson, layerId, page FROM pattern_annotations" to
                    listOf(listOf<Any?>("CHART_TRACKER", 999, "{}")),
            )
        failures.forEach { (query, rows) ->
            val db = database()
            every { db.query(query) } answers { backupCursor(rows) }
            assertThrows(BackupException::class.java) { BackupTables.verify(db) }
        }
    }

    @Test fun unsupportedDatabaseAndBinaryValuesCannotBeExported() {
        val db = database()
        every { db.version } returns KNITTOOLS_DATABASE_VERSION + 1
        assertThrows(BackupException::class.java) { BackupTables.export(db, temporary.newFolder(), { _, _ -> }) {} }
        every { db.version } returns KNITTOOLS_DATABASE_VERSION
        every { db.query(match<String> { it.startsWith("SELECT *") }) } answers {
            backupCursor(listOf(listOf(byteArrayOf(1)))).also {
                every { it.getColumnIndexOrThrow(any()) } returns 0
            }
        }
        assertThrows(BackupException::class.java) { BackupTables.export(db, temporary.newFolder(), { _, _ -> }) {} }
    }

    @Test fun exportRejectsAnOversizedHeaderEvenWhenThereAreNoRows() {
        val db = database()
        every { db.query(match<String> { it.startsWith("SELECT *") }) } answers { backupCursor(emptyList()) }
        val limits = BackupLimits(maxRowCharacters = 4)

        assertThrows(BackupException::class.java) {
            BackupTables.export(db, temporary.newFolder(), { _, _ -> }, BackupBudget(limits)) {}
        }
    }

    @Test fun tableExportKeepsTheDiskReserveBeforeWritingBufferedRows() {
        val folder =
            object : File(temporary.newFolder().path) {
                override fun getUsableSpace() = BackupFormat.RESERVE
            }
        val failure =
            assertThrows(BackupException::class.java) { BackupTables.export(database(), folder, { _, _ -> }) {} }
        assertEquals(BackupError.SPACE, failure.error)
        val table = File(folder, "tables/counter_projects.jsonl")
        assertTrue(table.isFile)
        assertEquals(0L, table.length())
    }

    @Test fun escapedNotesCanFillTheDecodedBudgetWithoutConsumingTheRestOfTheRow() {
        val folder = temporary.newFolder()
        val file = File(folder, "tables/counter_projects.jsonl").apply { requireNotNull(parentFile).mkdirs() }
        val limits = BackupLimits(maxFieldCharacters = 4, maxRowCharacters = 40)
        val note = "\u0001".repeat(40)
        file.writeText("[\"notes\",\"name\"]\n[${JsonPrimitive(note)},\"Test\"]\n")
        val restored = mutableListOf<String>()
        BackupTables.read(folder, "counter_projects", listOf("notes", "name"), budget = BackupBudget(limits)) {
            restored += it.getValue("notes").jsonPrimitive.content
        }
        assertEquals(listOf(note), restored)
    }

    @Test fun restoreAllowsLongNotesOnlyForProjectsAndTheirYarnNotes() {
        val folder = temporary.newFolder()
        val limits = BackupLimits(maxFieldCharacters = 4, maxRowCharacters = 40)
        val columns = listOf("notes")
        for (table in listOf("counter_projects", "project_yarn_notes", "sessions")) {
            val file = File(folder, "tables/$table.jsonl")
            requireNotNull(file.parentFile).mkdirs()
            file.writeText("[\"notes\"]\n[\"12345\"]\n")
            if (table == "sessions") {
                assertThrows(BackupException::class.java) {
                    BackupTables.read(folder, table, columns, budget = BackupBudget(limits)) {}
                }
            } else {
                val rows = mutableListOf<String>()
                BackupTables.read(folder, table, columns, budget = BackupBudget(limits)) {
                    rows += it.getValue("notes").jsonPrimitive.content
                }
                assertEquals(listOf("12345"), rows)
            }
            file.writeText("[\"notes\"]\n[\"${"a".repeat(41)}\"]\n")
            assertThrows(BackupException::class.java) {
                BackupTables.read(folder, table, columns, budget = BackupBudget(limits)) {}
            }
        }
    }

    @Test fun exportAndRestoreRejectTheSameOversizedTextField() {
        val limits = BackupLimits(maxFieldCharacters = 4, maxRowCharacters = 100)
        val db = database()
        every { db.query(match<String> { it.startsWith("SELECT *") }) } answers {
            backupCursor(listOf(listOf(1L, "12345", 2.5, null))).also {
                every { it.getColumnIndexOrThrow(any()) } answers
                    { columns.indexOfFirst { it[1] == firstArg<String>() } }
            }
        }
        assertThrows(BackupException::class.java) {
            BackupTables.export(db, temporary.newFolder(), { _, _ -> }, BackupBudget(limits)) {}
        }

        val folder = temporary.newFolder()
        File(folder, "tables/sessions.jsonl").apply {
            requireNotNull(parentFile).mkdirs()
            writeText("[\"name\"]\n[\"1234\"]\n")
        }
        BackupTables.read(folder, "sessions", listOf("name"), budget = BackupBudget(limits)) {}
        File(folder, "tables/sessions.jsonl").writeText("[\"name\"]\n[\"12345\"]\n")
        assertThrows(BackupException::class.java) {
            BackupTables.read(folder, "sessions", listOf("name"), budget = BackupBudget(limits)) {}
        }
    }
}
