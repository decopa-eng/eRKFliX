package dev.jdtech.jellyfin.player.local.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** Independently accepted constant-offset estimate, on an original subtitle timeline. */
internal data class SubtitleDelayAnchor(
    val centerMs: Long,
    val alignment: SubtitleAlignment,
)

/** Linear delay proposal within the measured span only. Positive delay moves a cue later. */
internal data class SubtitleDriftProposal(
    val firstMs: Long,
    val lastMs: Long,
    val firstDelayMs: Double,
    val driftPpm: Double,
    val maxResidualMs: Double,
) {
    fun correctedTimeMs(originalMs: Long): Long? {
        if (originalMs !in firstMs..lastMs) return null
        val corrected = originalMs + firstDelayMs + (originalMs - firstMs) * driftPpm / 1_000_000.0
        return corrected.takeIf { it.isFinite() && it >= 0 }?.roundToLong()
    }
}

/**
 * Experimental affine fit over independent, verified speech/subtitle alignment windows.
 * Reject uncertain, conflicting, clustered and near-constant anchors; no extrapolation.
 * Thresholds are conservative synthetic-fixture defaults, not validated speech accuracy.
 */
internal object SubtitleDriftAlignment {
    fun estimate(anchors: List<SubtitleDelayAnchor>): SubtitleDriftProposal? {
        if (anchors.size !in 3..16) return null
        if (anchors.any {
            it.centerMs !in 0L..43_200_000L ||
                it.alignment.delayMs !in -30_000..30_000 ||
                !it.alignment.overlapScore.isFinite() || it.alignment.overlapScore !in 0.62..1.0 ||
                !it.alignment.peakMargin.isFinite() || it.alignment.peakMargin !in 0.08..1.0 ||
                it.alignment.peakMargin > it.alignment.overlapScore
        }) return null
        val ordered = anchors.sortedBy { it.centerMs }
        val first = ordered.first().centerMs
        val last = ordered.last().centerMs
        val span = last - first
        if (span < 120_000 || ordered.zipWithNext().any { (a, b) -> b.centerMs - a.centerMs < 30_000 }) return null

        val x = ordered.map { (it.centerMs - first).toDouble() }
        val y = ordered.map { it.alignment.delayMs.toDouble() }
        val mx = x.average()
        val my = y.average()
        val variance = x.sumOf { (it - mx) * (it - mx) }
        if (variance <= 0) return null
        val slope = x.indices.sumOf { (x[it] - mx) * (y[it] - my) } / variance
        val intercept = my - slope * mx
        val residual = x.indices.maxOf { abs(y[it] - (intercept + slope * x[it])) }
        // Prefer the constant-offset estimator for small changes. Reject large
        // conversion ratios and inconsistent evidence rather than guessing.
        if (abs(slope) > 0.005 || abs(slope * span) < 500.0 || residual > 250.0 ||
            abs(intercept) > 30_000 || abs(intercept + slope * span) > 30_000) return null
        if (first + intercept < 0) return null
        return SubtitleDriftProposal(first, last, intercept, slope * 1_000_000, residual)
    }
}
