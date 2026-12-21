package net.msukanen.buttonpoke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class MatcherTest {
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    /** Flat background with some random blocks, so there is something to be confused by. */
    private fun screen(): IntArray {
        val px = IntArray(W * H) { rgb(230, 230, 230) }
        val rnd = Random(1)
        repeat(60) { block(px, rnd.nextInt(W - 40), rnd.nextInt(H - 40), 40, 40, rnd.nextInt() or (255 shl 24)) }
        return px
    }

    private fun block(px: IntArray, x: Int, y: Int, w: Int, h: Int, c: Int) {
        for (j in y until y + h) for (i in x until x + w) px[j * W + i] = c
    }

    private fun button(px: IntArray, x: Int, y: Int, fill: Int) {
        block(px, x, y, 120, 60, fill)
        for (k in 0 until 5) block(px, x + 15 + k * 20, y + 18 + (k % 2) * 6, 10, 20, rgb(255, 255, 255))
    }

    private fun crop(px: IntArray, x: Int, y: Int, w: Int, h: Int) =
        Img(w, h, IntArray(w * h) { px[(y + it / w) * W + x + it % w] })

    private val template = screen().also { button(it, 100, 100, rgb(30, 90, 200)) }.let { crop(it, 100, 100, 120, 60) }

    private fun frame(x: Int, y: Int, fill: Int) = Img(W, H, screen().also { button(it, x, y, fill) })

    @Test
    fun findsTheTargetWherever() {
        for ((x, y) in listOf(0 to 0, 217 to 433, W - 120 to H - 60, 101 to 307)) {
            val m = Matcher.find(frame(x, y, rgb(30, 90, 200)), template)!!
            assertEquals(x to y, m.x to m.y)
        }
    }

    @Test
    fun ignoresAScreenWithoutIt() = assertNull(Matcher.find(Img(W, H, screen()), template))

    @Test
    fun ignoresARecolouredLookalike() = assertNull(Matcher.find(frame(200, 300, rgb(150, 150, 150)), template))

    @Test
    fun respectsTheSearchArea() =
        assertNull(Matcher.find(frame(200, 500, rgb(30, 90, 200)), template, Area(0, 0, 100, 100)))

    private companion object {
        const val W = 540
        const val H = 960
    }
}
