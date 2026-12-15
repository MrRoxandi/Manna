// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.core.Category

/**
 * The categories of `docs/DSL.md` section 1 and the order in which they are compiled (`ARCHITECTURE.md` section 9):
 * a category is compiled after every category it may reference.
 */
public object MannaCategories {
    public const val CONFIG: String = "config"
    public const val DROPS: String = "drops"
    public const val LOOT: String = "loot"
    public const val REVEALS: String = "reveals"
    public const val SCHEDULES: String = "schedules"
    public const val LOCATIONS: String = "locations"
    public const val NOTIFY: String = "notify"
    public const val FLARES: String = "flares"
    public const val LANG: String = "lang"

    /** The categories of the content root and of every pack, in the order they are read. */
    public val all: List<Category> =
        listOf(
            Category(NOTIFY, "notify"),
            Category(LOOT, "loot"),
            Category(REVEALS, "reveals"),
            Category(LOCATIONS, "locations"),
            Category(DROPS, "drops"),
            Category(SCHEDULES, "schedules"),
            Category(FLARES, "flares"),
            Category(LANG, "lang"),
        )
}
