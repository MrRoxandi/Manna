// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// The defaults of config.yml are numbers as the document writes them.
@file:Suppress("MagicNumber")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.AnomalySettings
import dev.roxandi.manna.engine.domain.CheckSettings
import dev.roxandi.manna.engine.domain.DiscordSettings
import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.Secret
import dev.roxandi.manna.engine.domain.StorageSettings
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapEntry
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate

/** Turns the checked tree of `config.yml` (DSL section 2) into a [MannaConfig]. */
internal class ConfigCompiler(
    private val reader: NodeReader,
) {
    fun compile(tree: MapNode): MannaConfig {
        val storage = reader.requiredMap(tree["storage"])
        val checks = reader.requiredMap(tree["checks"])
        val anomaly = reader.requiredMap(tree["anomaly"])
        val discord = reader.requiredMap(tree["discord"])
        return MannaConfig(
            configVersion = reader.int(tree["config-version"], 1),
            language = reader.requiredText(tree["language"]),
            timezone = reader.text(tree["timezone"]),
            storage =
                StorageSettings(
                    type = reader.requiredText(storage["type"]),
                    file = reader.requiredText(storage["file"]),
                    host = reader.text(storage["host"]),
                    port = reader.intOrNull(storage["port"]),
                    database = reader.text(storage["database"]),
                    user = reader.text(storage["user"]),
                    password = reader.text(storage["password"])?.let(::Secret),
                    poolSize = reader.requiredInt(reader.child(storage["pool"], "size")),
                    tablePrefix = reader.requiredText(storage["table_prefix"]),
                    flush = reader.requiredDuration(storage["flush"]),
                    auditDays = reader.requiredInt(storage["audit_days"]),
                ),
            maxActive = reader.requiredInt(reader.child(tree["limits"], "max_active")),
            checks =
                CheckSettings(
                    period = reader.requiredDuration(checks["period"]),
                    schedulePoll = reader.requiredDuration(checks["schedule_poll"]),
                ),
            softLimit = reader.requiredMillis(reader.child(tree["perf"], "soft-limit")),
            anomaly =
                AnomalySettings(
                    fast = reader.requiredMillis(anomaly["fast_ms"]),
                    fastCount = reader.requiredInt(anomaly["fast_count"]),
                    deniedCount = reader.requiredInt(anomaly["denied_count"]),
                    rhythm = reader.requiredMillis(anomaly["rhythm_ms"]),
                ),
            discord =
                DiscordSettings(
                    webhooks =
                        reader
                            .map(discord["webhooks"])
                            ?.entries
                            .orEmpty()
                            .mapNotNull { (name, entry) -> reader.text(entry.value)?.let { name to Secret(it) } }
                            .toMap(),
                    rateLimit = reader.requiredRate(discord["rate_limit"]),
                    staleAfter = reader.requiredDuration(discord["stale_after"]),
                    mapUrl = reader.text(discord["map_url"]),
                ),
            anomalyNotify = reader.text(reader.child(tree["defaults"], "anomaly_notify")),
            constants = constants(reader.map(tree["constants"])),
            compassOnEnd = reader.text(reader.child(tree["compass"], "on_end"), "next"),
            navRadius = reader.int(reader.child(tree["nav"], "radius"), 0),
        )
    }

    private fun constants(tree: MapNode?): Map<String, RawNode> =
        tree
            ?.entries
            .orEmpty()
            .mapValues { (_, entry) -> entry.value }
            .toMap()
}

/**
 * Replaces every `env:NAME` text of `config.yml` with the value of the variable (DSL section 1); a missing name
 * becomes an empty text. The result is a new tree; positions are kept.
 */
internal fun substituteEnv(
    node: RawNode,
    variables: Map<String, String>,
): RawNode =
    when (node) {
        is ScalarNode -> {
            if (node.type == ScalarType.STRING && node.value.startsWith(ENV_PREFIX)) {
                ScalarNode(variables[node.value.removePrefix(ENV_PREFIX)].orEmpty(), ScalarType.STRING, node.pos)
            } else {
                node
            }
        }

        is ListNode -> {
            ListNode(node.items.map { substituteEnv(it, variables) }, node.pos)
        }

        is MapNode -> {
            MapNode(
                node.entries.mapValues { (_, entry) -> MapEntry(entry.key, substituteEnv(entry.value, variables)) },
                node.pos,
            )
        }
    }

private const val ENV_PREFIX = "env:"
