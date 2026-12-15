// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

/**
 * Writes a [DiscordMessage] as the JSON of a webhook request, cut to the limits of Discord (R-DSC-10) and with
 * `allowed_mentions` that only allow the roles of the message (R-DSC-08).
 */
public object DiscordJson {
    private const val TITLE = 256
    private const val DESCRIPTION = 4096
    private const val FIELD_NAME = 256
    private const val FIELD_VALUE = 1024
    private const val FIELDS = 25
    private const val FOOTER = 2048
    private const val CONTENT = 2000
    private const val TOTAL = 6000
    private const val ELLIPSIS = "…"
    private const val HEX_DIGITS = 4
    private const val HEX_RADIX = 16

    /** The message cut to the limits; [onCut] hears each cut as `MN-DSC-003` text. */
    public fun fit(
        message: DiscordMessage,
        onCut: (String) -> Unit = {},
    ): DiscordMessage {
        val cut = { what: String, text: String?, limit: Int -> text?.let { clip(what, it, limit, onCut) } }
        val embed = message.embed
        val fitted =
            embed?.copy(
                title = cut("title", embed.title, TITLE),
                description = cut("description", embed.description, DESCRIPTION),
                footer = cut("footer", embed.footer, FOOTER),
                fields =
                    embed.fields.take(FIELDS).map {
                        it.copy(
                            name = clip("field name", it.name, FIELD_NAME, onCut),
                            value = clip("field value", it.value, FIELD_VALUE, onCut),
                        )
                    },
            )
        if (embed != null && embed.fields.size > FIELDS) onCut("embed fields: ${embed.fields.size} cut to $FIELDS")
        return message.copy(content = cut("content", message.content, CONTENT), embed = fitted?.within(onCut))
    }

    // The embed as a whole may hold 6000 characters: the description gives way first, then the last fields.
    private fun Embed.within(onCut: (String) -> Unit): Embed {
        if (size() <= TOTAL) return this
        onCut("embed: ${size()} characters cut to $TOTAL")
        var result = this
        description?.let { text ->
            val keep = (text.length - (size() - TOTAL)).coerceAtLeast(1)
            result = result.copy(description = text.take(keep - 1) + ELLIPSIS)
        }
        while (result.size() > TOTAL &&
            result.fields.isNotEmpty()
        ) {
            result = result.copy(fields = result.fields.dropLast(1))
        }
        return result
    }

    private fun Embed.size(): Int =
        (title?.length ?: 0) + (description?.length ?: 0) + (footer?.length ?: 0) +
            fields.sumOf { it.name.length + it.value.length }

    private fun clip(
        what: String,
        text: String,
        limit: Int,
        onCut: (String) -> Unit,
    ): String {
        if (text.length <= limit) return text
        onCut("$what: ${text.length} characters cut to $limit")
        return text.take(limit - 1) + ELLIPSIS
    }

    /** The body of the request for [message], already cut by [fit]. */
    public fun write(message: DiscordMessage): String =
        obj(
            listOfNotNull(
                message.content?.let { "content" to quote(it) },
                message.username?.let { "username" to quote(it) },
                message.avatarUrl?.let { "avatar_url" to quote(it) },
                message.embed?.let { "embeds" to "[" + embed(it) + "]" },
                "allowed_mentions" to
                    obj(
                        listOf(
                            "parse" to "[]",
                            "roles" to message.mentionRoles.joinToString(",", "[", "]") { quote(it) },
                        ),
                    ),
            ),
        )

    private fun embed(embed: Embed): String =
        obj(
            listOfNotNull(
                embed.title?.let { "title" to quote(it) },
                embed.description?.let { "description" to quote(it) },
                embed.color?.let { "color" to it.toString() },
                embed.url?.let { "url" to quote(it) },
                embed.thumbnail?.let { "thumbnail" to obj(listOf("url" to quote(it))) },
                embed.image?.let { "image" to obj(listOf("url" to quote(it))) },
                embed.fields.takeIf { it.isNotEmpty() }?.let { fields ->
                    "fields" to
                        fields.joinToString(",", "[", "]") {
                            obj(
                                listOf(
                                    "name" to quote(it.name),
                                    "value" to quote(it.value),
                                    "inline" to it.inline.toString(),
                                ),
                            )
                        }
                },
                embed.footer?.let { "footer" to obj(listOf("text" to quote(it))) },
                embed.timestamp?.let { "timestamp" to quote(it) },
            ),
        )

    private fun obj(entries: List<Pair<String, String>>): String =
        entries.joinToString(",", "{", "}") { (key, value) -> "${quote(key)}:$value" }

    /** A JSON string literal. */
    public fun quote(text: String): String =
        buildString {
            append('"')
            for (char in text) {
                when {
                    char == '"' -> append("\\\"")
                    char == '\\' -> append("\\\\")
                    char == '\n' -> append("\\n")
                    char == '\r' -> append("\\r")
                    char == '\t' -> append("\\t")
                    char < ' ' -> append("\\u" + char.code.toString(HEX_RADIX).padStart(HEX_DIGITS, '0'))
                    else -> append(char)
                }
            }
            append('"')
        }
}
