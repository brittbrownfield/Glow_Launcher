package com.glowlauncher.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lifts an app's logo off its background so it can sit on black, the way iOS draws dark icons: colorful logos keep
 * their colors, white logos take the color that was behind them, and black logos turn white.
 *
 * Pictures are square, ARGB, row by row, showing just what the round tile shows.
 */
object DarkIcon {
    /** How many pixels wide a blended edge can be, each way. */
    private const val EDGE = 2
    /** This many loose details in one closed-in area make it a face or a drawing, not a hole in a logo. */
    private const val DRAWING_DETAILS = 8

    /** Null when there's no logo to lift, like a photo or a busy pattern. The result is see-through around the logo. */
    fun lift(flat: IntArray, size: Int, background: IntArray? = null, foreground: IntArray? = null): IntArray? {
        val layered = if (background != null && foreground != null) fromLayers(background, foreground, size) else null
        return layered ?: fromPicture(flat, size)
    }

    private fun fromLayers(background: IntArray, foreground: IntArray, size: Int): IntArray? {
        // A background with a drawing on it is part of the picture, not something to take away.
        if (background.any { it ushr 24 < 250 } || smoothFit(background, size, wholePicture = true) == null) return null
        val logo = IntArray(foreground.size) { i ->
            val p = foreground[i]
            withAlpha(p, (p ushr 24) * ramp(distance(p, background[i]), 18f, 60f))
        }
        softenEdges(logo, foreground, background, size)
        keepDrawings(logo, background, size)
        return recolor(logo, background, size)
    }

    private fun fromPicture(flat: IntArray, size: Int): IntArray? {
        val behind = smoothFit(flat, size, wholePicture = false) ?: return null
        val logo = IntArray(flat.size) { i ->
            val p = flat[i]
            withAlpha(p, (p ushr 24) * ramp(distance(p, behind[i]), 18f, 60f))
        }
        softenEdges(logo, flat, behind, size)
        keepDrawings(logo, behind, size)
        return recolor(logo, behind, size)
    }

    /**
     * Where the logo meets its background the picture blends the two, which would show as a pale outline on black.
     * Those pixels become the logo's color next to them, as see-through as they were blended.
     */
    private fun softenEdges(logo: IntArray, picture: IntArray, background: IntArray, size: Int) {
        val far = FloatArray(picture.size) { if (picture[it] ushr 24 < 250) -1f else distance(picture[it], background[it]) }
        for (y in EDGE until size - EDGE) for (x in EDGE until size - EDGE) {
            val i = y * size + x
            if (far[i] <= 0f) continue
            var best = i
            var touchesBackground = false
            for (dy in -EDGE..EDGE) for (dx in -EDGE..EDGE) {
                val j = i + dy * size + dx
                if (far[j] > far[best]) best = j
                if (far[j] in 0f..18f) touchesBackground = true
            }
            // Anything fainter is unevenness in the background, not an edge.
            if (!touchesBackground || best == i || far[best] < 60f) continue
            val a = far[i] / far[best]
            val blend = mix(background[i], picture[best], a)
            if (distance(blend, picture[i]) < 24f) logo[i] = withAlpha(picture[best], 255f * a)
        }
    }

    /**
     * A white face on a white background would be cut out with it, leaving eyes and a mouth on black. When a closed-in
     * light area is full of loose details, such areas get their color back.
     */
    private fun keepDrawings(logo: IntArray, background: IntArray, size: Int) {
        val behind = background.average()
        if (!isNeutral(behind) || light(behind) < 0.75f) return
        val r = size / 2f
        fun inCircle(i: Int): Boolean {
            val dx = i % size + 0.5f - r
            val dy = i / size + 0.5f - r
            return dx * dx + dy * dy < (r - 1f) * (r - 1f)
        }
        val solid = BooleanArray(logo.size) { logo[it] ushr 24 >= 128 }
        val part = IntArray(logo.size) { if (inCircle(it)) 0 else -1 }
        val queue = IntArray(logo.size)
        val closed = HashSet<Int>()
        val details = HashMap<Int, Int>()
        val areas = HashMap<Int, Int>()
        var id = 0
        // Spread through each empty area, then each piece of logo, noting which single area a piece is loose in.
        for (wantSolid in listOf(false, true)) for (start in logo.indices) {
            if (part[start] != 0 || solid[start] != wantSolid) continue
            id++
            var head = 0
            var tail = 0
            queue[tail++] = start
            part[start] = id
            var touchesRim = false
            var neighbor = 0
            var neighbors = 0
            while (head < tail) {
                val i = queue[head++]
                for (step in intArrayOf(-1, 1, -size, size)) {
                    val j = i + step
                    if (j !in logo.indices || part[j] == -1) {
                        touchesRim = true
                    } else if (solid[j] == wantSolid) {
                        if (part[j] == 0) { part[j] = id; queue[tail++] = j }
                    } else if (wantSolid && part[j] != neighbor) {
                        neighbor = part[j]
                        neighbors++
                    }
                }
            }
            if (!wantSolid) {
                areas[id] = tail
                if (!touchesRim) closed += id
            } else if (!touchesRim && neighbors == 1 && neighbor in closed && tail >= 3) {
                details[neighbor] = (details[neighbor] ?: 0) + 1
            }
        }
        val found = details.any { (area, count) -> count >= DRAWING_DETAILS && areas.getValue(area) > logo.size * 0.03f }
        if (!found) return
        val filled = BooleanArray(logo.size) { part[it] in closed }
        for (i in logo.indices) {
            val alpha = logo[i] ushr 24
            // The logo's soft edges facing a filled area blend into it rather than into black.
            val facesFill = !filled[i] && solid[i] && alpha < 255 && (1..EDGE).any { d ->
                intArrayOf(-d, d, -d * size, d * size).any { filled.getOrElse(i + it) { false } }
            }
            if (filled[i] || facesFill) logo[i] = mix(background[i], logo[i], alpha / 255f)
        }
    }

    private fun recolor(logo: IntArray, background: IntArray, size: Int): IntArray? {
        var solid = 0
        var white = 0
        var dim = 0
        var area = 0
        eachInCircle(size, 0f, 1f) { i ->
            area++
            val p = logo[i]
            if (p ushr 24 >= 128) {
                solid++
                if (isNeutral(p) && light(p) > 0.75f) white++
                if (light(p) < 0.24f) dim++
            }
        }
        if (solid < area * 0.015f || solid > area * 0.93f) return null
        val takeColor = white >= solid * 0.8f && background.average().let { !isNeutral(it) }
        val lift = dim >= solid * 0.15f
        return IntArray(logo.size) { i ->
            val p = logo[i]
            when {
                p ushr 24 == 0 -> 0
                takeColor && isNeutral(p) && light(p) > 0.5f -> withAlpha(brighten(background[i], 0.80f), (p ushr 24).toFloat())
                lift && light(p) < 0.45f -> withAlpha(if (isNeutral(p)) invert(p) else brighten(p, 0.72f), (p ushr 24).toFloat())
                else -> p
            }
        }
    }

    /** The plain color or even gradient behind a picture, judged by its rim (or all of it), or null if it has neither. */
    private fun smoothFit(px: IntArray, size: Int, wholePicture: Boolean): IntArray? {
        val spots = ArrayList<Int>()
        var clear = 0
        eachInCircle(size, if (wholePicture) 0f else 0.84f, 0.95f) { i ->
            if (px[i] ushr 24 < 250) clear++ else if (!wholePicture || i % 3 == 0) spots += i
        }
        if (spots.size < 50 || clear > spots.size / 10) return null
        var kept: List<Int> = spots
        var fit = planes(px, kept, size)
        // A logo that reaches the rim pulls the first fit off; fit again without the spots that disagree.
        repeat(3) {
            val near = spots.filter { distance(px[it], at(fit, it, size)) < 48f }
            if (near.size < 50) return null
            kept = near
            fit = planes(px, kept, size)
        }
        val agree = spots.count { distance(px[it], at(fit, it, size)) < 26f }
        if (agree < spots.size * 0.78f) return null
        return IntArray(px.size) { at(fit, it, size) }
    }

    /** Least-squares a + bx + cy for each of red, green and blue. */
    private fun planes(px: IntArray, spots: List<Int>, size: Int): Array<DoubleArray> {
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        val v = DoubleArray(3); val vx = DoubleArray(3); val vy = DoubleArray(3)
        for (i in spots) {
            val x = (i % size).toDouble() / size; val y = (i / size).toDouble() / size
            sx += x; sy += y; sxx += x * x; syy += y * y; sxy += x * y
            for (c in 0..2) { val k = channel(px[i], c); v[c] += k; vx[c] += k * x; vy[c] += k * y }
        }
        val n = spots.size.toDouble()
        val cxx = sxx - sx * sx / n; val cyy = syy - sy * sy / n; val cxy = sxy - sx * sy / n
        val det = cxx * cyy - cxy * cxy
        return Array(3) { c ->
            val cvx = vx[c] - v[c] * sx / n; val cvy = vy[c] - v[c] * sy / n
            val b = if (abs(det) < 1e-6) 0.0 else (cvx * cyy - cvy * cxy) / det
            val d = if (abs(det) < 1e-6) 0.0 else (cvy * cxx - cvx * cxy) / det
            doubleArrayOf((v[c] - b * sx - d * sy) / n, b, d)
        }
    }

    private fun at(fit: Array<DoubleArray>, i: Int, size: Int): Int {
        val x = (i % size).toDouble() / size; val y = (i / size).toDouble() / size
        fun ch(c: Int) = (fit[c][0] + fit[c][1] * x + fit[c][2] * y).roundToInt().coerceIn(0, 255)
        return argb(255, ch(0), ch(1), ch(2))
    }

    private inline fun eachInCircle(size: Int, from: Float, to: Float, action: (Int) -> Unit) {
        val r = size / 2f
        val inner = from * r * from * r
        val outer = to * r * to * r
        for (y in 0 until size) for (x in 0 until size) {
            val dx = x + 0.5f - r; val dy = y + 0.5f - r
            val d = dx * dx + dy * dy
            if (d >= inner && d <= outer) action(y * size + x)
        }
    }

    private fun IntArray.average(): Int {
        val sum = LongArray(3)
        forEach { p -> for (c in 0..2) sum[c] += channel(p, c) }
        return argb(255, (sum[0] / size).toInt(), (sum[1] / size).toInt(), (sum[2] / size).toInt())
    }

    private fun channel(p: Int, c: Int) = (p shr (16 - 8 * c)) and 0xFF
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun withAlpha(p: Int, a: Float) = (a.toInt().coerceIn(0, 255) shl 24) or (p and 0xFFFFFF)
    private fun ramp(v: Float, from: Float, to: Float) = ((v - from) / (to - from)).coerceIn(0f, 1f)
    private fun light(p: Int) = (channel(p, 0) * 0.299f + channel(p, 1) * 0.587f + channel(p, 2) * 0.114f) / 255f
    private fun peak(p: Int) = max(channel(p, 0), max(channel(p, 1), channel(p, 2)))
    private fun isNeutral(p: Int) = peak(p).let { m -> m - min(channel(p, 0), min(channel(p, 1), channel(p, 2))) < 28 + m * 0.06f }
    private fun invert(p: Int) = (0xFFFFFF - (p and 0xFFFFFF)) or (p and (0xFF shl 24))

    private fun distance(p: Int, q: Int): Float {
        var d = 0
        for (c in 0..2) (channel(p, c) - channel(q, c)).let { d += it * it }
        return sqrt(d.toFloat())
    }

    private fun mix(from: Int, to: Int, a: Float): Int {
        fun ch(c: Int) = (channel(from, c) + (channel(to, c) - channel(from, c)) * a).toInt()
        return argb(255, ch(0), ch(1), ch(2))
    }

    /** The same color, bright enough to read on black. */
    private fun brighten(p: Int, least: Float): Int {
        val m = peak(p)
        if (m >= least * 255) return p
        val k = least * 255 / max(m, 1)
        fun ch(c: Int) = (channel(p, c) * k).toInt().coerceIn(0, 255)
        return argb(255, ch(0), ch(1), ch(2))
    }
}
