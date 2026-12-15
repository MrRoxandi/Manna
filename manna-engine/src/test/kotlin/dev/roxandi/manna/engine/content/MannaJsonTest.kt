// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.quill.core.MapEntry
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class MannaJsonTest {
    @Test
    @Tag("R-CFG-10")
    @Suppress("LongMethod", "StringShouldBeRawString")
    fun `the normalized json keeps types and escapes and writes no positions`() {
        val pos = SourcePos("drops/test.yml", 1, 1)
        val tree =
            MapNode(
                linkedMapOf(
                    "text" to entry("text", ScalarNode("he said \"hi\"\\\n\t\u0001", ScalarType.STRING, pos)),
                    "bool" to entry("bool", ScalarNode("true", ScalarType.BOOL, pos)),
                    "int" to entry("int", ScalarNode("1", ScalarType.INT, pos)),
                    "float" to entry("float", ScalarNode("0.5", ScalarType.FLOAT, pos)),
                    "nothing" to entry("nothing", ScalarNode("~", ScalarType.NULL, pos)),
                    "list" to
                        entry(
                            "list",
                            dev.roxandi.quill.core.ListNode(
                                listOf(ScalarNode("1", ScalarType.INT, pos), ScalarNode("two", ScalarType.STRING, pos)),
                                pos,
                            ),
                        ),
                    "map" to
                        entry(
                            "map",
                            MapNode(mapOf("inner" to entry("inner", ScalarNode("x", ScalarType.STRING, pos))), pos),
                        ),
                    "emptyMap" to entry("emptyMap", MapNode(emptyMap(), pos)),
                    "emptyList" to
                        entry(
                            "emptyList",
                            dev.roxandi.quill.core
                                .ListNode(emptyList(), pos),
                        ),
                ),
                pos,
            )
        val snapshot =
            MannaSnapshot(
                config = MannaConfig.defaults(),
                drops = emptyMap(),
                loot = emptyMap(),
                reveals = emptyMap(),
                schedules = emptyMap(),
                locations = emptyMap(),
                notify = emptyMap(),
                flares = emptyMap(),
                trees = mapOf("drops" to mapOf("test" to tree)),
            )

        MannaJson.document(snapshot) shouldBe
            """
            {
              "drops/test.yml": {
                "text": "he said \"hi\"\\\n\t\u0001",
                "bool": true,
                "int": 1,
                "float": 0.5,
                "nothing": null,
                "list": [
                  1,
                  "two"
                ],
                "map": {
                  "inner": "x"
                },
                "emptyMap": {},
                "emptyList": []
              }
            }

            """.trimIndent()
    }

    private fun entry(
        name: String,
        node: dev.roxandi.quill.core.RawNode,
    ) = MapEntry(ScalarNode(name, ScalarType.STRING, SourcePos("drops/test.yml", 1, 1)), node)
}
