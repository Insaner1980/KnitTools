package com.finnvek.knittools

import android.content.Context
import android.content.Intent
import androidx.room.Room
import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.local.LabChartDatabase
import com.finnvek.knittools.data.local.NamedChart
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.data.local.ChartSchema
import com.finnvek.knittools.data.local.ChartStore
import com.finnvek.knittools.ui.components.HubListItem
import com.finnvek.knittools.ui.screens.chart.ProjectChart
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import kotlinx.serialization.json.JsonElement

internal object ChartIntegration {
    const val enabled = true
    val tables = listOf(ChartSchema.designs, ChartSchema.links, ChartSchema.revisions, ChartSchema.oldLinks, ChartSchema.details, ChartSchema.profiles)
    fun <T : RoomDatabase> configure(builder: RoomDatabase.Builder<T>) = builder.addCallback(ChartSchema)
    fun validate(table: String, row: Map<String, JsonElement>) = ChartSchema.validate(table, row)

    suspend fun importLegacy(context: Context, sql: SupportSQLiteDatabase) {
        val store = ChartStore(sql)
        if (!sql.query("SELECT 1 FROM chart_lab_import").use { it.moveToFirst() }) {
            val legacy = "chart-lab.db"
            if (context.getDatabasePath(legacy).exists()) {
                val old = Room.databaseBuilder(context, LabChartDatabase::class.java, legacy).build()
                try {
                    for (item in old.charts().list()) {
                        val chart = checkNotNull(old.charts().get(item.id))
                        store.insert(NamedChart(chart.name, ChartCodec.decode(chart.payload)), legacy = item)
                    }
                } finally {
                    old.close()
                }
            }
            markImported(sql)
        }
    }

    fun markImported(sql: SupportSQLiteDatabase) {
        sql.execSQL("INSERT OR IGNORE INTO chart_lab_import(version) VALUES (1)")
    }

    fun verify(db: SupportSQLiteDatabase) {
        val store = ChartStore(db)
        db.query("""SELECT r.designId,r.id FROM colourwork_revisions r JOIN colourwork_designs d ON r.designId=d.id
            WHERE r.revision >= d.revision""").use { check(!it.moveToFirst()) }
        db.query("SELECT designId FROM colourwork_revisions GROUP BY designId HAVING count(*) > 20").use { check(!it.moveToFirst()) }
        db.query("SELECT DISTINCT r.designId,r.id FROM colourwork_revisions r JOIN colourwork_revision_yarns y ON y.revisionId=r.id")
            .use { rows -> while (rows.moveToNext()) checkNotNull(store.version(rows.getLong(0), rows.getLong(1))) }
        db.query("SELECT DISTINCT designId FROM colourwork_yarns").use { rows ->
            while (rows.moveToNext()) checkNotNull(store.read(rows.getLong(0)))
        }
    }

    @Composable fun title() = stringResource(R.string.chart_title)

    @Composable fun Tool() {
        val context = LocalContext.current
        HubListItem(title = title(), description = stringResource(R.string.chart_tool_hint),
            onClick = { context.startActivity(Intent(context, ChartLabActivity::class.java)) })
    }

    @Composable fun Reader(id: Long, viewModel: CounterViewModel, close: () -> Unit) =
        ProjectChart(id, viewModel, close)
}
