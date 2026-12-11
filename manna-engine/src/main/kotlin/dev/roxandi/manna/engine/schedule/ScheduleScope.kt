package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.expr.ExprScope

/**
 * The vocabulary of the schedule context (DSL section 10, R-COND-02): the conditions of a schedule and the formula
 * weights of its `pick` read "always" only, without a point and without a drop. A spawn or drop function written
 * here is `MN-COND-001` at compilation.
 */
public object ScheduleScope {
    /** The names of the DSL section 10 "always" table; the values come from [WorldFacts]. */
    public fun always(): ExprScope =
        ExprScope().apply {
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
            function("game_time", listOf(String::class), String::class)
            function("weather", listOf(String::class), String::class)
            function("moon_phase", listOf(String::class), String::class)
            function("restart_soon", listOf(Long::class), Boolean::class)
        }
}
