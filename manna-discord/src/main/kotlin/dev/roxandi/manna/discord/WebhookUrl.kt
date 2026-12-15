// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

/** Webhook addresses are secrets: they never reach a log in full (R-DSC-01). */
public object WebhookUrl {
    private val TOKEN = Regex("""(/webhooks/\d+/)[^/?#\s]+""")

    /** Replaces the token after the id of a webhook with four stars. */
    public fun mask(text: String): String = TOKEN.replace(text) { it.groupValues[1] + "****" }
}
