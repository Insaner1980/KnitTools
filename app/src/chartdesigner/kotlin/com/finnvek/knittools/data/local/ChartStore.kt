package com.finnvek.knittools.data.local

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.Design
import java.util.Base64
import com.finnvek.knittools.domain.calculator.PatternMeasurements
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

internal data class PatternProfile(val id: Long, val name: String)
internal data class PatternTemplate(val source: Design, val measurements: PatternMeasurements) {
    init { measurements.counts(source.gauge) }

    companion object {
        fun read(name: String, payload: String, settings: String): PatternTemplate {
            require(settings.length <= 8192 && name.length <= 36)
            val source = NamedChart(name, ChartSchema.decode(payload)).design
            return PatternTemplate(source, Json.decodeFromString<PatternMeasurements>(settings))
        }
    }
}

internal data class ChartRevision(val id: Long, val number: Long, val updated: Long)
internal data class ChartDetails(val favourite: Boolean = false, val collection: String = "", val notes: String = "") {
    init { require(collection.length <= 80 && notes.length <= 2000 && collection.none { it.isISOControl() }) }
}

internal data class WorkingChart(val summary: ChartSummary, val design: Design, val section: ChartSection?)

// Private profile extension to both the live Room connection and its backup validation database.
internal object ChartSchema : RoomDatabase.Callback() {
    const val designs = "colourwork_designs"
    const val links = "colourwork_yarns"

    const val revisions = "colourwork_revisions"
    const val oldLinks = "colourwork_revision_yarns"
    const val profiles = "colourwork_profiles"
    const val details = "colourwork_details"

    override fun onOpen(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            // Stage both halves before dropping the old one-chart-per-project constraint.
            val legacy = db.query("PRAGMA index_list(colourwork_designs)").use { rows ->
                var unique = false
                while (rows.moveToNext()) if (rows.getInt(2) == 1) unique = true
                unique
            }
            if (legacy) {
                db.execSQL("CREATE TEMP TABLE staged_ids AS SELECT name,seq FROM sqlite_sequence WHERE name IN ('colourwork_designs','colourwork_yarns')")
                db.execSQL("CREATE TEMP TABLE staged_designs AS SELECT * FROM colourwork_designs")
                db.execSQL("CREATE TEMP TABLE staged_links AS SELECT * FROM colourwork_yarns")
                db.execSQL("DROP TABLE colourwork_yarns")
                db.execSQL("DROP TABLE colourwork_designs")
            }
            createTables(db)
            if (legacy) {
                db.execSQL("INSERT INTO colourwork_designs SELECT * FROM staged_designs")
                db.execSQL("INSERT INTO colourwork_yarns SELECT * FROM staged_links")
                db.execSQL("DELETE FROM sqlite_sequence WHERE name IN (SELECT name FROM staged_ids)")
                db.execSQL("INSERT INTO sqlite_sequence(name,seq) SELECT name,seq FROM staged_ids")
                db.execSQL("DROP TABLE staged_ids")
                db.execSQL("DROP TABLE staged_links")
                db.execSQL("DROP TABLE staged_designs")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun createTables(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_designs (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            projectId INTEGER REFERENCES counter_projects(id) ON DELETE CASCADE,
            name TEXT NOT NULL, revision INTEGER NOT NULL CHECK(revision > 0),
            createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, payload TEXT NOT NULL,
            firstRow INTEGER, repeats INTEGER, mapping TEXT,
            CHECK((projectId IS NULL AND firstRow IS NULL AND repeats IS NULL AND mapping IS NULL) OR
                (projectId IS NOT NULL AND firstRow IS NOT NULL AND repeats IS NOT NULL AND mapping IS NOT NULL))
        )""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_yarns (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            designId INTEGER NOT NULL REFERENCES colourwork_designs(id) ON DELETE CASCADE,
            slot TEXT NOT NULL, yarnCardId INTEGER NOT NULL REFERENCES yarn_cards(id) ON DELETE CASCADE,
            UNIQUE(designId, slot)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS colourwork_card ON colourwork_yarns(yarnCardId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS colourwork_project ON colourwork_designs(projectId, firstRow)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_revisions (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            designId INTEGER NOT NULL REFERENCES colourwork_designs(id) ON DELETE CASCADE,
            revision INTEGER NOT NULL CHECK(revision > 0), updatedAt INTEGER NOT NULL, payload TEXT NOT NULL,
            UNIQUE(designId, revision)
        )""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_revision_yarns (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            revisionId INTEGER NOT NULL REFERENCES colourwork_revisions(id) ON DELETE CASCADE,
            slot TEXT NOT NULL, yarnCardId INTEGER NOT NULL REFERENCES yarn_cards(id) ON DELETE CASCADE,
            UNIQUE(revisionId, slot)
        )""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_details (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            designId INTEGER NOT NULL UNIQUE REFERENCES colourwork_designs(id) ON DELETE CASCADE,
            favourite INTEGER NOT NULL CHECK(favourite IN (0,1)), collection TEXT NOT NULL, notes TEXT NOT NULL
        )""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS colourwork_profiles (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            name TEXT NOT NULL, payload TEXT NOT NULL, measurements TEXT NOT NULL
        )""")
        db.execSQL("CREATE TABLE IF NOT EXISTS chart_lab_import (version INTEGER PRIMARY KEY)")
    }

    fun decode(payload: String): Design {
        require(payload.length <= 1333336)
        return ChartCodec.decode(Base64.getDecoder().decode(payload))
    }

    fun validate(table: String, row: Map<String, JsonElement>) {
        when (table) {
            designs -> {
                val design = decode(row.getValue("payload").jsonPrimitive.content)
                NamedChart(row.getValue("name").jsonPrimitive.content, design)
                require(row.getValue("revision").jsonPrimitive.long in 1 until Int.MAX_VALUE)
                if (row["projectId"] != JsonNull) {
                    val section = ChartSection(row.getValue("firstRow").jsonPrimitive.int,
                        row.getValue("repeats").jsonPrimitive.int, row.getValue("mapping").jsonPrimitive.content)
                    require(section.first > 0 && section.repeats > 0 && section.mapping.length in 1..256)
                }
            }
            revisions -> {
                decode(row.getValue("payload").jsonPrimitive.content)
                require(row.getValue("revision").jsonPrimitive.long in 1 until Int.MAX_VALUE)
            }
            profiles -> PatternTemplate.read(row.getValue("name").jsonPrimitive.content,
                row.getValue("payload").jsonPrimitive.content, row.getValue("measurements").jsonPrimitive.content)
            details -> ChartDetails(row.getValue("favourite").jsonPrimitive.int == 1,
                row.getValue("collection").jsonPrimitive.content, row.getValue("notes").jsonPrimitive.content)
            links, oldLinks -> require(row.getValue("slot").jsonPrimitive.content.single() in 'A'..'P')
        }
    }
}

internal class ChartStore(private val db: SupportSQLiteDatabase) {
    private fun Cursor.summary() = ChartSummary(getLong(0), getString(1), getLong(2), getLong(3), getLong(4),
        if (isNull(5)) null else getLong(5))

    fun list() = db.query("SELECT id,name,revision,createdAt,updatedAt,projectId FROM colourwork_designs ORDER BY updatedAt DESC,id DESC")
        .use { rows -> buildList { while (rows.moveToNext()) add(rows.summary()) } }

    fun read(id: Long): WorkingChart? = db.query(
        "SELECT id,name,revision,createdAt,updatedAt,projectId,payload,firstRow,repeats,mapping FROM colourwork_designs WHERE id=?",
        arrayOf(id),
    ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        val summary = cursor.summary()
        val yarns = db.query("SELECT slot,yarnCardId FROM colourwork_yarns WHERE designId=?", arrayOf(id)).use { rows ->
            buildMap { while (rows.moveToNext()) put(rows.getString(0).single(), rows.getLong(1)) }
        }
        val design = ChartSchema.decode(cursor.getString(6))
        require(yarns.keys.all { it in design.ids })
        val section = summary.projectId?.let {
            ChartSection(cursor.getInt(7), cursor.getInt(8), cursor.getString(9))
        }
        WorkingChart(summary, design.copy(yarns = yarns), section)
    }

    private fun links(id: Long, design: Design) {
        db.delete(ChartSchema.links, "designId=?", arrayOf(id))
        for ((slot, card) in design.yarns) {
            require(slot in design.ids)
            // Undo may refer to a card removed after the edit.
            db.execSQL("INSERT INTO colourwork_yarns(designId,slot,yarnCardId) SELECT ?,?,id FROM yarn_cards WHERE id=?",
                arrayOf<Any>(id, slot.toString(), card))
        }
    }

    private fun ContentValues.payload(design: Design) {
        put("payload", Base64.getEncoder().encodeToString(ChartCodec.encode(design)))
    }

    private fun ContentValues.settings(section: ChartSection) {
        put("firstRow", section.first)
        put("repeats", section.repeats)
        put("mapping", section.mapping)
    }

    fun insert(item: NamedChart, project: Long? = null, section: ChartSection? = null, legacy: ChartSummary? = null): ChartSummary {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("name", item.name)
            put("revision", 1)
            put("createdAt", legacy?.created ?: now)
            put("updatedAt", legacy?.updated ?: now)
            put("projectId", project)
            section?.let { settings(it) }
            payload(item.design)
        }
        val id = db.insert(ChartSchema.designs, SQLiteDatabase.CONFLICT_ABORT, values)
        check(id > 0)
        links(id, item.design)
        return ChartSummary(id, item.name, 1, legacy?.created ?: now, legacy?.updated ?: now, project)
    }

    fun update(row: ChartSummary, design: Design? = null, name: String? = null, section: ChartSection? = null): ChartSummary {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("revision", row.revision + 1)
            put("updatedAt", now)
            design?.let { payload(it) }
            name?.let { put("name", it) }
            section?.let { settings(it) }
        }
        if (design != null) snapshot(row)
        check(db.update(ChartSchema.designs, SQLiteDatabase.CONFLICT_ABORT, values,
            "id=? AND revision=?", arrayOf(row.id, row.revision)) == 1)
        if (design != null) links(row.id, design)
        return row.copy(revision = row.revision + 1, updated = now, name = name ?: row.name)
    }

    fun history(designId: Long) = db.query(
        "SELECT id,revision,updatedAt FROM colourwork_revisions WHERE designId=? ORDER BY revision DESC", arrayOf(designId),
    ).use { rows -> buildList { while (rows.moveToNext()) add(ChartRevision(rows.getLong(0), rows.getLong(1), rows.getLong(2))) } }

    fun version(designId: Long, revisionId: Long): Design? = db.query(
        "SELECT payload FROM colourwork_revisions WHERE id=? AND designId=?", arrayOf(revisionId, designId),
    ).use { record ->
        if (!record.moveToFirst()) return null
        val design = ChartSchema.decode(record.getString(0))
        val yarns = db.query("SELECT slot,yarnCardId FROM colourwork_revision_yarns WHERE revisionId=?", arrayOf(revisionId))
            .use { rows -> buildMap { while (rows.moveToNext()) put(rows.getString(0).single(), rows.getLong(1)) } }
        require(yarns.keys.all { it in design.ids })
        design.copy(yarns = yarns)
    }

    private fun snapshot(row: ChartSummary) {
        db.execSQL("""INSERT INTO colourwork_revisions(designId,revision,updatedAt,payload)
            SELECT id,revision,updatedAt,payload FROM colourwork_designs WHERE id=? AND revision=?""",
            arrayOf<Any>(row.id, row.revision))
        db.execSQL("""INSERT INTO colourwork_revision_yarns(revisionId,slot,yarnCardId)
            SELECT r.id,y.slot,y.yarnCardId FROM colourwork_revisions r JOIN colourwork_yarns y ON y.designId=r.designId
            WHERE r.designId=? AND r.revision=?""", arrayOf<Any>(row.id, row.revision))
        db.execSQL("""DELETE FROM colourwork_revisions WHERE id IN
            (SELECT id FROM colourwork_revisions WHERE designId=? ORDER BY revision DESC LIMIT -1 OFFSET 20)""",
            arrayOf<Any>(row.id))
        // Leave room for the backup envelope, even after many large designs.
        var bytes = 0L
        val cutoff = db.query("SELECT id,length(payload) FROM colourwork_revisions ORDER BY id DESC").use { rows ->
            while (rows.moveToNext()) {
                bytes += rows.getLong(1) + 256
                if (bytes > 20L * 1024 * 1024) return@use rows.getLong(0)
            }
            null
        }
        if (cutoff != null) db.delete(ChartSchema.revisions, "id<=?", arrayOf(cutoff))
    }

    fun profiles() = db.query("SELECT id,name FROM colourwork_profiles ORDER BY id DESC").use { rows ->
        buildList { while (rows.moveToNext()) add(PatternProfile(rows.getLong(0), rows.getString(1))) }
    }

    fun readProfile(id: Long) = db.query("SELECT name,payload,measurements FROM colourwork_profiles WHERE id=?",
        arrayOf(id)).use { rows ->
        check(rows.moveToFirst())
        PatternTemplate.read(rows.getString(0), rows.getString(1), rows.getString(2))
    }

    fun addProfile(name: String, template: PatternTemplate) {
        require(name.length <= 36)
        NamedChart(name, template.source)
        val values = ContentValues().apply {
            put("name", name)
            put("measurements", Json.encodeToString(template.measurements))
            payload(template.source)
        }
        check(db.insert(ChartSchema.profiles, SQLiteDatabase.CONFLICT_ABORT, values) > 0)
    }

    fun removeProfile(profile: PatternProfile) {
        check(db.delete(ChartSchema.profiles, "id=? AND name=?", arrayOf<Any>(profile.id, profile.name)) == 1)
    }

    fun descriptions() = db.query("SELECT designId,favourite,collection,notes FROM colourwork_details").use { rows ->
        buildMap { while (rows.moveToNext()) put(rows.getLong(0), ChartDetails(rows.getInt(1) == 1,
            rows.getString(2), rows.getString(3))) }
    }

    fun describe(row: ChartSummary, before: ChartDetails, after: ChartDetails) {
        check(read(row.id)?.summary == row && (descriptions()[row.id] ?: ChartDetails()) == before)
        db.delete(ChartSchema.details, "designId=?", arrayOf(row.id))
        if (after != ChartDetails()) db.execSQL(
            "INSERT INTO colourwork_details(designId,favourite,collection,notes) VALUES (?,?,?,?)",
            arrayOf<Any>(row.id, if (after.favourite) 1 else 0, after.collection, after.notes))
    }

    fun delete(row: ChartSummary) {
        check(db.delete(ChartSchema.designs, "id=? AND revision=?", arrayOf(row.id, row.revision)) == 1)
    }
}
