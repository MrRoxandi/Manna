package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Server
import org.bukkit.entity.Player

/**
 * The boss bars of `notify` templates of type `bossbar` (R-NTF-03): shown to the `audience` of the template, its text
 * filled again every second while it is shown, removed by `bossbar_remove`, at `land` by the handler, or at the end.
 */
internal class Bossbars(
    private val server: Server,
    private val templates: Map<String, NotifyTemplate>,
    private val lang: Lang,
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

    /** Once a second: the text of every shown bar and who sees it. */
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
        val audience = audience(shown)
        (shown.viewers - audience.toSet()).forEach { it.hideBossBar(shown.bar) }
        audience.forEach { it.showBossBar(shown.bar) }
        shown.viewers = audience
    }

    // `world` (default), `all` without the muted players, or `radius:N` around the drop.
    private fun audience(shown: Shown): List<Player> {
        val point = shown.drop.point
        val world = server.getWorld(point.world)
        val audience = text(shown.template.tree, "audience") ?: "world"
        return when {
            audience == "all" -> {
                server.onlinePlayers.filterNot(DropActions::isMuted)
            }

            audience.startsWith("radius:") -> {
                val radius = audience.substringAfter(':').toDoubleOrNull() ?: 0.0
                world?.players.orEmpty().filter {
                    it.location.distance(org.bukkit.Location(world, point.x, point.y, point.z)) <= radius
                }
            }

            else -> {
                world?.players.orEmpty().filterNot(DropActions::isMuted)
            }
        }
    }

    private fun hide(shown: Shown) {
        shown.viewers.forEach { it.hideBossBar(shown.bar) }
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
