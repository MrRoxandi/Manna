// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

/** A field of an embed. */
public data class EmbedField(
    public val name: String,
    public val value: String,
    public val inline: Boolean = false,
)

/** An embed (R-DSC-02); [color] is an RGB number. */
public data class Embed(
    public val title: String? = null,
    public val description: String? = null,
    public val color: Int? = null,
    public val url: String? = null,
    public val thumbnail: String? = null,
    public val image: String? = null,
    public val fields: List<EmbedField> = emptyList(),
    public val footer: String? = null,
    /** An ISO-8601 moment. */
    public val timestamp: String? = null,
)

/** One webhook message: what [DiscordJson] turns into the request body. */
public data class DiscordMessage(
    public val content: String? = null,
    public val username: String? = null,
    public val avatarUrl: String? = null,
    public val embed: Embed? = null,
    /** The roles to ping; `@everyone` and `@here` are never allowed (R-DSC-08). */
    public val mentionRoles: List<String> = emptyList(),
)
