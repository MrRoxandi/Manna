// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

import dev.roxandi.quill.testkit.FixtureLoader
import dev.roxandi.quill.testkit.Fixtures
import java.nio.file.Path

/**
 * The English reference configs of `docs/examples`, read through Quill's [FixtureLoader].
 *
 * The testkit also ships a copy of those files under `examples/` (kept equal to `docs/examples` by the
 * `syncExamples` task) for consumers whose working directory is not a Manna module.
 */
public object MannaFixtures {
    /** Every example by its path relative to `docs/examples`, such as `drops/common.yml`, to its text. */
    public fun all(): Map<String, String> = FixtureLoader.all()

    /** The text of the example at `path`, such as `drops/common.yml`. */
    public fun text(path: String): String = FixtureLoader.text(path)

    /** The examples of [root], such as a checkout of this repository in another folder; see Q-16. */
    public fun at(root: Path): Fixtures = FixtureLoader.at(root)
}
