package com.stereoxr.depth3d.depth

/**
 * Exponential Moving Average (EMA) temporal smoother across consecutive depth frames.
 * Higher smoothing factor stabilizes flicker on live action video; lower factor keeps
 * fast-moving anime pans sharp and responsive.
 */
class DepthTemporalSmoother {
    private var previous: FloatArray? = null
    private var prevWidth: Int = 0
    private var prevHeight: Int = 0

    fun smooth(current: FloatArray, width: Int, height: Int, smoothingFactor: Float): FloatArray {
        val alpha = (1f - smoothingFactor.coerceIn(0f, 0.95f)).coerceIn(0.05f, 1f)
        val prev = previous
        if (prev == null || prevWidth != width || prevHeight != height || prev.size != current.size) {
            val copy = current.copyOf()
            previous = copy
            prevWidth = width
            prevHeight = height
            return copy
        }

        val invAlpha = 1f - alpha
        for (i in current.indices) {
            prev[i] = alpha * current[i] + invAlpha * prev[i]
        }
        return prev
    }

    fun reset() {
        previous = null
        prevWidth = 0
        prevHeight = 0
    }
}
