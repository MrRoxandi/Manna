package dev.roxandi.manna.core.discord

import dev.roxandi.manna.core.action.ActionValues
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.storage.DiscordRow
import dev.roxandi.manna.discord.DiscordJson
import dev.roxandi.manna.discord.DiscordMessage
import dev.roxandi.manna.discord.Embed
import dev.roxandi.manna.discord.EmbedField
import dev.roxandi.manna.discord.HttpWebhookTransport
import dev.roxandi.manna.discord.WebhookJob
import dev.roxandi.manna.discord.WebhookOutcome
import dev.roxandi.manna.discord.WebhookQueue
import dev.roxandi.manna.discord.WebhookUrl
import dev.roxandi.manna.engine.domain.DiscordSettings
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.expr.ExprContext
import net.kyori.adventure.text.minimessage.MiniMessage
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The Discord side of `discord{embed, edit}` (R-DSC-02, R-DSC-03): renders the `discord_embed` template of a drop
 * on its values, queues it for the webhook and keeps the id of the live message of each drop, so the next call
 * edits it. What waits at the stop is written down and sent again at the start when it is younger than
 * `discord.stale_after` (R-DSC-07).
 */
internal class DiscordNotifier(
    private val templates: Map<String, NotifyTemplate>,
    private val settings: DiscordSettings,
    private val clock: Clock,
    /** A condition of the drop context, such as the `when` of a field. */
    private val test: (String, ExprContext) -> Boolean,
    private val save: (List<DiscordRow>) -> Unit,
    private val warn: (String) -> Unit,
    private val queue: WebhookQueue = defaultQueue(settings, warn),
) {
    private val ids = ConcurrentHashMap<String, String>()

    /** Sends the template [id] for [drop], or edits its live message when [edit] is true. */
    fun send(
        drop: ActiveDrop,
        id: String,
        edit: Boolean,
        values: ActionValues,
    ) {
        val template = templates[id]?.takeIf { it.type == NotifyType.DISCORD_EMBED }
        val name = template?.webhook
        val url = name?.let { settings.webhooks[it]?.reveal() }
        if (template == null || name == null || url == null) {
            warn("MN-DSC-001: no Discord template $id with a known webhook")
            return
        }
        val message = DiscordJson.fit(render(template, values)) { warn("MN-DSC-003: $id: $it") }
        val key = key(drop.id.value, name)
        queue.submit(
            WebhookJob(name, url, key, DiscordJson.write(message), edit, { ids[key] }) { outcome ->
                if (outcome is WebhookOutcome.Sent && outcome.messageId != null) {
                    ids[key] = outcome.messageId!!
                    save(listOf(DiscordRow(drop.id.value, name, outcome.messageId, null)))
                }
            },
        )
    }

    /** The live messages of the drops that were alive, and what did not get sent before the stop. */
    fun restore(rows: List<DiscordRow>) {
        val now = clock.nowMillis
        val stale = settings.staleAfter.millis
        rows.forEach { row ->
            val key = key(row.dropId, row.webhook)
            row.messageId?.let { ids[key] = it }
            val pending = row.pending ?: return@forEach
            val written = pending.substringBefore('\n').toLongOrNull() ?: return@forEach
            val url = settings.webhooks[row.webhook]?.reveal()
            if (url != null && now - written <= stale) {
                queue.submit(
                    WebhookJob(
                        row.webhook,
                        url,
                        key,
                        pending.substringAfter('\n'),
                        row.messageId != null,
                        { ids[key] },
                    ),
                )
            }
            save(listOf(row.copy(pending = null)))
        }
    }

    /** Writes down what waits and stops the queue. */
    fun stop() {
        val now = clock.nowMillis
        val rows =
            queue.pending().map { job ->
                val (dropId, webhook) = job.key!!.split(SEPARATOR, limit = 2)
                DiscordRow(dropId, webhook, ids[job.key], "$now\n${job.payload}")
            }
        save(rows)
        queue.close()
    }

    private fun key(
        dropId: String,
        webhook: String,
    ) = "$dropId$SEPARATOR$webhook"

    private fun render(
        template: NotifyTemplate,
        values: ActionValues,
    ): DiscordMessage {
        val tree = template.tree
        val embed = tree["embed"] as? MapNode
        val mention = tree["mention"] as? MapNode
        val ping =
            mention?.let { text(it["when"]) }?.let { test(it, values) } ?: (mention != null && mention["when"] == null)
        return DiscordMessage(
            content = text(tree["content"])?.let { plain(values, it) },
            username = text(tree["username"])?.let { plain(values, it) },
            avatarUrl = text(tree["avatar_url"])?.let { plain(values, it) },
            embed = embed?.let { embed(it, values) },
            mentionRoles = if (ping) roles(mention) else emptyList(),
        )
    }

    private fun embed(
        node: MapNode,
        values: ActionValues,
    ): Embed {
        val fill = { key: String -> text(node[key])?.let { plain(values, it) }?.takeIf { it.isNotEmpty() } }
        return Embed(
            title = fill("title"),
            description = fill("description"),
            color = fill("color")?.let(::color),
            url = fill("url"),
            thumbnail = fill("thumbnail"),
            image = fill("image"),
            fields = ((node["fields"] as? ListNode)?.items.orEmpty()).mapNotNull { field(it, values) },
            footer = fill("footer"),
            timestamp =
                if (text(node["timestamp"]) ==
                    "now"
                ) {
                    Instant.ofEpochMilli(clock.nowMillis).toString()
                } else {
                    null
                },
        )
    }

    private fun field(
        node: RawNode,
        values: ActionValues,
    ): EmbedField? {
        val map = node as? MapNode
        val condition = map?.let { text(it["when"]) }
        if (map == null || (condition != null && !test(condition, values))) return null
        return EmbedField(
            plain(values, text(map["name"]).orEmpty()),
            plain(values, text(map["value"]).orEmpty()),
            text(map["inline"]) == "true",
        )
    }

    // Names of the content carry MiniMessage tags for the game; Discord shows plain text.
    private fun plain(
        values: ActionValues,
        text: String,
    ): String = MiniMessage.miniMessage().stripTags(values.fill(text))

    private fun roles(mention: MapNode?): List<String> =
        ((mention?.get("roles") as? ListNode)?.items.orEmpty()).mapNotNull { text(it) }

    private fun text(node: RawNode?): String? = (node as? ScalarNode)?.value

    private fun color(text: String): Int? = text.removePrefix("#").toIntOrNull(HEX)

    internal companion object {
        const val SEPARATOR = "|"
        private const val HEX = 16
        private const val MILLIS = 1000.0

        fun defaultQueue(
            settings: DiscordSettings,
            warn: (String) -> Unit,
        ): WebhookQueue {
            val executor =
                Executors.newSingleThreadScheduledExecutor { task ->
                    Thread(task, "manna-discord").also {
                        it.isDaemon =
                            true
                    }
                }
            val rate = settings.rateLimit
            val interval = if (rate.amount > 0) (rate.per.millis / rate.amount).toLong() else 0L
            return WebhookQueue(
                HttpWebhookTransport(),
                executor,
                interval,
                warn = { warn(WebhookUrl.mask(it)) },
            )
        }

        /** The map link of `{discord.map_url}`: the placeholders of the address filled with the point of the drop. */
        fun mapUrl(
            template: String?,
            drop: ActiveDrop,
        ): String =
            template
                ?.replace("{world}", drop.point.world)
                ?.replace(
                    "{x}",
                    drop.point.x
                        .toInt()
                        .toString(),
                )?.replace(
                    "{z}",
                    drop.point.z
                        .toInt()
                        .toString(),
                ).orEmpty()
    }
}
