// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

internal class SchematicUndo(
    val drop: String,
    val world: String,
    val x: Int,
    val y: Int,
    val z: Int,
    val bytes: ByteArray,
    val id: Long = 0,
)

internal fun MannaDatabase.saveUndo(edit: SchematicUndo) {
    val table = tables.undo
    transaction(database) {
        table.insert {
            it[drop] = edit.drop
            it[world] = edit.world
            it[x] = edit.x
            it[y] = edit.y
            it[z] = edit.z
            it[bytes] = ExposedBlob(edit.bytes)
        }
    }
}

internal fun MannaDatabase.undoDrops(): List<String> =
    transaction(database) {
        val table = tables.undo
        table.select(table.drop).withDistinct().map { it[table.drop] }
    }

internal fun MannaDatabase.loadUndo(drop: String): List<SchematicUndo> =
    transaction(database) {
        val t = tables.undo
        t.selectAll().where { t.drop eq drop }.orderBy(t.id, SortOrder.DESC).map {
            SchematicUndo(drop, it[t.world], it[t.x], it[t.y], it[t.z], it[t.bytes].bytes, it[t.id])
        }
    }

internal fun MannaDatabase.deleteUndo(id: Long) {
    transaction(database) { tables.undo.deleteWhere { tables.undo.id eq id } }
}
