package com.finnvek.knittools.data.backup

import com.finnvek.knittools.ChartIntegration
import com.finnvek.knittools.ProjectSourceFiles
import com.finnvek.knittools.data.local.KNITTOOLS_DATABASE_VERSION
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCoverageTest {
    @Test fun formatCoversEveryDurableRoomTable() {
        val schema =
            ProjectSourceFiles.read(
                "app/schemas/com.finnvek.knittools.data.local.KnitToolsDatabase/$KNITTOOLS_DATABASE_VERSION.json",
            )
        val root =
            BackupFormat.json
                .parseToJsonElement(schema)
                .jsonObject
                .getValue("database")
                .jsonObject
        val tables =
            root
                .getValue("entities")
                .jsonArray
                .map {
                    it.jsonObject
                        .getValue("tableName")
                        .jsonPrimitive.content
                }.toSet()
        val installationLocalTables = setOf("onboarding_projects", "project_creation_receipts")
        val backupTables = BackupFormat.tables.toSet()
        assertEquals(installationLocalTables, tables - backupTables)
        val chartTables =
            if (ChartIntegration.enabled) {
                setOf(
                    "colourwork_designs",
                    "colourwork_yarns",
                    "colourwork_revisions",
                    "colourwork_revision_yarns",
                    "colourwork_details",
                    "colourwork_profiles",
                )
            } else {
                emptySet()
            }
        assertEquals(tables - installationLocalTables + chartTables, backupTables)
        installationLocalTables.forEach { table ->
            assertFalse(BackupFormat.allowedPath("tables/$table.jsonl"))
        }
    }

    @Test fun deeplyNestedInputIsRejectedBeforeDeserialization() {
        BackupFormat.requireJsonDepth("[[[[1]]]]", 4)
        assertThrows(BackupException::class.java) { BackupFormat.requireJsonDepth("[[[[[1]]]]]", 4) }
        BackupFormat.requireJsonDepth("""["text with [brackets]",1]""", 1)
    }
}
