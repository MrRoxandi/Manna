// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// The defaults of the document are written as the numbers it gives, which are not magic here.
@file:Suppress("MagicNumber")

package dev.roxandi.manna.engine.domain

import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate
import java.time.Duration

/**
 * The compiled `config.yml` (DSL section 2). A value that came from `env:NAME` is held as a [Secret], whose `toString`
 * prints `***`, so logging the config never prints a webhook address or a password.
 */
public data class MannaConfig(
    public val configVersion: Int,
    public val language: String,
    /** Null means the time zone of the server. */
    public val timezone: String?,
    public val storage: StorageSettings,
    public val maxActive: Int,
    public val checks: CheckSettings,
    /** `perf.soft-limit`, a real-time duration such as 30ms. */
    public val softLimit: Duration,
    public val anomaly: AnomalySettings,
    public val discord: DiscordSettings,
    /** `defaults.anomaly_notify`: the id of a template, checked against the loaded ones. */
    public val anomalyNotify: String?,
    /** `constants` for `${…}` of every file. */
    public val constants: Map<String, RawNode>,
    /** `compass.on_end`: `next` points a compass at the nearest drop once its own ended, `remove` takes it away. */
    public val compassOnEnd: String = "next",
    /** `nav.radius`: players within it of a drop see the arrow in the action bar; 0 is off. */
    public val navRadius: Int = 0,
) {
    public companion object {
        /** The defaults of DSL section 2, for a content root without a `config.yml`. */
        public fun defaults(): MannaConfig =
            MannaConfig(
                configVersion = 1,
                language = "en",
                timezone = null,
                storage = StorageSettings.defaults(),
                maxActive = 100,
                checks = CheckSettings(QDuration.ofMillis(1_000), QDuration.ofMillis(30_000)),
                softLimit = Duration.ofMillis(30),
                anomaly =
                    AnomalySettings(
                        fast = Duration.ofMillis(180),
                        fastCount = 3,
                        deniedCount = 5,
                        rhythm = Duration.ofMillis(15),
                    ),
                discord =
                    DiscordSettings(
                        emptyMap(),
                        Rate(5.0, QDuration.ofMillis(1_000)),
                        QDuration.ofMillis(1_800_000),
                        null,
                    ),
                anomalyNotify = null,
                constants = emptyMap(),
            )
    }
}

/** `storage` of `config.yml`. */
public data class StorageSettings(
    public val type: String,
    public val file: String,
    public val host: String?,
    public val port: Int?,
    public val database: String?,
    public val user: String?,
    public val password: Secret?,
    public val poolSize: Int,
    public val tablePrefix: String,
    public val flush: QDuration,
    public val auditDays: Int,
) {
    public companion object {
        internal fun defaults(): StorageSettings =
            StorageSettings(
                "sqlite",
                "data.db",
                null,
                null,
                null,
                null,
                null,
                4,
                "manna_",
                QDuration.ofMillis(5_000),
                30,
            )
    }
}

/** `checks` of `config.yml`. */
public data class CheckSettings(
    public val period: QDuration,
    public val schedulePoll: QDuration,
)

/** `anomaly` of `config.yml`; the thresholds are real-time durations. */
public data class AnomalySettings(
    public val fast: Duration,
    public val fastCount: Int,
    public val deniedCount: Int,
    public val rhythm: Duration,
)

/** `discord` of `config.yml`. */
public data class DiscordSettings(
    /** By the name used in a template, such as `events`. */
    public val webhooks: Map<String, Secret>,
    public val rateLimit: Rate,
    public val staleAfter: QDuration,
    public val mapUrl: String?,
)

/** A value that came from `env:NAME`; it prints `***`. */
@JvmInline
public value class Secret(
    private val text: String,
) {
    /** The value itself; only the code that opens a connection reads it. */
    public fun reveal(): String = text

    override fun toString(): String = "***"
}
