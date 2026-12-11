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
