// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.PlayerDispatch
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player

/**
 * The boss bars of `notify` templates of type `bossbar` (R-NTF-03): shown to the `audience` of the template, its text
 * filled again every second while it is shown, removed by `bossbar_remove`, at `land` by the handler, or at the end.
 */
internal class Bossbars(
    private val templates: Map<String, NotifyTemplate>,
    private val lang: Lang,
    private val players: PlayerDispatch,
    private val clock: Clock,
) {
    private val shown = HashMap<Pair<DropId, String>, Shown>()

    fun show(
        drop: ActiveDrop,
        id: String,
        values: ActionValues,
    ) {
        val template = templates[id]?.takeIf { it.type == NotifyType.BOSSBAR } ?: error("no bossbar template $id")
        val key = drop.id to id
        val bar =
            shown[key]?.bar ?: BossBar.bossBar(
                MiniMessage.miniMessage().deserialize(""),
                1f,
                enumOf(text(template.tree, "color"), BossBar.Color.YELLOW),
                overlay(text(template.tree, "style")),
            )
        shown[key] = Shown(drop, template, bar, values)
        refresh(key)
    }

    fun remove(
        drop: ActiveDrop,
        id: String,
    ) {
        shown.remove(drop.id to id)?.let { hide(it) }
    }

    fun removeAll(drop: ActiveDrop) {
        shown.keys.filter { it.first == drop.id }.forEach { key -> shown.remove(key)?.let(::hide) }
    }

    /** Once a second: update text, remaining progress and the audience. */
    fun tick() {
        shown.keys.toList().forEach(::refresh)
    }

    fun clear() {
        shown.values.forEach(::hide)
        shown.clear()
    }

    private fun refresh(key: Pair<DropId, String>) {
        val shown = shown[key] ?: return
        val raw = lang.text(text(shown.template.tree, "text") ?: "{drop.name}")
        shown.bar.name(MiniMessage.miniMessage().deserialize(shown.values.fill(raw)))
        shown.bar.progress(countdownProgress(shown.drop.state, clock.nowMillis))
        val audience = audience(shown)
        val names = audience.map { it.name }.toSet()
        shown.viewers.filter { it.name !in names }.forEach { gone ->
            players.forPlayer(gone) { gone.hideBossBar(shown.bar) }
        }
        audience.forEach { viewer ->
            players.forPlayer(viewer) { viewer.showBossBar(shown.bar) }
        }
        shown.viewers = audience
    }

    // `world` (default), `all` without the muted players, or `radius:N` around the drop.
    private fun audience(shown: Shown): List<Player> {
        val point = shown.drop.point
        val audience = text(shown.template.tree, "audience") ?: "world"
        return when {
            audience == "all" -> {
                players.online().filterNot(DropActions::isMuted)
            }

            audience.startsWith("radius:") -> {
                val radius = audience.substringAfter(':').toDoubleOrNull() ?: 0.0
                players.near(point, radius).filterNot(DropActions::isMuted)
            }

            else -> {
                players.near(point, Double.MAX_VALUE).filterNot(DropActions::isMuted)
            }
        }
    }

    private fun hide(shown: Shown) {
        shown.viewers.forEach { viewer -> players.forPlayer(viewer) { viewer.hideBossBar(shown.bar) } }
    }

    private fun text(
        tree: MapNode,
        key: String,
    ): String? = (tree.entries[key]?.value as? ScalarNode)?.value

    private fun overlay(style: String?): BossBar.Overlay =
        when (style) {
            "notched_6" -> BossBar.Overlay.NOTCHED_6
            "notched_10" -> BossBar.Overlay.NOTCHED_10
            "notched_12" -> BossBar.Overlay.NOTCHED_12
            "notched_20" -> BossBar.Overlay.NOTCHED_20
            else -> BossBar.Overlay.PROGRESS
        }

    private fun <E : Enum<E>> enumOf(
        name: String?,
        default: BossBar.Color,
    ): BossBar.Color = BossBar.Color.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: default

    private class Shown(
        val drop: ActiveDrop,
        val template: NotifyTemplate,
        val bar: BossBar,
        val values: ActionValues,
    ) {
        var viewers: List<Player> = emptyList()
    }
}

private fun countdownProgress(
    state: DropState,
    now: Long,
): Float {
    val deadline = state.deadline ?: return 1f
    val duration = (deadline - state.since).coerceAtLeast(1)
    return ((deadline - now).toDouble() / duration).coerceIn(0.0, 1.0).toFloat()
}
