package io.github.buwe.trashure.ui

/**
 * Excludes a function from Kover coverage.
 *
 * Reason: an exhaustive `when` over a sealed type makes the Kotlin compiler emit an unreachable
 * `throwNoWhenBranchMatchedException` (seen via javap), which no test can hit and Kover does not filter.
 *
 * Usage rule: only on functions whose single uncovered line is that compiler throw of an exhaustive
 * `when`, i.e. pure state-dispatcher Composables without further logic. Every new use needs a javap
 * proof in the review. Every rendered state stays covered by the UI tests.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class CoverageExcludedDispatch
