package com.finnvek.knittools.data.backup

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.data.local.CounterSessionUndo
import com.finnvek.knittools.data.local.KNITTOOLS_DATABASE_VERSION
import com.finnvek.knittools.data.local.LinkedCounterDeltas
import com.finnvek.knittools.data.local.SavedPatternMigration30
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.domain.model.PatternAnnotationKind
import com.finnvek.knittools.domain.model.PatternAnnotationPayloadCodec
import com.finnvek.knittools.domain.model.ProjectFolderNameValidationResult
import com.finnvek.knittools.domain.model.normalizeRemotePatternImageUrl
import com.finnvek.knittools.domain.model.parseYarnCardIdsWithinLimits
import com.finnvek.knittools.domain.model.validateProjectFolderName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream

internal data class BackupColumn(
    val name: String,
    val type: String,
    val required: Boolean,
)

internal object BackupTables {
    fun preflight(
        db: SupportSQLiteDatabase,
        directory: File,
        schemaVersion: Int,
        budget: BackupBudget = BackupBudget(),
        check: () -> Unit = {},
        consume: (String, MutableMap<String, JsonElement>) -> Unit = { _, _ -> },
    ) {
        BackupFormat.tables.forEach { table ->
            read(directory, table, columns(db, table).map { it.name }, check, budget, schemaVersion) { row ->
                consume(table, row)
            }
        }
        budget.complete()
    }

    fun preflightYarnCardIds(
        directory: File,
        columns: List<String>,
        check: () -> Unit = {},
    ) {
        read(directory, "counter_projects", columns, check) {}
    }

    fun columns(
        db: SupportSQLiteDatabase,
        table: String,
    ): List<BackupColumn> {
        require(table in BackupFormat.tables)
        return db.query("PRAGMA table_info(`$table`)").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(BackupColumn(cursor.getString(1), cursor.getString(2), cursor.getInt(3) == 1))
                }
            }.sortedBy { it.name }
        }
    }

    fun export(
        db: SupportSQLiteDatabase,
        directory: File,
        transform: (String, MutableMap<String, JsonElement>) -> Unit,
        budget: BackupBudget = BackupBudget(),
        check: () -> Unit,
    ) {
        BackupFormat.requireValid(db.version == KNITTOOLS_DATABASE_VERSION, BackupError.UNSUPPORTED)
        BackupFormat.tables.forEach { table ->
            val columns = columns(db, table)
            val file = File(directory, "tables/$table.jsonl")
            file.parentFile?.mkdirs()
            val header = JsonArray(columns.map { JsonPrimitive(it.name) }).toString()
            budget.requireRowLength(header.length)
            var tableBytes =
                BackupFormat.addWithinLimit(
                    0L,
                    header.toByteArray(Charsets.UTF_8).size.toLong() + 1L,
                    budget.limits.maxTableBytes,
                    BackupError.VALIDATION,
                )
            val stream =
                object : FileOutputStream(file) {
                    override fun write(
                        bytes: ByteArray,
                        offset: Int,
                        length: Int,
                    ) {
                        BackupFormat.space(directory, length.toLong())
                        super.write(bytes, offset, length)
                    }
                }
            stream.bufferedWriter().use { output ->
                output.append(header).append('\n')
                db.query("SELECT * FROM `$table`").use { cursor ->
                    while (cursor.moveToNext()) {
                        check()
                        budget.addRow(table)
                        val row =
                            columns
                                .associate {
                                    it.name to
                                        cursor.value(
                                            cursor.getColumnIndexOrThrow(it.name),
                                        )
                                }.toMutableMap()
                        transform(table, row)
                        validateFields(table, row, budget)
                        budget.observeRow(table, row)
                        val line = JsonArray(columns.map { row.getValue(it.name) }).toString()
                        budget.checkEncodedRow(table, row, line.length)
                        tableBytes =
                            BackupFormat.addWithinLimit(
                                tableBytes,
                                line.toByteArray(Charsets.UTF_8).size.toLong() + 1L,
                                budget.limits.maxTableBytes,
                                BackupError.VALIDATION,
                            )
                        output.append(line).append('\n')
                    }
                }
            }
            budget.addTable(table, file.length())
        }
        budget.complete()
    }

    fun import(
        db: SupportSQLiteDatabase,
        directory: File,
        transform: (String, MutableMap<String, JsonElement>) -> Unit = { _, _ -> },
        check: () -> Unit = {},
        budget: BackupBudget = BackupBudget(),
        schemaVersion: Int = KNITTOOLS_DATABASE_VERSION,
    ) {
        BackupFormat.tables.forEach { table ->
            val columns = columns(db, table)
            val names = columns.joinToString(",") { "`${it.name}`" }
            val placeholders = columns.joinToString(",") { "?" }
            db.compileStatement("INSERT INTO `$table` ($names) VALUES ($placeholders)").use { statement ->
                read(directory, table, columns.map { it.name }, check, budget, schemaVersion) { row ->
                    transform(table, row)
                    statement.clearBindings()
                    columns.forEachIndexed { index, column ->
                        val value = row.getValue(column.name)
                        when {
                            value == JsonNull -> {
                                BackupFormat.requireValid(!column.required, BackupError.VALIDATION)
                                statement.bindNull(index + 1)
                            }

                            column.type == "TEXT" -> {
                                BackupFormat.requireValid(value.jsonPrimitive.isString, BackupError.VALIDATION)
                                statement.bindString(index + 1, value.jsonPrimitive.content)
                            }

                            column.type == "INTEGER" -> {
                                BackupFormat.requireValid(!value.jsonPrimitive.isString, BackupError.VALIDATION)
                                val number =
                                    value.jsonPrimitive.longOrNull ?: invalidValue()
                                validateInteger(column.name, number)
                                statement.bindLong(index + 1, number)
                            }

                            column.type == "REAL" -> {
                                BackupFormat.requireValid(!value.jsonPrimitive.isString, BackupError.VALIDATION)
                                val number =
                                    value.jsonPrimitive.doubleOrNull ?: invalidValue()
                                BackupFormat.requireValid(
                                    number.isFinite() && (column.name !in floatColumns || number.toFloat().isFinite()),
                                    BackupError.VALIDATION,
                                )
                                statement.bindDouble(index + 1, number)
                            }

                            else -> {
                                throw BackupException(BackupError.VALIDATION)
                            }
                        }
                    }
                    statement.executeInsert()
                }
            }
        }
        budget.complete()
        if (schemaVersion < 30) SavedPatternMigration30.clearLegacyImportedDesigners(db)
        verify(db)
    }

    fun read(
        directory: File,
        table: String,
        columns: List<String>,
        check: () -> Unit = {},
        budget: BackupBudget = BackupBudget(),
        schemaVersion: Int = KNITTOOLS_DATABASE_VERSION,
        consume: (MutableMap<String, JsonElement>) -> Unit,
    ) {
        val file = File(directory, "tables/$table.jsonl")
        if (table == "measurement_cards" && schemaVersion < 34 && !file.exists()) return
        budget.addTable(table, file.length())
        file.bufferedReader().use { input ->
            val headerText = input.boundedLine(budget.limits.maxRowCharacters) ?: ""
            BackupFormat.requireJsonDepth(headerText, 1)
            val allowedColumns = allowedColumnLayouts(table, columns, schemaVersion)
            val inputColumns =
                allowedColumns.firstOrNull { headerText == JsonArray(it.map(::JsonPrimitive)).toString() }
                    ?: throw BackupException(BackupError.VALIDATION)
            while (true) {
                check()
                val line = input.boundedLine(budget.encodedLimit(table)) ?: break
                budget.addRow(table)
                BackupFormat.requireJsonDepth(line, 1)
                val values = BackupFormat.json.parseToJsonElement(line).jsonArray
                BackupFormat.requireValid(
                    values.size == inputColumns.size && values.all { it is JsonPrimitive },
                    BackupError.VALIDATION,
                )
                val row = inputColumns.zip(values).toMap().toMutableMap()
                budget.checkEncodedRow(table, row, line.length)
                (columns - inputColumns.toSet()).forEach { row[it] = JsonNull }
                validateFields(table, row, budget)
                prepareRestoredRow(table, row)
                budget.observeRow(table, row)
                consume(row)
            }
        }
    }

    fun clear(db: SupportSQLiteDatabase) {
        BackupFormat.tables.reversed().forEach { db.execSQL("DELETE FROM `$it`") }
    }

    fun verify(db: SupportSQLiteDatabase) {
        db.query("SELECT 1 FROM sessions LIMIT 1 OFFSET ${BackupLimits.MAX_SESSION_ROWS}").use {
            BackupFormat.requireValid(!it.moveToFirst(), BackupError.VALIDATION)
        }
        db
            .query(
                "PRAGMA foreign_key_check",
            ).use { BackupFormat.requireValid(!it.moveToFirst(), BackupError.VALIDATION) }
        db.query("PRAGMA quick_check").use {
            BackupFormat.requireValid(it.moveToFirst() && it.getString(0) == "ok", BackupError.VALIDATION)
        }
        db.query("SELECT projectId FROM project_documents GROUP BY projectId HAVING SUM(isPrimary) != 1").use {
            BackupFormat.requireValid(!it.moveToFirst(), BackupError.VALIDATION)
        }
        db
            .query(
                """
                SELECT 1 FROM project_yarn_usage AS usage
                LEFT JOIN project_yarn_notes AS note ON note.id = usage.projectYarnNoteId
                WHERE note.projectId != usage.projectId
                    OR (usage.plannedMeters IS NULL AND usage.allocatedMeters IS NULL AND usage.usedMeters IS NULL)
                    OR usage.plannedMeters < 0 OR usage.allocatedMeters < 0 OR usage.usedMeters < 0
                    OR usage.updatedAt = 9223372036854775807
                    OR (usage.metersPerSkein IS NULL) != (usage.gramsPerSkein IS NULL)
                    OR usage.metersPerSkein <= 0 OR usage.gramsPerSkein <= 0
                LIMIT 1
                """.trimIndent(),
            ).use {
                BackupFormat.requireValid(!it.moveToFirst(), BackupError.VALIDATION)
            }
        db.query("SELECT name, normalizedName FROM project_folders").use { cursor ->
            while (cursor.moveToNext()) {
                val validated = validateProjectFolderName(cursor.getString(0))
                BackupFormat.requireValid(
                    validated is ProjectFolderNameValidationResult.Valid &&
                        validated.name == cursor.getString(0) &&
                        validated.normalizedName == cursor.getString(1),
                    BackupError.VALIDATION,
                )
            }
        }
        val annotationBudget = BackupBudget(trackEmbeddedIdentities = false)
        db.query("SELECT kind, payloadVersion, payloadJson, layerId, page FROM pattern_annotations").use { cursor ->
            while (cursor.moveToNext()) {
                val kind =
                    PatternAnnotationKind.entries.firstOrNull { it.name == cursor.getString(0) }
                        ?: invalidValue()
                BackupFormat.requireJsonDepth(cursor.getString(2), 8)
                BackupFormat.requireValid(
                    PatternAnnotationPayloadCodec.decode(kind, cursor.getInt(1), cursor.getString(2)) != null,
                    BackupError.VALIDATION,
                )
                annotationBudget.observeAnnotation(cursor.getLong(3), cursor.getInt(4), kind.name, cursor.getString(2))
            }
        }
    }

    fun references(db: SupportSQLiteDatabase): Set<String> =
        buildSet {
            BackupFiles.columns.forEach { (table, column) ->
                db
                    .query(
                        "SELECT DISTINCT `$column` FROM `$table` WHERE `$column` IS NOT NULL AND `$column` != ''",
                    ).use { cursor ->
                        while (cursor.moveToNext()) add(cursor.getString(0))
                    }
            }
        }

    private fun invalidValue(): Nothing = throw BackupException(BackupError.VALIDATION)

    private fun prepareRestoredRow(
        table: String,
        row: MutableMap<String, JsonElement>,
    ) {
        when (table) {
            "saved_patterns" -> {
                val thumbnail = row["thumbnailUrl"] as? JsonPrimitive
                if (thumbnail?.isString == true) {
                    row["thumbnailUrl"] = JsonPrimitive(normalizeRemotePatternImageUrl(thumbnail.content))
                }
            }

            "counter_projects" -> {
                val nextStep = row["nextStep"] as? JsonPrimitive
                if (nextStep?.isString == true && nextStep.content.isBlank()) row["nextStep"] = JsonNull
                val value = row["yarnCardIds"] as? JsonPrimitive ?: return
                if (!value.isString) return
                BackupFormat.requireValid(
                    parseYarnCardIdsWithinLimits(value.content) != null,
                    BackupError.VALIDATION,
                )
            }
        }
    }

    private fun validateInteger(
        column: String,
        number: Long,
    ) {
        if (column in booleanColumns) BackupFormat.requireValid(number in 0..1, BackupError.VALIDATION)
        val identity = column == "id" || column.endsWith("Id")
        if (identity) BackupFormat.requireValid(number > 0, BackupError.VALIDATION)
        if ((!identity || column == "ravelryPatternId") && column !in longColumns) {
            BackupFormat.requireValid(number in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong(), BackupError.VALIDATION)
        }
    }

    private val floatColumns =
        setOf(
            "difficulty",
            "gaugeStitches",
            "gaugeRows",
            "readingLineYFraction",
            "verticalReadingGuideXFraction",
            "yFraction",
        )

    private val booleanColumns =
        setOf(
            "readingLineEnabled",
            "readingLineFollowCurrentRow",
            "verticalReadingGuideEnabled",
            "secondaryCounterUsed",
            "notesCreated",
            "isCompleted",
            "stitchTrackingEnabled",
            "linkedToMainCounter",
            "isActive",
            "isPrimary",
            "isAvailableOffline",
            "recoveryPromptShown",
        )
    private val longColumns =
        setOf(
            "historyIdAtCapture",
            "careSymbols",
            "zIndex",
            "timestamp",
            "createdAt",
            "updatedAt",
            "completedAt",
            "lastSyncedAt",
            "savedAt",
            "startedAt",
            "endedAt",
            "durationSeconds",
            "checkpointedDurationSeconds",
            "reviewedDurationBaselineSeconds",
            "startedAtWallMillis",
            "segmentStartedAtWallMillis",
            "segmentStartedElapsedRealtimeMillis",
            "updatedAtWallMillis",
            "bootCount",
            "recoverySuggestedDurationSeconds",
        )

    private fun Cursor.value(index: Int): JsonElement =
        when (getType(index)) {
            Cursor.FIELD_TYPE_NULL -> JsonNull
            Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(getLong(index))
            Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(getDouble(index))
            Cursor.FIELD_TYPE_STRING -> JsonPrimitive(getString(index))
            else -> throw BackupException(BackupError.VALIDATION)
        }

    private fun validateFields(
        table: String,
        row: MutableMap<String, JsonElement>,
        budget: BackupBudget,
    ) {
        row.forEach { (column, value) ->
            if (value is JsonPrimitive && value.isString) {
                if (column == "notes" && table.hasLongNotes()) {
                    budget.requireRowLength(value.content.length)
                } else {
                    budget.requireFieldLength(value.content.length)
                }
            }
        }
        row["cardJson"]?.let { row["cardJson"] = normalizedMeasurementCard(it) }
        if (table == "counter_history") {
            row["sessionUndoJson"]?.takeUnless { it == JsonNull }?.let { value ->
                BackupFormat.requireJsonDepth(value.jsonPrimitive.content, 1)
                BackupFormat.requireValid(
                    runCatching { CounterSessionUndo.decode(value.jsonPrimitive.content) }.isSuccess,
                    BackupError.VALIDATION,
                )
            }
            row["linkedCounterDeltasJson"]?.takeUnless { it == JsonNull }?.let { value ->
                BackupFormat.requireJsonDepth(value.jsonPrimitive.content, 1)
                BackupFormat.requireValid(
                    runCatching { LinkedCounterDeltas.decode(value.jsonPrimitive.content) }.isSuccess,
                    BackupError.VALIDATION,
                )
            }
        }
        if (table == "pattern_annotations") {
            val payload = row["payloadJson"] as? JsonPrimitive
            if (payload?.isString == true) {
                BackupFormat.requireValid(
                    payload.content.encodeToByteArray().size <= PatternAnnotationPayloadCodec.MAX_PAYLOAD_BYTES,
                    BackupError.VALIDATION,
                )
            }
        }
    }

    private fun BufferedReader.boundedLine(maxCharacters: Int): String? {
        val line = StringBuilder()
        while (true) {
            val value = read()
            if (value == -1) {
                BackupFormat.requireValid(line.isEmpty())
                return null
            }
            if (value == '\n'.code) return line.toString()
            BackupFormat.requireValid(line.length < maxCharacters, BackupError.VALIDATION)
            line.append(value.toChar())
        }
    }
}

private fun String.hasLongNotes() = this == "counter_projects" || this == "project_yarn_notes"

private const val MAX_JSON_ESCAPE_LENGTH = 6L

private fun BackupBudget.encodedLimit(table: String): Int {
    if (!table.hasLongNotes()) return limits.maxRowCharacters
    // One bounded notes field may expand to six JSON characters per UTF-16 code unit.
    val maximum = limits.maxRowCharacters * (MAX_JSON_ESCAPE_LENGTH + 1)
    return minOf(maximum, limits.maxTableBytes, Int.MAX_VALUE.toLong()).toInt()
}

private fun BackupBudget.checkEncodedRow(
    table: String,
    row: Map<String, JsonElement>,
    length: Int,
) {
    if (length <= limits.maxRowCharacters) return
    val notes = row["notes"] as? JsonPrimitive
    val allowance = if (table.hasLongNotes() && notes?.isString == true) notes.toString().length - 2 else 0
    requireRowLength(length - allowance)
}

private fun allowedColumnLayouts(
    table: String,
    columns: List<String>,
    schemaVersion: Int,
): List<List<String>> =
    buildList {
        if (schemaVersion < 33 && table == "progress_photos") add(columns - "historyIdAtCapture")
        if (schemaVersion < 35 && table == "counter_projects") {
            val legacy = columns - "mainCounterName"
            if (schemaVersion < 32) add(legacy - "nextStep")
            add(legacy)
        }
        if (schemaVersion < 35 && table == "project_counters") {
            add(columns - setOf("target", "unitType", "customUnit"))
        }
        if (schemaVersion < 31 && table in setOf("sessions", "active_sessions")) add(columns - "counterUnit")
        add(columns)
        if (table != "counter_history") return@buildList
        if (schemaVersion < 28) add(columns - "sessionUndoJson")
        if (schemaVersion < 27) add(columns - setOf("linkedCounterDeltasJson", "sessionUndoJson"))
    }

private fun normalizedMeasurementCard(element: JsonElement): JsonPrimitive {
    val value = element as? JsonPrimitive ?: throw BackupException(BackupError.VALIDATION)
    BackupFormat.requireValid(value.isString, BackupError.VALIDATION)
    BackupFormat.requireJsonDepth(value.content, 3)
    val data =
        runCatching { Json.decodeFromString<CardMeasurements>(value.content) }
            .getOrElse { throw BackupException(BackupError.VALIDATION) }
    return JsonPrimitive(Json.encodeToString(data))
}
