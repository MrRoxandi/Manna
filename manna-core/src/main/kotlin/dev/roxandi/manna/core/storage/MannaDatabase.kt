// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.engine.domain.StorageSettings
import dev.roxandi.manna.engine.schedule.ScheduleState
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.batchUpsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import java.nio.file.Path

/** One line of `audit` (R-DROP-11, R-AUD). */
internal data class AuditRow(
    val dropId: String,
    val player: String?,
    val action: String,
    val summary: String,
    val at: Long,
    val flags: String = "",
)

/** Marks the loot entry [index] of [dropId] as [taken]. */
internal data class LootMark(
    val dropId: String,
    val index: Int,
    val taken: Taken,
)

/** An entry left in the ended drop [dropId] for the next drop of its type (R-DESP-03). */
internal data class Carried(
    val dropId: String,
    val item: LootItem?,
)

/** The live message of a drop on a webhook and the payload that waits to be sent (R-DSC-03, R-DSC-07). */
internal data class DiscordRow(
    val dropId: String,
    val webhook: String,
    val messageId: String?,
    /** The moment the payload was written, a line break and the JSON of the message; null when nothing waits. */
    val pending: String?,
)

/** A point of a `pool`, placed by an admin (R-LOC-04). */
internal data class StoredPoint(
    val pool: String,
    val id: String,
    val world: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val weight: Double = 1.0,
    val cooldownUntil: Long? = null,
)

/** The counts of one type on one day (R-DESP-05). */
internal data class DailyStats(
    val day: String,
    val typeId: String,
    val spawned: Int = 0,
    val looted: Int = 0,
    val expired: Int = 0,
    val itemsTaken: Int = 0,
)

/**
 * The database of Manna: every call is blocking and must run off the main thread (ARCHITECTURE section 8); the
 * [DropStore] gives it its own thread.
 */
@Suppress("TooManyFunctions") // one entry point per table and operation
internal class MannaDatabase(
    val database: Database,
    val tables: MannaTables,
    private val dataSource: HikariDataSource? = null,
) : AutoCloseable {
    /** Writes [drops] and their revealed loot; a drop already stored is replaced. */
    fun saveDrops(drops: Collection<StoredDrop>) {
        if (drops.isEmpty()) return
        val table = tables.drops
        val loot = tables.dropLoot
        transaction(database) {
            table.batchUpsert(drops, shouldReturnGeneratedValues = false) { drop ->
                this[table.id] = drop.state.id
                this[table.typeId] = drop.typeId
                this[table.typeHash] = drop.typeHash
                this[table.world] = drop.point.world
                this[table.x] = drop.point.x
                this[table.y] = drop.point.y
                this[table.z] = drop.point.z
                this[table.phase] = drop.state.phase.key
                this[table.phaseSince] = drop.state.since
                this[table.deadlines] = DropCodec.deadlines(drop)
                this[table.seed] = drop.seed
                this[table.caller] = drop.caller
                this[table.createdAt] = drop.state.createdAt
                this[table.endedAt] = drop.endedAt
                this[table.endReason] = drop.state.endReason?.key
            }
            val rows = drops.flatMap { drop -> DropCodec.lootRows(drop).map { drop.state.id to it } }
            loot.batchUpsert(rows, shouldReturnGeneratedValues = false) { (dropId, row) ->
                this[loot.dropId] = dropId
                this[loot.index] = row.index
                this[loot.item] = ExposedBlob(row.item)
                this[loot.rarity] = row.rarity
                this[loot.revealedAt] = row.revealedAt
                this[loot.slot] = row.slot
                this[loot.takenBy] = row.takenBy
                this[loot.takenAt] = row.takenAt
            }
        }
    }

    /** The drops that have not ended, with their loot rows. */
    fun loadActive(): List<StoredDrop> {
        val table = tables.drops
        val loot = tables.dropLoot
        return transaction(database) {
            val rows = table.selectAll().where { table.endedAt.isNull() }.toList()
            val ids = rows.map { it[table.id] }
            val lootOf =
                if (ids.isEmpty()) {
                    emptyMap()
                } else {
                    loot
                        .selectAll()
                        .where { loot.dropId inList ids }
                        .groupBy({ it[loot.dropId] }) { row ->
                            LootRow(
                                index = row[loot.index],
                                item = row[loot.item].bytes,
                                rarity = row[loot.rarity],
                                revealedAt = row[loot.revealedAt],
                                slot = row[loot.slot],
                                takenBy = row[loot.takenBy],
                                takenAt = row[loot.takenAt],
                            )
                        }
                }
            rows.map { row ->
                val id = row[table.id]
                val (state, savedAt) =
                    DropCodec.state(
                        id = id,
                        phase = row[table.phase],
                        since = row[table.phaseSince],
                        createdAt = row[table.createdAt],
                        endReason = row[table.endReason],
                        deadlines = row[table.deadlines],
                        loot = lootOf[id].orEmpty(),
                    )
                val (items, taken) = DropCodec.loot(lootOf[id].orEmpty())
                StoredDrop(
                    state = state,
                    typeId = row[table.typeId],
                    typeHash = row[table.typeHash],
                    point = DropPoint(row[table.world], row[table.x], row[table.y], row[table.z]),
                    seed = row[table.seed],
                    caller = row[table.caller],
                    savedAt = savedAt,
                    loot = items,
                    takenBy = taken,
                )
            }
        }
    }

    fun audit(rows: Collection<AuditRow>) {
        if (rows.isEmpty()) return
        val table = tables.audit
        transaction(database) {
            table.batchInsert(rows, shouldReturnGeneratedValues = false) { row ->
                this[table.dropId] = row.dropId
                this[table.player] = row.player
                this[table.action] = row.action
                this[table.itemSummary] = row.summary
                this[table.at] = row.at
                this[table.flags] = row.flags
            }
        }
    }

    /** Deletes the audit lines older than [before]; returns how many went (R-AUD-01). */
    fun purgeAudit(before: Long): Int {
        val table = tables.audit
        return transaction(database) { table.deleteWhere { table.at less before } }
    }

    /** The takes of the audit since [since], for the summaries (R-DSC-09). */
    fun auditTakes(since: Long): List<AuditRow> {
        val table = tables.audit
        return transaction(database) {
            table
                .selectAll()
                .where { (table.action eq "take") and (table.at greaterEq since) }
                .orderBy(table.at)
                .map {
                    AuditRow(
                        it[table.dropId],
                        it[table.player],
                        it[table.action],
                        it[table.itemSummary],
                        it[table.at],
                        it[table.flags],
                    )
                }
        }
    }

    /** The audit lines of [player] since [since], oldest first (R-AUD-04). */
    fun auditOfPlayer(
        player: String,
        since: Long,
    ): List<AuditRow> {
        val table = tables.audit
        return transaction(database) {
            table
                .selectAll()
                .where { (table.player.lowerCase() eq player.lowercase()) and (table.at greaterEq since) }
                .orderBy(table.at)
                .map {
                    AuditRow(
                        it[table.dropId],
                        it[table.player],
                        it[table.action],
                        it[table.itemSummary],
                        it[table.at],
                        it[table.flags],
                    )
                }
        }
    }

    /** The audit of one drop, oldest first. */
    fun auditOf(dropId: String): List<AuditRow> {
        val table = tables.audit
        return transaction(database) {
            table
                .selectAll()
                .where { table.dropId eq dropId }
                .orderBy(table.at)
                .map {
                    AuditRow(
                        it[table.dropId],
                        it[table.player],
                        it[table.action],
                        it[table.itemSummary],
                        it[table.at],
                        it[table.flags],
                    )
                }
        }
    }

    /** Marks loot entries of ended drops as gone: discarded, dropped on the ground or carried over (R-DESP-03). */
    fun markLoot(marks: Collection<LootMark>) {
        if (marks.isEmpty()) return
        val loot = tables.dropLoot
        transaction(database) {
            marks.forEach { mark ->
                loot.update({ (loot.dropId eq mark.dropId) and (loot.index eq mark.index) }) {
                    it[loot.takenBy] = mark.taken.player
                    it[loot.takenAt] = mark.taken.at
                }
            }
        }
    }

    /**
     * The entries left in ended drops that no one took and nothing marked, by type: what `carry_over` hands to the next
     * drop of the type (R-DESP-03).
     */
    fun loadCarried(): Map<String, List<Carried>> {
        val drops = tables.drops
        val loot = tables.dropLoot
        return transaction(database) {
            loot
                .join(drops, JoinType.INNER, loot.dropId, drops.id)
                .selectAll()
                .where { drops.endedAt.isNotNull() and loot.takenBy.isNull() and (drops.endReason neq "looted") }
                .orderBy(drops.endedAt to SortOrder.ASC, loot.index to SortOrder.ASC)
                .toList()
                .groupBy({ it[drops.typeId] }) { row ->
                    val lootRow =
                        LootRow(
                            row[loot.index],
                            row[loot.item].bytes,
                            row[loot.rarity],
                            row[loot.revealedAt],
                            row[loot.slot],
                        )
                    Carried(row[loot.dropId], DropCodec.loot(listOf(lootRow)).first?.single())
                }.mapValues { (_, rows) -> rows.filter { it.item != null } }
        }
    }

    /** Adds a day's counts of a type to `stats_daily` (R-DESP-05). */
    fun addStats(stats: Collection<DailyStats>) {
        if (stats.isEmpty()) return
        val table = tables.statsDaily
        transaction(database) {
            stats.forEach { add ->
                val old =
                    table
                        .selectAll()
                        .where { (table.day eq add.day) and (table.typeId eq add.typeId) }
                        .singleOrNull()
                table.upsert {
                    it[day] = add.day
                    it[typeId] = add.typeId
                    it[spawned] = (old?.get(table.spawned) ?: 0) + add.spawned
                    it[looted] = (old?.get(table.looted) ?: 0) + add.looted
                    it[expired] = (old?.get(table.expired) ?: 0) + add.expired
                    it[itemsTaken] = (old?.get(table.itemsTaken) ?: 0) + add.itemsTaken
                }
            }
        }
    }

    fun stats(): List<DailyStats> {
        val table = tables.statsDaily
        return transaction(database) {
            table.selectAll().map {
                DailyStats(
                    it[table.day],
                    it[table.typeId],
                    it[table.spawned],
                    it[table.looted],
                    it[table.expired],
                    it[table.itemsTaken],
                )
            }
        }
    }

    fun saveDiscord(rows: Collection<DiscordRow>) {
        if (rows.isEmpty()) return
        val table = tables.discordMessages
        transaction(database) {
            table.batchUpsert(rows, shouldReturnGeneratedValues = false) { row ->
                this[table.dropId] = row.dropId
                this[table.webhook] = row.webhook
                this[table.messageId] = row.messageId
                this[table.pendingPayload] = row.pending
            }
        }
    }

    fun loadDiscord(): List<DiscordRow> {
        val table = tables.discordMessages
        return transaction(database) {
            table.selectAll().map {
                DiscordRow(it[table.dropId], it[table.webhook], it[table.messageId], it[table.pendingPayload])
            }
        }
    }

    fun loadPoints(): List<StoredPoint> {
        val table = tables.points
        return transaction(database) {
            table.selectAll().map {
                StoredPoint(
                    it[table.pool],
                    it[table.id],
                    it[table.world],
                    it[table.x],
                    it[table.y],
                    it[table.z],
                    it[table.weight],
                    it[table.cooldownUntil],
                )
            }
        }
    }

    fun savePoint(point: StoredPoint) {
        val table = tables.points
        transaction(database) {
            table.upsert {
                it[pool] = point.pool
                it[id] = point.id
                it[world] = point.world
                it[x] = point.x
                it[y] = point.y
                it[z] = point.z
                it[weight] = point.weight
                it[cooldownUntil] = point.cooldownUntil
            }
        }
    }

    fun removePoint(
        pool: String,
        id: String,
    ): Boolean {
        val table = tables.points
        return transaction(database) { table.deleteWhere { (table.pool eq pool) and (table.id eq id) } > 0 }
    }

    /** Stores the part of each schedule state that must outlive a restart (R-SCH-08, R-SCH-09). */
    fun saveSchedules(states: Map<String, ScheduleState>) {
        if (states.isEmpty()) return
        val table = tables.schedules
        transaction(database) {
            table.batchUpsert(states.entries, shouldReturnGeneratedValues = false) { (id, state) ->
                this[table.id] = id
                this[table.nextAt] = state.nextAt
                this[table.lastAt] = state.lastAt
                this[table.paused] = state.paused
                this[table.retries] = state.retries
            }
        }
    }

    fun loadSchedules(): Map<String, ScheduleState> {
        val table = tables.schedules
        return transaction(database) {
            table.selectAll().associate { row ->
                row[table.id] to
                    ScheduleState(
                        nextAt = row[table.nextAt],
                        lastAt = row[table.lastAt],
                        paused = row[table.paused],
                        retries = row[table.retries],
                    )
            }
        }
    }

    override fun close() {
        dataSource?.close()
    }

    companion object {
        /** Opens the database of [settings]; a SQLite file lives in [dataFolder]. */
        fun open(
            settings: StorageSettings,
            dataFolder: Path,
        ): MannaDatabase {
            val config =
                HikariConfig().apply {
                    poolName = "manna"
                    when (settings.type) {
                        "mariadb" -> {
                            driverClassName = "org.mariadb.jdbc.Driver"
                            jdbcUrl =
                                "jdbc:mariadb://${settings.host}:${settings.port ?: MARIADB_PORT}/${settings.database}"
                            maximumPoolSize = settings.poolSize
                        }

                        "postgresql" -> {
                            driverClassName = "org.postgresql.Driver"
                            jdbcUrl =
                                "jdbc:postgresql://${settings.host}:${settings.port ?: POSTGRES_PORT}/${settings.database}"
                            maximumPoolSize = settings.poolSize
                        }

                        else -> {
                            driverClassName = "org.sqlite.JDBC"
                            jdbcUrl = "jdbc:sqlite:${dataFolder.resolve(settings.file)}"
                            // One writer for SQLite, in WAL mode (ARCHITECTURE section 8).
                            maximumPoolSize = 1
                            connectionInitSql = "PRAGMA journal_mode=WAL"
                        }
                    }
                    settings.user?.let { username = it }
                    settings.password?.let { password = it.reveal() }
                }
            val source = HikariDataSource(config)
            return MannaDatabase(Database.connect(source), MannaTables(settings.tablePrefix), source)
        }

        private const val MARIADB_PORT = 3306
        private const val POSTGRES_PORT = 5432
    }
}
