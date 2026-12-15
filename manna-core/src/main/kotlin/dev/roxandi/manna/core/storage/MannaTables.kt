// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import org.jetbrains.exposed.v1.core.Table

// The column sizes hold the longest id a config may use; the documents bound none of them.
private const val ID = 128
private const val NAME = 64
private const val SHORT = 32

/**
 * The tables of ARCHITECTURE section 8, every name behind `storage.table_prefix` so that a shared database keeps the
 * tables of each server apart. The Exposed DSL only: the engine is the source of truth, so no DAO caches rows.
 */
internal class MannaTables(
    prefix: String,
) {
    val schemaVersion = SchemaVersion(prefix)
    val drops = Drops(prefix)
    val dropLoot = DropLoot(prefix)
    val schedules = Schedules(prefix)
    val points = Points(prefix)
    val audit = Audit(prefix)
    val discordMessages = DiscordMessages(prefix)
    val statsDaily = StatsDaily(prefix)

    /** Every table but [schemaVersion], in the order of their creation. */
    val original: List<Table> = listOf(drops, dropLoot, schedules, points, audit, discordMessages, statsDaily)
    val undo = Undo(prefix)
    val all: List<Table> = original + undo

    class Undo(
        prefix: String,
    ) : Table("${prefix}schematic_undo") {
        val id = long("edit_id").autoIncrement()
        val drop = varchar("drop_id", ID).index()
        val world = varchar("world_uuid", NAME)
        val x = integer("x")
        val y = integer("y")
        val z = integer("z")
        val bytes = blob("clipboard")
        override val primaryKey = PrimaryKey(id)
    }

    class SchemaVersion(
        prefix: String,
    ) : Table("${prefix}schema_version") {
        val version = integer("version")
    }

    class Drops(
        prefix: String,
    ) : Table("${prefix}drops") {
        val id = varchar("id", ID)
        val typeId = varchar("type_id", ID)
        val typeHash = long("type_hash")
        val world = varchar("world", ID)
        val x = double("x")
        val y = double("y")
        val z = double("z")
        val phase = varchar("phase", SHORT)
        val phaseSince = long("phase_since")

        /** The timers and counters of the state, as a small JSON object (see `DropCodec`). */
        val deadlines = text("deadlines")
        val seed = long("seed")
        val caller = varchar("caller", ID)
        val createdAt = long("created_at")
        val endedAt = long("ended_at").nullable()
        val endReason = varchar("end_reason", ID).nullable()

        override val primaryKey = PrimaryKey(id)
    }

    class DropLoot(
        prefix: String,
    ) : Table("${prefix}drop_loot") {
        val dropId = varchar("drop_id", ID)
        val index = integer("idx")
        val item = blob("item")
        val rarity = varchar("rarity", SHORT)
        val revealedAt = long("revealed_at").nullable()
        val slot = integer("slot").nullable()
        val takenBy = varchar("taken_by", NAME).nullable()
        val takenAt = long("taken_at").nullable()

        override val primaryKey = PrimaryKey(dropId, index)
    }

    class Schedules(
        prefix: String,
    ) : Table("${prefix}schedules") {
        val id = varchar("id", ID)
        val nextAt = long("next_at").nullable()
        val lastAt = long("last_at").nullable()
        val paused = bool("paused")
        val retries = integer("retries")

        override val primaryKey = PrimaryKey(id)
    }

    class Points(
        prefix: String,
    ) : Table("${prefix}points") {
        val pool = varchar("pool", ID)
        val id = varchar("id", ID)
        val world = varchar("world", ID)
        val x = double("x")
        val y = double("y")
        val z = double("z")
        val weight = double("weight")
        val cooldownUntil = long("cooldown_until").nullable()

        override val primaryKey = PrimaryKey(pool, id)
    }

    class Audit(
        prefix: String,
    ) : Table("${prefix}audit") {
        val dropId = varchar("drop_id", ID).index()
        val player = varchar("player", NAME).nullable()
        val action = varchar("action", NAME)
        val itemSummary = text("item_summary")
        val at = long("at")
        val flags = varchar("flags", ID)
    }

    class DiscordMessages(
        prefix: String,
    ) : Table("${prefix}discord_messages") {
        val dropId = varchar("drop_id", ID)
        val webhook = varchar("webhook", NAME)
        val messageId = varchar("message_id", NAME).nullable()
        val pendingPayload = text("pending_payload").nullable()

        override val primaryKey = PrimaryKey(dropId, webhook)
    }

    class StatsDaily(
        prefix: String,
    ) : Table("${prefix}stats_daily") {
        val day = varchar("day", SHORT)
        val typeId = varchar("type_id", ID)
        val spawned = integer("spawned")
        val looted = integer("looted")
        val expired = integer("expired")
        val itemsTaken = integer("items_taken")

        override val primaryKey = PrimaryKey(day, typeId)
    }
}
