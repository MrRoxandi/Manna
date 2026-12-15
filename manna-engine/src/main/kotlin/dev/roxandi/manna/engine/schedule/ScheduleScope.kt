// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.expr.ExprScope

/**
 * The vocabulary of the schedule context (DSL section 10, R-COND-02): the conditions of a schedule and the formula
 * weights of its `pick` read "always" only, without a point and without a drop. A spawn or drop function written
 * here is `MN-COND-001` at compilation.
 */
public object ScheduleScope {
    /** The names of the DSL section 10 "always" table; the values come from [WorldFacts]. */
    public fun always(): ExprScope = ExprScope().apply(::addAlways)

    /**
     * The spawn context (conditions of a type and of a flare): "always" with the candidate point. Here `weather`,
     * `game_time` and `moon_phase` are the variables of the world of the point, not the functions of a world.
     */
    public fun spawn(): ExprScope =
        ExprScope().apply {
            addAlways(this, worldFunctions = false)
            addSpawn(this)
        }

    /** The drop context (`despawn.when`, the `when` of loot): the spawn context with the drop. */
    public fun drop(): ExprScope =
        ExprScope().apply {
            addAlways(this, worldFunctions = false)
            addSpawn(this)
            variable("phase", String::class)
            variable("phase_age", Long::class)
            variable("viewers", Int::class)
            variable("nearby", Int::class)
            variable("loot_total", Int::class)
            variable("loot_revealed", Int::class)
            variable("loot_left", Int::class)
            variable("opener", String::class)
            function("guards_alive", emptyList(), Int::class)
            objectVariable(
                "drop",
                "id" to String::class,
                "type" to String::class,
                "tier" to String::class,
                "age" to Long::class,
            )
            objectVariable("announce", "precise" to Boolean::class)
        }

    private fun addSpawn(scope: ExprScope) {
        scope.objectVariable("loc", "world" to String::class, "x" to Int::class, "y" to Int::class, "z" to Int::class)
        scope.variable("biome", String::class)
        scope.variable("dimension", String::class)
        scope.variable("distance_to_spawn", Double::class)
        scope.variable("caller", String::class)
        scope.function("players_near", listOf(Double::class), Int::class)
        // R-BRG-02: the flags and regions of WorldGuard at the point; false without the bridge.
        scope.function("region_flag", listOf(String::class), Boolean::class)
        scope.function("in_region", listOf(String::class), Boolean::class)
        scope.function("claimed", emptyList(), Boolean::class)
        scope.function("season", emptyList(), String::class)
        scope.function("temperature", emptyList(), Double::class)
        WORLD_NAMES.forEach { scope.variable(it, String::class) }
    }

    private val WORLD_NAMES = listOf("game_time", "weather", "moon_phase")

    private fun addAlways(
        scope: ExprScope,
        worldFunctions: Boolean = true,
    ) = scope.apply {
        variable("online", Int::class)
        variable("max_players", Int::class)
        variable("tps", Double::class)
        variable("mspt", Double::class)
        variable("uptime", Long::class)
        variable("active_total", Int::class)
        function("active", listOf(String::class), Int::class)
        function("since_last", listOf(String::class), Long::class)
        function("looted_today", listOf(String::class), Int::class)
        function("time_in", listOf(String::class), Boolean::class)
        function("day_in", listOf(String::class), Boolean::class)
        function("players_in_world", listOf(String::class), Int::class)
        function("permission_count", listOf(String::class), Int::class)
        if (worldFunctions) WORLD_NAMES.forEach { function(it, listOf(String::class), String::class) }
        function("restart_soon", listOf(Long::class), Boolean::class)
        // R-BRG-03: the words of the placeholder bridges; without the plugin they give no value (MN-BRG-001).
        function("papi", listOf(String::class), String::class)
        function("placeholder", listOf(String::class), String::class)
    }
}
