package com.personalorganizer.data.db

import android.database.sqlite.SQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Cria em [file] um banco como o que a versão [version] do app criaria, a partir do schema exportado em
 * `app/schemas/`, e chama [fill] para gravar dados nele. Dispensa o `room-testing`: quem confere o schema é o
 * próprio Room, ao abrir o banco depois da migração.
 */
fun createDatabaseAtVersion(file: File, version: Int, fill: (SQLiteDatabase) -> Unit = {}) {
    val schema = Json.parseToJsonElement(
        File("schemas/com.personalorganizer.data.db.AppDatabase/$version.json").readText(),
    ).jsonObject.getValue("database").jsonObject

    file.parentFile?.mkdirs()
    check(!file.exists()) { "Já existe um banco em $file" }
    val db = SQLiteDatabase.openOrCreateDatabase(file, null)
    try {
        schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
            val table = entity.getValue("tableName").jsonPrimitive.content
            fun run(owner: JsonElement) = db.execSQL(
                owner.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table),
            )
            run(entity)
            entity["indices"]?.jsonArray?.forEach { run(it) }
        }
        schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.version = version
        fill(db)
    } finally {
        db.close()
    }
}
