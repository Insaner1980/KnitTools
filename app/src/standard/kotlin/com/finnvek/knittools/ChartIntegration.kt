package com.finnvek.knittools

import androidx.compose.runtime.Composable
import androidx.room.RoomDatabase
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import kotlinx.serialization.json.JsonElement

internal object ChartIntegration {
    const val enabled = false
    val tables = emptyList<String>()
    fun <T : RoomDatabase> configure(builder: RoomDatabase.Builder<T>) = builder

    @Suppress("UNUSED_PARAMETER")
    fun validate(table: String, row: Map<String, JsonElement>) = Unit

    @Suppress("UNUSED_PARAMETER")
    suspend fun importLegacy(context: android.content.Context, sql: androidx.sqlite.db.SupportSQLiteDatabase) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun markImported(sql: androidx.sqlite.db.SupportSQLiteDatabase) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun verify(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit

    @Composable fun Tool() = Unit

    @Suppress("UNUSED_PARAMETER")
    @Composable fun Reader(id: Long, viewModel: CounterViewModel, close: () -> Unit) = Unit

    @Composable fun title() = ""
}
