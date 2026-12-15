// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.carrier

import net.kyori.adventure.text.Component
import org.bukkit.Color
import org.bukkit.entity.Display
import org.bukkit.entity.EntityType
import org.bukkit.entity.TextDisplay
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.DisplayMock
import java.util.UUID

/** MockBukkit 4.40 has no text display; this one keeps what the carriers set. */
@Suppress("TooManyFunctions")
internal class TextDisplayMock(
    server: ServerMock,
) : DisplayMock(server, UUID.randomUUID()),
    TextDisplay {
    private var text: Component = Component.empty()
    private var billboard = Display.Billboard.FIXED
    private var seeThrough = false
    private var shadowed = false
    private var defaultBackground = false
    private var lineWidth = 200
    private var opacity: Byte = -1
    private var background: Color? = null
    private var alignment = TextDisplay.TextAlignment.CENTER

    override fun getType(): EntityType = EntityType.TEXT_DISPLAY

    override fun getBillboard(): Display.Billboard = billboard

    override fun setBillboard(billboard: Display.Billboard) {
        this.billboard = billboard
    }

    override fun text(): Component = text

    override fun text(text: Component?) {
        this.text = text ?: Component.empty()
    }

    @Deprecated("Deprecated in Java")
    override fun getText(): String? = null

    @Deprecated("Deprecated in Java")
    override fun setText(text: String?) = Unit

    override fun getLineWidth(): Int = lineWidth

    override fun setLineWidth(width: Int) {
        lineWidth = width
    }

    override fun getBackgroundColor(): Color? = background

    override fun setBackgroundColor(color: Color?) {
        background = color
    }

    override fun getTextOpacity(): Byte = opacity

    override fun setTextOpacity(opacity: Byte) {
        this.opacity = opacity
    }

    override fun isShadowed(): Boolean = shadowed

    override fun setShadowed(shadow: Boolean) {
        shadowed = shadow
    }

    override fun isSeeThrough(): Boolean = seeThrough

    override fun setSeeThrough(seeThrough: Boolean) {
        this.seeThrough = seeThrough
    }

    override fun isDefaultBackground(): Boolean = defaultBackground

    override fun setDefaultBackground(defaultBackground: Boolean) {
        this.defaultBackground = defaultBackground
    }

    override fun getAlignment(): TextDisplay.TextAlignment = alignment

    override fun setAlignment(alignment: TextDisplay.TextAlignment) {
        this.alignment = alignment
    }
}
