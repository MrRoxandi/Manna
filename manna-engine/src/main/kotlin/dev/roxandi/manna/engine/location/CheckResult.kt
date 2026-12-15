// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

/** The answer of the checks of R-LOC-02 for one candidate: the point to place the crate on, or the rejection. */
internal sealed class CheckResult {
    data class Passed(
        val location: SampledLocation,
    ) : CheckResult()

    data class Rejected(
        val reason: RejectionReason,
    ) : CheckResult()
}
