package com.example.bossscheduler.vision

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class MatchResult(
    val centerX: Int,
    val centerY: Int,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val confidence: Float
)

/**
 * Pure-Kotlin coarse-to-fine template matcher (no native OpenCV dependency required).
 * Uses mean normalized RGB similarity score in [0f, 1f].
 */
object TemplateMatcher {

    /**
     * Searches [screen] for [template]. Returns the best [MatchResult] whose confidence is >= [threshold],
     * or null if no region matches well enough.
     */
    fun findTemplate(
        screen: Bitmap,
        template: Bitmap,
        threshold: Float = 0.85f
    ): MatchResult? {
        val sw = screen.width
        val sh = screen.height
        val tw = template.width
        val th = template.height
        if (tw < 8 || th < 8 || tw > sw || th > sh) return null

        val screenPixels = IntArray(sw * sh)
        val tplPixels = IntArray(tw * th)
        screen.getPixels(screenPixels, 0, sw, 0, 0, sw, sh)
        template.getPixels(tplPixels, 0, tw, 0, 0, tw, th)

        // Stage 1: coarse search (stride 4 in screen, sample every 3rd pixel in template)
        val coarseStride = 4
        val tplStep = max(2, min(tw, th) / 14)

        var bestScore = -1f
        var bestX = 0
        var bestY = 0

        val maxX = sw - tw
        val maxY = sh - th

        var y = 0
        while (y <= maxY) {
            var x = 0
            while (x <= maxX) {
                val score = computeSimilarity(
                    screenPixels = screenPixels,
                    screenWidth = sw,
                    tplPixels = tplPixels,
                    tplWidth = tw,
                    tplHeight = th,
                    offsetX = x,
                    offsetY = y,
                    sampleStep = tplStep,
                    minRequired = max(0f, threshold - 0.15f)
                )
                if (score > bestScore) {
                    bestScore = score
                    bestX = x
                    bestY = y
                }
                x += coarseStride
            }
            y += coarseStride
        }

        // Fast fail if coarse stage didn't even get close
        if (bestScore < max(0f, threshold - 0.18f)) {
            return null
        }

        // Stage 2: fine search around the best coarse hit
        val refineRadius = coarseStride + 2
        val startX = max(0, bestX - refineRadius)
        val endX = min(maxX, bestX + refineRadius)
        val startY = max(0, bestY - refineRadius)
        val endY = min(maxY, bestY + refineRadius)

        var refinedScore = -1f
        var refinedX = bestX
        var refinedY = bestY
        val fineStep = max(1, min(tw, th) / 24)

        for (ry in startY..endY) {
            for (rx in startX..endX) {
                val score = computeSimilarity(
                    screenPixels = screenPixels,
                    screenWidth = sw,
                    tplPixels = tplPixels,
                    tplWidth = tw,
                    tplHeight = th,
                    offsetX = rx,
                    offsetY = ry,
                    sampleStep = fineStep,
                    minRequired = max(0f, refinedScore)
                )
                if (score > refinedScore) {
                    refinedScore = score
                    refinedX = rx
                    refinedY = ry
                }
            }
        }

        return if (refinedScore >= threshold) {
            MatchResult(
                centerX = refinedX + tw / 2,
                centerY = refinedY + th / 2,
                left = refinedX,
                top = refinedY,
                width = tw,
                height = th,
                confidence = refinedScore
            )
        } else {
            null
        }
    }

    /**
     * Computes similarity in [0, 1] with early exit if the running error guarantees failure.
     */
    private fun computeSimilarity(
        screenPixels: IntArray,
        screenWidth: Int,
        tplPixels: IntArray,
        tplWidth: Int,
        tplHeight: Int,
        offsetX: Int,
        offsetY: Int,
        sampleStep: Int,
        minRequired: Float
    ): Float {
        val sampleCols = (tplWidth + sampleStep - 1) / sampleStep
        val sampleRows = (tplHeight + sampleStep - 1) / sampleStep
        val totalSamples = sampleCols * sampleRows
        if (totalSamples == 0) return 0f

        val maxAllowedDiff = ((1f - minRequired) * totalSamples * 765f).toLong()
        var diffSum = 0L

        var ty = 0
        while (ty < tplHeight) {
            val sRow = (offsetY + ty) * screenWidth + offsetX
            val tRow = ty * tplWidth
            var tx = 0
            while (tx < tplWidth) {
                val sp = screenPixels[sRow + tx]
                val tp = tplPixels[tRow + tx]

                val dr = abs(((sp shr 16) and 0xFF) - ((tp shr 16) and 0xFF))
                val dg = abs(((sp shr 8) and 0xFF) - ((tp shr 8) and 0xFF))
                val db = abs((sp and 0xFF) - (tp and 0xFF))
                diffSum += (dr + dg + db)

                if (diffSum > maxAllowedDiff) {
                    return 0f
                }
                tx += sampleStep
            }
            ty += sampleStep
        }

        val maxPossible = totalSamples * 765f
        return (1f - (diffSum.toFloat() / maxPossible)).coerceIn(0f, 1f)
    }
}
