// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.core.Code
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.Severity
import dev.roxandi.quill.core.SourcePos

/**
 * Every code of `docs/DSL.md` section 18, with the level the document gives it. Codes are never reused for another
 * meaning, and the whole table is declared here so that the architecture test can compare it with the document.
 */
public enum class MannaDiagnosticCode(
    override val id: String,
    override val severity: Severity,
) : Code {
    /** A reference names no object of the other category. */
    REF_UNKNOWN("MN-REF-001", Severity.ERROR),

    /** Nested loot tables reference each other in a cycle. */
    REF_LOOT_CYCLE("MN-REF-002", Severity.ERROR),

    /** A schedule has neither `every` nor `cron`, or has both. */
    SCHEDULE_TRIGGER("MN-SCH-001", Severity.ERROR),

    /** Every weight of `pick` is a constant zero, so the schedule can never pick a type. */
    SCHEDULE_ZERO_WEIGHTS("MN-SCH-002", Severity.WARNING),

    /** A function or variable is used outside the context that provides it. */
    CONDITION_CONTEXT("MN-COND-001", Severity.ERROR),

    /** No point was found within `attempts`; reported at runtime with the reasons. */
    LOCATION_NOT_FOUND("MN-LOC-001", Severity.WARNING),

    /** A world of `worlds` does not exist. */
    LOCATION_WORLD("MN-LOC-002", Severity.ERROR),

    /** A loot table has no entries at all. */
    LOOT_EMPTY("MN-LOOT-001", Severity.ERROR),

    /** `bytes` does not decode into an item. */
    LOOT_BYTES("MN-LOOT-002", Severity.ERROR),

    /** An item is not known to the provider. */
    LOOT_ITEM_UNKNOWN("MN-LOOT-003", Severity.WARNING),

    /** An entry has several sources or none. */
    LOOT_SOURCE("MN-LOOT-004", Severity.WARNING),

    /** The loot is larger than the container, so the reveal has to wait for free slots. */
    REVEAL_TOO_MANY("MN-REV-001", Severity.WARNING),

    /** `from_height` is not positive or is above the world border. */
    CARRIER_HEIGHT("MN-CAR-001", Severity.ERROR),

    /** A flare price must be finite and non-negative. */
    FLARE_PRICE("MN-FLR-001", Severity.ERROR),

    /** A bridge word is used while its plugin is absent. */
    BRIDGE_MISSING("MN-BRG-001", Severity.WARNING),

    /** A template names a webhook that `config.yml` does not declare. */
    DISCORD_WEBHOOK("MN-DSC-001", Severity.ERROR),

    /** Discord answered 4xx; reported at runtime. */
    DISCORD_REJECTED("MN-DSC-002", Severity.WARNING),

    /** An embed exceeds the limits of Discord and will be cut. */
    DISCORD_LIMITS("MN-DSC-003", Severity.WARNING),

    /** A language key used by a text is missing. */
    NOTIFY_LANGUAGE_KEY("MN-NTF-001", Severity.WARNING),

    /** The work of one tick exceeded `perf.soft-limit`; reported at runtime. */
    PERF_SOFT_LIMIT("MN-PERF-001", Severity.WARNING),

    /** `limits.max_active` is reached; reported at runtime. */
    PERF_MAX_ACTIVE("MN-PERF-002", Severity.WARNING),

    /** A database migration failed and the plugin is being disabled; reported at runtime. */
    STORAGE_MIGRATION("MN-STO-001", Severity.ERROR),
}

/** A problem of Manna with its code, at [pos]; it is reported into the same sink as the problems of Quill. */
public fun problem(
    code: MannaDiagnosticCode,
    message: String,
    pos: SourcePos,
    hint: String? = null,
): Diagnostic = Diagnostic(code, message, pos, hint)
