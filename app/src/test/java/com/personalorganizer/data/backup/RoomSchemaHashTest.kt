package com.personalorganizer.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

class RoomSchemaHashTest {
    /** A constante usada para validar backups tem de ser o `identityHash` do schema exportado da versão 1. */
    @Test
    fun identityHashConstantMatchesTheExportedSchema() {
        val schema = File("schemas/com.personalorganizer.data.db.AppDatabase/$BACKUP_DB_VERSION.json")
        val hash = Json.parseToJsonElement(schema.readText()).jsonObject
            .getValue("database").jsonObject.getValue("identityHash").jsonPrimitive.content
        assertEquals(hash, ROOM_IDENTITY_HASH)
    }
}
