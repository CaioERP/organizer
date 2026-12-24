package com.personalorganizer.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

class RoomSchemaHashTest {
    /** Os hashes usados para validar backups têm de ser os `identityHash` dos schemas exportados. */
    @Test
    fun everyKnownVersionMatchesItsExportedSchema() {
        assertEquals((1..BACKUP_DB_VERSION).toSet(), ROOM_IDENTITY_HASHES.keys)
        ROOM_IDENTITY_HASHES.forEach { (version, expected) ->
            val schema = File("schemas/com.personalorganizer.data.db.AppDatabase/$version.json")
            val hash = Json.parseToJsonElement(schema.readText()).jsonObject
                .getValue("database").jsonObject.getValue("identityHash").jsonPrimitive.content
            assertEquals(hash, expected, "versão $version")
        }
    }
}
