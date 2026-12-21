package net.msukanen.buttonpoke

import kotlin.math.abs
import kotlin.math.sqrt

/** An image as ARGB pixels, plus its luminance. No Android types, so it can be tested on the JVM. */
class Img(val w: Int, val h: Int, val argb: IntArray) {
    val gray = IntArray(w * h) {
        val p = argb[it]
        (77 * (p shr 16 and 255) + 150 * (p shr 8 and 255) + 29 * (p and 255)) shr 8
    }

    /** Box-filtered luminance at 1/f size. */
    fun shrink(f: Int): Plane {
        val sw = w / f
        val sh = h / f
        val out = IntArray(sw * sh)
        for (y in 0 until sh * f) for (x in 0 until sw * f) out[(y / f) * sw + x / f] += gray[y * w + x]
        for (i in out.indices) out[i] /= f * f
        return Plane(sw, sh, out)
    }
}

class Plane(val w: Int, val h: Int, val v: IntArray)

/** Search limits for the match's top-left corner, inclusive. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

data class Match(val x: Int, val y: Int, val score: Double, val colorDiff: Double)

object Matcher {
    const val MIN_SCORE = 0.90
    const val MAX_COLOR_DIFF = 24.0
    private const val CANDIDATES = 12
    private const val SAMPLES = 4000

    /** A template without any detail matches every flat surface, so it is unusable. */
    fun hasDetail(t: Img): Boolean {
        val mean = t.gray.average()
        return t.gray.sumOf { (it - mean) * (it - mean) } / t.gray.size > 25.0
    }

    /** Best place in [area] that looks like [t], or null if nothing is similar enough. */
    fun find(screen: Img, t: Img, area: Area = Area(0, 0, screen.w, screen.h)): Match? {
        val left = area.left.coerceAtLeast(0)
        val top = area.top.coerceAtLeast(0)
        val right = area.right.coerceAtMost(screen.w - t.w)
        val bottom = area.bottom.coerceAtMost(screen.h - t.h)
        if (left > right || top > bottom) return null

        // Coarse pass on shrunken images, then refine the best candidates at full size.
        val f = (minOf(t.w, t.h) / 16).coerceIn(1, 6)
        val s = screen.shrink(f)
        val st = t.shrink(f)
        val coarse = Template(Plane(st.w, st.h, st.v), s.w, 1)
        val best = ArrayList<Triple<Double, Int, Int>>()
        for (y in top / f..minOf(bottom / f, s.h - st.h)) {
            for (x in left / f..minOf(right / f, s.w - st.w)) {
                val score = coarse.score(s.v, y * s.w + x)
                if (best.size == CANDIDATES && score <= best.last().first) continue
                // Keep only the strongest of neighbouring hits.
                val near = best.indexOfFirst { abs(it.second - x) <= 2 && abs(it.third - y) <= 2 }
                if (near >= 0) {
                    if (best[near].first >= score) continue
                    best.removeAt(near)
                }
                var i = 0
                while (i < best.size && best[i].first >= score) i++
                best.add(i, Triple(score, x, y))
                if (best.size > CANDIDATES) best.removeAt(best.size - 1)
            }
        }

        val step = sqrt(t.w * t.h / SAMPLES.toDouble()).toInt().coerceAtLeast(1)
        val fine = Template(Plane(t.w, t.h, t.gray), screen.w, step)
        var found: Match? = null
        for ((_, cx, cy) in best) {
            for (y in maxOf(top, cy * f - f)..minOf(bottom, cy * f + f)) {
                for (x in maxOf(left, cx * f - f)..minOf(right, cx * f + f)) {
                    val score = fine.score(screen.gray, y * screen.w + x)
                    if (score < MIN_SCORE || score <= (found?.score ?: 0.0)) continue
                    // Correlation ignores colour and brightness; this rejects greyed-out or recoloured lookalikes.
                    val diff = colorDiff(screen, t, x, y, step)
                    if (diff <= MAX_COLOR_DIFF) found = Match(x, y, score, diff)
                }
            }
        }
        return found
    }

    private fun colorDiff(screen: Img, t: Img, x: Int, y: Int, step: Int): Double {
        var sum = 0L
        var n = 0
        for (ty in 0 until t.h step step) for (tx in 0 until t.w step step) {
            val a = screen.argb[(y + ty) * screen.w + x + tx]
            val b = t.argb[ty * t.w + tx]
            sum += abs((a shr 16 and 255) - (b shr 16 and 255)) +
                abs((a shr 8 and 255) - (b shr 8 and 255)) +
                abs((a and 255) - (b and 255))
            n += 3
        }
        return sum.toDouble() / n
    }

    /** Zero-mean normalized cross-correlation against an image of width [stride]. */
    private class Template(t: Plane, stride: Int, step: Int) {
        private val offsets: IntArray
        private val values: DoubleArray
        private val norm: Double

        init {
            val off = ArrayList<Int>()
            val raw = ArrayList<Int>()
            for (y in 0 until t.h step step) for (x in 0 until t.w step step) {
                off.add(y * stride + x)
                raw.add(t.v[y * t.w + x])
            }
            val mean = raw.average()
            offsets = off.toIntArray()
            values = DoubleArray(raw.size) { raw[it] - mean }
            norm = sqrt(values.sumOf { it * it })
        }

        fun score(img: IntArray, origin: Int): Double {
            var sum = 0L
            var sq = 0L
            var cross = 0.0
            for (i in offsets.indices) {
                val p = img[origin + offsets[i]]
                sum += p
                sq += p * p
                cross += values[i] * p
            }
            val variance = sq - sum.toDouble() * sum / offsets.size
            return if (variance <= 0 || norm == 0.0) 0.0 else cross / (norm * sqrt(variance))
        }
    }
}
