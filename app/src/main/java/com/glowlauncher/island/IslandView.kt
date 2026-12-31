package com.glowlauncher.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.compose.ui.graphics.toArgb
import com.glowlauncher.model.LiveKind
import com.glowlauncher.ui.theme.GlowTheme
import com.glowlauncher.ui.theme.GlowTokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws the island: a black capsule that grows out of the camera cutout, with a colored glow
 * behind it, and opens into cards made of the launcher's glass. Drawn on a plain canvas so it stays light enough to sit over other apps and can
 * still draw a single still frame on the always-on display.
 */
class IslandView(context: Context) : View(context) {

    private var geometry: IslandGeometry? = null
    private var visual: IslandVisual? = null

    private val from = RectF()
    private val rect = RectF()
    private val target = RectF()
    private var contentAlpha = 0f
    private var shapeAlpha = 0f
    private var glowLevel = 0f
    /** Kept while the island settles back to resting, so its light fades out in its own color. */
    private var lastGlow = 0
    /** Volume bar position on its way to the real level; below zero when it isn't showing. */
    private var shownLevel = -1f
    private var shownRinger = -1f
    private val sliderLevels = FloatArray(VolumeStream.entries.size) { -1f }
    private var shapeAnimator: ValueAnimator? = null
    private var glowAnimator: ValueAnimator? = null
    private var isClosing = false

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val serif = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, 500, false) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL); textSize = 14f * dp }
    private var body: StaticLayout? = null
    private var bodyFor = ""
    private var slideFor = ""
    private var slideFrom = 0L
    private val tint = Paint()
    private var tintFor = 0
    private var tintBottom = -1f
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowBlur = BlurMaskFilter(12f * dp, BlurMaskFilter.Blur.NORMAL)
    private val panelBlur = BlurMaskFilter(24f * dp, BlurMaskFilter.Blur.NORMAL)
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightBlur = BlurMaskFilter(5f * dp, BlurMaskFilter.Blur.NORMAL)
    private val path = Path()
    private val shaderMatrix = Matrix()
    private var shaderFor: Bitmap? = null
    private var shader: BitmapShader? = null

    /** Whether the window is blurring what's behind an open card. */
    var blurredBehind = false

    /** Called when a closing animation has finished and there is nothing left to draw. */
    var onEmpty: (() -> Unit)? = null

    private val ticker = object : Runnable {
        override fun run() {
            stretchForClock()
            invalidate()
            scheduleTicker()
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Bounds the island is heading for: what the touch window should cover. */
    fun targetBounds(): RectF = RectF(target)

    fun show(next: IslandVisual?, geo: IslandGeometry) {
        val previous = visual
        val reopening = isClosing && next != null
        if (previous == next && geometry == geo && !reopening) return
        if (next == null && isClosing) return
        isClosing = next == null
        val sameKind = !reopening && previous != null && next != null &&
            previous::class == next::class && previous.isCard == next.isCard &&
            (previous as? IslandVisual.Score)?.expanded == (next as? IslandVisual.Score)?.expanded
        geometry = geo

        if (next is IslandVisual.Light) {
            stopAnimators()
            visual = next
            layoutFor(next, geo, target)
            rect.set(target)
            contentAlpha = 1f
            shapeAlpha = 1f
            glowLevel = 1f
            invalidate()
            return
        }
        if (next == null) {
            if (previous == null || previous is IslandVisual.Light) {
                clear()
                return
            }
            target.set(geo.camera)
            animateShape(closing = true)
            fadeGlowTo(0f, 220L)
            return
        }

        if (previous == null || previous is IslandVisual.Light) {
            rect.set(geo.camera)
            contentAlpha = 0f
            shapeAlpha = 1f
            glowLevel = 0f
        } else if (!sameKind) {
            contentAlpha = 0f
        }
        visual = next
        if (!sameKind) slideFor = ""
        if (next !is IslandVisual.Volume) shownLevel = -1f
        if (next !is IslandVisual.Mixer) {
            sliderLevels.fill(-1f)
            shownRinger = -1f
        }
        if (next !is IslandVisual.Resting) lastGlow = next.glow
        layoutFor(next, geo, target)
        // A new playback position redraws in place; only a real change of shape animates.
        val settled = sameKind && rect == target && contentAlpha >= 1f
        if (!settled) animateShape(closing = false)
        if (!sameKind || (next !is IslandVisual.Music && next !is IslandVisual.Volume && next !is IslandVisual.Mixer && next !is IslandVisual.Live)) playGlow(next)
        scheduleTicker()
        invalidate()
    }

    /** Drops everything on screen at once, without a closing animation. */
    fun clear() {
        stopAnimators()
        isClosing = false
        visual = null
        contentAlpha = 0f
        shapeAlpha = 0f
        glowLevel = 0f
        invalidate()
        onEmpty?.invoke()
    }

    private fun stopAnimators() {
        shapeAnimator?.removeAllListeners()
        shapeAnimator?.cancel()
        glowAnimator?.cancel()
        removeCallbacks(ticker)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        scheduleTicker()
    }

    override fun onDetachedFromWindow() {
        stopAnimators()
        super.onDetachedFromWindow()
    }

    private fun scheduleTicker() {
        removeCallbacks(ticker)
        // Only playing music moves on its own. Four frames a second is plenty for the small bars;
        // the open card's wave gets smooth motion for the few seconds it's up.
        if ((visual as? IslandVisual.Music)?.np?.isPlaying == true && isAttachedToWindow) {
            postDelayed(ticker, if ((visual as? IslandVisual.Music)?.expanded == true) 33L else 250L)
        }
        // A clock ticks once a second, just after its digits change.
        val clock = (visual as? IslandVisual.Live)?.clock
        if (clock != null && clock.isRunning && isAttachedToWindow) {
            val part = Math.floorMod(clock.millis(SystemClock.elapsedRealtime()), 1000L)
            postDelayed(ticker, (if (clock.countDown) part else 1000L - part) + 8L)
        }
    }

    /** "9:59" turning into "10:00" needs a little more room. */
    private fun stretchForClock() {
        val v = visual as? IslandVisual.Live ?: return
        val g = geometry ?: return
        if (v.expanded || v.clock == null || isClosing) return
        val before = target.width()
        layoutFor(v, g, target)
        if (abs(target.width() - before) > 1f) animateShape(closing = false)
    }

    private fun animateShape(closing: Boolean) {
        shapeAnimator?.removeAllListeners()
        shapeAnimator?.cancel()
        from.set(rect)
        val startContent = contentAlpha
        shapeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (closing) 260L else 420L
            interpolator = null
            val move = if (closing) DecelerateInterpolator() else OvershootInterpolator(1.1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                val m = move.getInterpolation(t)
                rect.set(
                    lerp(from.left, target.left, m), lerp(from.top, target.top, m),
                    lerp(from.right, target.right, m), lerp(from.bottom, target.bottom, m)
                )
                contentAlpha = if (closing) (startContent * (1f - t * 2.5f)).coerceIn(0f, 1f)
                else max(startContent, ((t - 0.35f) / 0.5f).coerceIn(0f, 1f))
                if (closing) shapeAlpha = (1f - ((t - 0.7f) / 0.3f).coerceIn(0f, 1f))
                invalidate()
            }
            if (closing) addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = clear()
            }) else shapeAlpha = 1f
            start()
        }
    }

    /** Each kind of news has its own light: scores burst, messages pulse once, music just hums. */
    private fun playGlow(next: IslandVisual) {
        glowAnimator?.cancel()
        val steps = when (next) {
            is IslandVisual.Score -> if (!next.expanded) floatArrayOf(glowLevel, 0.4f) else floatArrayOf(glowLevel, 1.3f, 0.5f, 1.3f, 0.5f, 1.2f, 0.9f)
            is IslandVisual.Message, is IslandVisual.Device -> floatArrayOf(glowLevel, 1.2f, 0.85f)
            is IslandVisual.Volume -> floatArrayOf(glowLevel, 0.5f)
            is IslandVisual.Mixer -> floatArrayOf(glowLevel, 0.9f)
            is IslandVisual.Live -> floatArrayOf(glowLevel, if (next.expanded) 0.9f else 0.4f)
            is IslandVisual.Charging -> floatArrayOf(glowLevel, 0.9f, 0.4f)
            is IslandVisual.Music -> floatArrayOf(glowLevel, if (next.expanded) 0.9f else 0.3f)
            is IslandVisual.Outline -> floatArrayOf(glowLevel, 0.8f)
            is IslandVisual.Resting -> floatArrayOf(glowLevel, 0f)
            is IslandVisual.Light -> return
        }
        glowAnimator = ValueAnimator.ofFloat(*steps).apply {
            duration = when (next) {
                is IslandVisual.Score -> if (next.expanded) 2_600L else 500L
                is IslandVisual.Message, is IslandVisual.Device, is IslandVisual.Charging -> 1_300L
                else -> 400L
            }
            addUpdateListener { glowLevel = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun fadeGlowTo(level: Float, ms: Long) {
        glowAnimator?.cancel()
        glowAnimator = ValueAnimator.ofFloat(glowLevel, level).apply {
            duration = ms
            addUpdateListener { glowLevel = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    // ---------- layout ----------

    private fun layoutFor(v: IslandVisual, g: IslandGeometry, out: RectF) {
        val h = g.compactHeight
        val cam = g.camera.width()
        when (v) {
            is IslandVisual.Resting -> place(g, g.restWidth, h, out)
            is IslandVisual.Light -> place(g, g.restWidth, h, out).also { out.offset(v.shiftX, v.shiftY) }
            is IslandVisual.Outline -> if (v.card) place(g, g.maxWidth, h + 90 * dp, out) else place(g, g.restWidth, h, out)
            is IslandVisual.Charging -> {
                bold.textSize = 13f * dp
                place(g, max(g.restWidth, cam + 2 * max(h, bold.measureText("${v.percent}%") + 20 * dp)), h, out)
            }
            is IslandVisual.Score -> if (v.expanded) placeScore(g, h + (if (v.status.isEmpty()) 0 else 17) * dp, out) else {
                // As wide as the longer side needs, on both sides, so the camera stays in the middle.
                place(g, max(g.restWidth, cam + 2 * (miniScoreSide(v) + 19 * dp)), h, out)
            }
            is IslandVisual.Message -> if (!v.expanded) placeWide(g, out) else place(g, g.maxWidth, h + 22 * dp + messageRow(v, min(g.maxWidth, g.screenWidth - 12 * dp)), out)
            is IslandVisual.Device -> place(g, g.maxWidth, h + (DEVICE_ROW + 22) * dp, out)
            is IslandVisual.Live -> if (v.expanded) place(g, g.maxWidth, h + liveHeight(v, min(g.maxWidth, g.screenWidth - 12 * dp)), out) else {
                val side = max(24 * dp, liveValueWidth(v))
                place(g, max(g.restWidth, cam + 2 * (side + 19 * dp)), h, out)
            }
            is IslandVisual.Volume -> placeWide(g, out)
            is IslandVisual.Mixer -> place(g, g.maxWidth, h + (v.levels.size * SLIDER_PITCH + 18f) * dp, out)
            is IslandVisual.Music ->
                if (v.expanded) place(g, g.maxWidth, h + 176 * dp, out) else placeWide(g, out)
        }
    }

    /**
     * A one-line island that reaches left into the gap after the clock, and stays tight on the
     * right, where the status icons are.
     */
    private fun placeWide(g: IslandGeometry, out: RectF) {
        val h = g.compactHeight
        // Never tighter than the plain island it grows out of.
        val left = min(77 * dp, g.centerX - g.restWidth / 2f)
        val right = max(g.camera.right + 27 * dp, g.centerX + g.restWidth / 2f)
        if (g.camera.left - left >= h + 30 * dp && right < g.screenWidth - 6 * dp) out.set(left, g.top, right, g.top + h)
        else place(g, g.camera.width() + 2 * (h + 4 * dp), h, out)
    }

    /**
     * Even on both sides of the camera. It covers the signal icons for the few seconds a score is
     * up, but leaves the clock and the battery.
     */
    private fun placeScore(g: IslandGeometry, height: Float, out: RectF) {
        val half = min(g.centerX - 61 * dp, g.screenWidth - 61 * dp - g.centerX)
        place(g, 2 * max(half, g.camera.width() / 2f + 80 * dp), height, out)
    }

    private fun place(g: IslandGeometry, width: Float, height: Float, out: RectF) {
        val margin = 6 * dp
        val w = min(width, min(g.maxWidth, g.screenWidth - 2 * margin))
        val left = (g.centerX - w / 2f).coerceIn(margin, g.screenWidth - margin - w)
        out.set(left, g.top, left + w, g.top + height)
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        val v = visual ?: return
        val g = geometry ?: return
        if (v is IslandVisual.Light) {
            drawLight(canvas, v)
            return
        }
        val radius = min(rect.height() / 2f, 28 * dp)
        if (glowLevel > 0.01f) {
            glowPaint.maskFilter = glowBlur
            glowPaint.strokeWidth = (5f + 7f * glowLevel) * dp
            glowPaint.color = withAlpha(lastGlow, glowLevel * 0.95f * shapeAlpha)
            canvas.drawRoundRect(rect, radius, radius, glowPaint)
        }
        val glassy = v.isCard
        if (glassy && glowLevel > 0.01f) {
            // The wider bloom the launcher's panels have.
            glowPaint.maskFilter = panelBlur
            glowPaint.strokeWidth = 12 * dp
            glowPaint.color = withAlpha(lastGlow, 0.62f * glowLevel * contentAlpha)
            canvas.drawRoundRect(rect, radius, radius, glowPaint)
        }
        // Opens as the black island, then clears to glass.
        fill.alpha = (255 * shapeAlpha * (if (glassy) 1f - contentAlpha else 1f)).toInt()
        canvas.drawRoundRect(rect, radius, radius, fill)
        if (glassy) drawGlass(canvas, v.glow, radius)
        rim.strokeWidth = 1.4f * dp
        rim.color = withAlpha(lastGlow, (0.25f + 0.7f * glowLevel).coerceAtMost(1f) * shapeAlpha * min(1f, glowLevel * 4f))
        if (!glassy) canvas.drawRoundRect(rect, radius, radius, rim)

        if (contentAlpha <= 0.01f) return
        canvas.save()
        path.rewind()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        when (v) {
            is IslandVisual.Charging -> drawCharging(canvas, v, g)
            is IslandVisual.Score -> if (v.expanded) drawScore(canvas, v, g) else drawMiniScore(canvas, v, g)
            is IslandVisual.Message -> if (v.expanded) drawMessage(canvas, v, g) else drawMiniMessage(canvas, v, g)
            is IslandVisual.Device -> drawDevice(canvas, v, g)
            is IslandVisual.Live -> if (v.expanded) drawLive(canvas, v, g) else drawMiniLive(canvas, v, g)
            is IslandVisual.Volume -> drawVolume(canvas, v, g)
            is IslandVisual.Mixer -> drawMixer(canvas, v, g)
            is IslandVisual.Music -> if (v.expanded) drawPlayer(canvas, v, g) else drawMiniPlayer(canvas, v, g)
            is IslandVisual.Outline -> if (v.card) drawPill(canvas, g)
            is IslandVisual.Resting, is IslandVisual.Light -> Unit
        }
        canvas.restore()
    }

    /**
     * Android holds the always-on display at a very low brightness that apps can't raise, so the
     * light gets its strength from width, a pale core and a wide bloom rather than from alpha.
     */
    private fun drawLight(canvas: Canvas, v: IslandVisual.Light) {
        val width = when (v.brightness) { 0 -> 2f; 1 -> 3.5f; else -> 5f } * dp
        val strength = if (v.brightness == 0) 0.6f else 1f
        // Grow inward: the status icons sit right beside the ring on the lock screen.
        val edge = RectF(rect).apply { inset(width / 2f, width / 2f) }
        val r = edge.height() / 2f
        if (v.onIsland) {
            fill.alpha = 255
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, fill)
        }
        if (v.brightness >= 1) {
            glowPaint.maskFilter = glowBlur
            glowPaint.strokeWidth = (if (v.brightness == 1) 7f else 12f) * dp
            glowPaint.color = withAlpha(v.glow, if (v.brightness == 1) 0.7f else 1f)
            canvas.drawRoundRect(edge, r, r, glowPaint)
        }
        glowPaint.maskFilter = lightBlur
        glowPaint.strokeWidth = width + 3 * dp
        glowPaint.color = withAlpha(v.glow, strength * 0.8f)
        canvas.drawRoundRect(edge, r, r, glowPaint)
        rim.strokeWidth = width
        rim.color = withAlpha(v.glow, strength)
        canvas.drawRoundRect(edge, r, r, rim)
        if (v.brightness >= 1) {
            rim.strokeWidth = width * 0.45f
            rim.color = mix(v.glow, Color.WHITE, if (v.brightness == 1) 0.35f else 0.55f)
            canvas.drawRoundRect(edge, r, r, rim)
        }
    }

    private fun rowCenter(g: IslandGeometry) = g.top + g.compactHeight / 2f

    private fun drawCharging(canvas: Canvas, v: IslandVisual.Charging, g: IslandGeometry) {
        val cy = rowCenter(g)
        val s = 8 * dp
        val cx = (rect.left + g.camera.left) / 2f
        path.rewind()
        path.moveTo(cx + s * 0.25f, cy - s)
        path.lineTo(cx - s * 0.65f, cy + s * 0.18f)
        path.lineTo(cx - s * 0.05f, cy + s * 0.18f)
        path.lineTo(cx - s * 0.25f, cy + s)
        path.lineTo(cx + s * 0.65f, cy - s * 0.18f)
        path.lineTo(cx + s * 0.05f, cy - s * 0.18f)
        path.close()
        shape.color = withAlpha(v.glow, contentAlpha)
        canvas.drawPath(path, shape)
        bold.textSize = 13f * dp
        centeredText(canvas, "${v.percent}%", (g.camera.right + rect.right) / 2f, cy, bold, Color.WHITE)
    }

    /** The camera's own black island stays put, set into the glass, with a title and a note beside it. */
    private fun drawHeader(canvas: Canvas, g: IslandGeometry, title: String, note: String) {
        val ink = GlowTokens.Ink.toArgb()
        drawPill(canvas, g)
        val pill = pillHalf(g)
        val cy = rowCenter(g) + 2 * dp
        bold.textSize = 14.5f * dp
        leftText(canvas, title, rect.left + 20 * dp, cy, g.centerX - pill - rect.left - 28 * dp, bold, ink)
        plain.textSize = 13f * dp
        val room = rect.right - 20 * dp - (g.centerX + pill + 8 * dp)
        val width = min(room, plain.measureText(note) + 1f)
        leftText(canvas, note, rect.right - 20 * dp - width, cy, width, plain, withAlpha(ink, 0.65f))
    }

    /** Inside a card a widened island goes back to its usual size, leaving room for what's beside it. */
    private fun pillHalf(g: IslandGeometry) = min(g.restWidth, g.compactHeight * IslandGeometry.REST_SHAPE) / 2f

    private fun drawPill(canvas: Canvas, g: IslandGeometry) {
        shape.color = withAlpha(Color.BLACK, contentAlpha)
        val half = pillHalf(g)
        canvas.drawRoundRect(g.centerX - half, g.top, g.centerX + half, g.top + g.compactHeight, 28 * dp, 28 * dp, shape)
    }

    /** A thin-edged row, as in Settings. */
    private fun drawRow(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        val day = GlowTheme.isDay
        shape.color = withAlpha(Color.WHITE, (if (day) 0.55f else 0.06f) * contentAlpha)
        canvas.drawRoundRect(left, top, right, bottom, 16 * dp, 16 * dp, shape)
        line.strokeWidth = 1 * dp
        line.color = withAlpha(Color.WHITE, (if (day) 0.9f else 0.10f) * contentAlpha)
        canvas.drawRoundRect(left, top, right, bottom, 16 * dp, 16 * dp, line)
    }

    /** The one row an alert card holds, under the camera. */
    private fun cardRow(canvas: Canvas, g: IslandGeometry, height: Float): RectF {
        val top = g.top + g.compactHeight + 8 * dp
        return RectF(rect.left + CARD_INSET * dp, top, rect.right - CARD_INSET * dp, top + height).also {
            drawRow(canvas, it.left, it.top, it.right, it.bottom)
        }
    }

    private fun halo(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        soft.maskFilter = glowBlur
        soft.color = withAlpha(color, 0.75f * contentAlpha)
        canvas.drawCircle(cx, cy, radius, soft)
    }

    /** A side of the camera for each team, with the game clock underneath it. */
    private fun drawScore(canvas: Canvas, v: IslandVisual.Score, g: IslandGeometry) {
        val cy = rect.centerY()
        drawTeam(canvas, v.team, v.teamScore, rect.left + 18 * dp, g.camera.left - 12 * dp, cy, -1, Color.WHITE)
        drawTeam(canvas, v.opponent, v.opponentScore, g.camera.right + 12 * dp, rect.right - 18 * dp, cy, 1, 0xA6FFFFFF.toInt())
        if (v.status.isNotEmpty()) {
            bold.textSize = 11f * dp
            val width = min(bold.measureText(v.status) + 1f, 84 * dp)
            leftText(canvas, v.status, g.centerX - width / 2f, g.top + g.compactHeight + 5 * dp, width, bold, mix(v.glow, Color.WHITE, 0.6f))
        }
    }

    /**
     * Sets the slim score's text size and returns its longer side. Three-digit scores get smaller
     * text instead of a wider island, which would run into the signal icon for the whole game.
     */
    private fun miniScoreSide(v: IslandVisual.Score): Float {
        fun longest() = max(bold.measureText("${v.team} ${v.teamScore}"), bold.measureText("${v.opponentScore} ${v.opponent}"))
        bold.textSize = 13.5f * dp
        val most = 47 * dp
        if (longest() > most) bold.textSize *= most / longest()
        return longest()
    }

    private fun drawMiniScore(canvas: Canvas, v: IslandVisual.Score, g: IslandGeometry) {
        val cy = rowCenter(g)
        miniScoreSide(v)
        // Nudged toward the camera: the rounded ends need more room than its edge does.
        centeredText(canvas, "${v.team} ${v.teamScore}", (rect.left + g.camera.left) / 2f + 2.5f * dp, cy, bold, Color.WHITE)
        centeredText(canvas, "${v.opponentScore} ${v.opponent}", (g.camera.right + rect.right) / 2f - 2.5f * dp, cy, bold, 0xA6FFFFFF.toInt())
    }

    /** The score sits next to the camera and the team's name outside it; [side] is -1 on the left. */
    private fun drawTeam(canvas: Canvas, name: String, score: String, from: Float, to: Float, cy: Float, side: Int, color: Int) {
        bold.textSize = 22f * dp
        val scoreWidth = bold.measureText(score)
        val scoreX = if (side < 0) to - scoreWidth else from
        leftText(canvas, score, scoreX, cy, scoreWidth + 1f, bold, color)
        bold.textSize = 15f * dp
        val room = to - from - scoreWidth - 8 * dp
        val width = min(bold.measureText(name) + 1f, room)
        leftText(canvas, name, if (side < 0) from else to - width, cy, width, bold, color)
    }

    /** An unread message on the black island. Long ones slide past once, then rest at the start. */
    private fun drawMiniMessage(canvas: Canvas, v: IslandVisual.Message, g: IslandGeometry) {
        val cy = rowCenter(g)
        val size = min(28 * dp, g.compactHeight - 12 * dp)
        val left = rect.left + 8 * dp
        if (v.icon != null) drawBitmap(canvas, v.icon, RectF(left, cy - size / 2f, left + size, cy + size / 2f), size / 2f)
        else {
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawCircle(left + size / 2f, cy, size / 2f, shape)
            bold.textSize = 13f * dp
            centeredText(canvas, v.title.take(1).uppercase(), left + size / 2f, cy, bold, Color.WHITE)
        }

        val start = left + size + 6 * dp
        val stop = g.camera.left - 3 * dp
        if (stop - start > 20 * dp) {
            val body = v.body.replace('\n', ' ').take(140)
            bold.textSize = 12.5f * dp
            plain.textSize = 12.5f * dp
            val name = v.title + if (body.isEmpty()) "" else "  "
            val length = bold.measureText(name) + plain.measureText(body)
            if (slideFor != v.title + body) {
                slideFor = v.title + body
                slideFrom = SystemClock.uptimeMillis() + 1_400L
            }
            val travelled = (SystemClock.uptimeMillis() - slideFrom).coerceAtLeast(0L) / 1000f * 42 * dp
            val sliding = length > stop - start && travelled < length
            if (sliding) {
                canvas.save()
                canvas.clipRect(start, rect.top, stop, rect.bottom)
                leftText(canvas, name, start - travelled, cy, length, bold, Color.WHITE)
                leftText(canvas, body, start - travelled + bold.measureText(name), cy, length, plain, 0xCCFFFFFF.toInt())
                canvas.restore()
                postInvalidateOnAnimation()
            } else {
                leftText(canvas, name.trimEnd(), start, cy, stop - start, bold, Color.WHITE)
                val after = start + bold.measureText(name)
                if (stop - after > 24 * dp) leftText(canvas, body, after, cy, stop - after, plain, 0xCCFFFFFF.toInt())
            }
        }

        val side = (g.camera.right + rect.right) / 2f - 1.5f * dp
        shape.color = withAlpha(v.glow, contentAlpha)
        if (v.count > 1) {
            canvas.drawCircle(side, cy, 8.5f * dp, shape)
            bold.textSize = 11f * dp
            centeredText(canvas, "${v.count}", side, cy, bold, Color.WHITE)
        } else canvas.drawCircle(side, cy, 4 * dp, shape)
    }

    /** What a message says, wrapped to two lines at most. */
    private fun bodyLayout(text: String, cardWidth: Float): StaticLayout {
        val width = (cardWidth - 2 * CARD_INSET * dp - (MESSAGE_TEXT_LEFT + 14) * dp).toInt().coerceAtLeast(1)
        body?.takeIf { bodyFor == text && it.width == width }?.let { return it }
        val clean = text.replace('\n', ' ')
        return StaticLayout.Builder.obtain(clean, 0, clean.length, bodyPaint, width)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            .also { body = it; bodyFor = text }
    }

    private fun messageRow(v: IslandVisual.Message, cardWidth: Float): Float =
        if (v.body.isEmpty()) 60 * dp else 42 * dp + bodyLayout(v.body, cardWidth).height

    private fun drawMessage(canvas: Canvas, v: IslandVisual.Message, g: IslandGeometry) {
        val ink = GlowTokens.Ink.toArgb()
        drawHeader(canvas, g, v.appLabel, "now")
        val row = cardRow(canvas, g, messageRow(v, target.width()))
        val size = 40 * dp
        val cx = row.left + 12 * dp + size / 2f
        val cy = row.centerY()
        halo(canvas, cx, cy, size / 2f, v.glow)
        if (v.icon != null) drawBitmap(canvas, v.icon, RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), size / 2f)
        else {
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawCircle(cx, cy, size / 2f, shape)
            bold.textSize = 18f * dp
            centeredText(canvas, v.title.take(1).uppercase(), cx, cy, bold, Color.WHITE)
        }
        val x = row.left + MESSAGE_TEXT_LEFT * dp
        bold.textSize = 15.5f * dp
        leftText(canvas, v.title, x, if (v.body.isEmpty()) cy else row.top + 20 * dp, row.right - 14 * dp - x, bold, ink)
        if (v.body.isNotEmpty()) {
            val text = bodyLayout(v.body, target.width())
            bodyPaint.color = withAlpha(ink, 0.8f * contentAlpha)
            canvas.save()
            canvas.translate(x, row.top + 31 * dp)
            text.draw(canvas)
            canvas.restore()
        }
    }

    // ---------- live activities ----------

    /** Sets the slim value's text size and returns its width, with every digit as wide as the widest. */
    private fun liveValueWidth(v: IslandVisual.Live): Float {
        val steady = v.valueAt(SystemClock.elapsedRealtime()).replace(DIGIT, "0")
        bold.textSize = 13.5f * dp
        val width = bold.measureText(steady)
        val most = 50 * dp
        if (width > most) bold.textSize *= most / width
        return min(width, most)
    }

    private fun drawMiniLive(canvas: Canvas, v: IslandVisual.Live, g: IslandGeometry) {
        val cy = rowCenter(g)
        val cx = (rect.left + g.camera.left) / 2f + 2 * dp
        if (v.icon != null) {
            val half = min(13 * dp, g.compactHeight / 2f - 7 * dp)
            drawBitmap(canvas, v.icon, RectF(cx - half, cy - half, cx + half, cy + half), if (v.kind == LiveKind.NAVIGATION) 0f else half)
        } else {
            val color = withAlpha(mix(v.glow, Color.WHITE, 0.15f), contentAlpha)
            if (v.kind == LiveKind.PROGRESS || v.kind == LiveKind.OTHER) drawProgressRing(canvas, v.progress, cx, cy, 12 * dp, v.glow, Color.WHITE)
            canvas.save()
            if (v.kind == LiveKind.PROGRESS) canvas.scale(0.75f, 0.75f, cx, cy)
            drawLiveGlyph(canvas, v.kind, cx, cy, color)
            canvas.restore()
        }
        val side = (g.camera.right + rect.right) / 2f - 2 * dp
        val value = v.valueAt(SystemClock.elapsedRealtime())
        if (value.isNotEmpty()) {
            liveValueWidth(v)
            val color = if (v.clock?.isRunning == false) 0xA6FFFFFF.toInt() else mix(v.glow, Color.WHITE, 0.45f)
            centeredText(canvas, value, side, cy, bold, color)
        } else {
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawCircle(side, cy, 4 * dp, shape)
        }
    }

    private fun drawProgressRing(canvas: Canvas, progress: Float?, cx: Float, cy: Float, r: Float, color: Int, ink: Int) {
        if (progress == null) return
        line.strokeWidth = 2.5f * dp
        line.color = withAlpha(ink, 0.2f * contentAlpha)
        canvas.drawCircle(cx, cy, r, line)
        line.color = withAlpha(color, contentAlpha)
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * progress, false, line)
    }

    private fun drawLiveGlyph(canvas: Canvas, kind: LiveKind, cx: Float, cy: Float, color: Int) {
        line.color = color
        shape.color = color
        line.strokeWidth = 2.2f * dp
        when (kind) {
            LiveKind.CALL -> drawVolumeIcon(canvas, VolumeStream.CALL, false, cx, cy, ink = color)
            LiveKind.TIMER -> {
                canvas.drawCircle(cx, cy + 1 * dp, 7.5f * dp, line)
                canvas.drawLine(cx, cy + 1 * dp, cx, cy - 3 * dp, line)
                canvas.drawLine(cx - 2.5f * dp, cy - 9.5f * dp, cx + 2.5f * dp, cy - 9.5f * dp, line)
            }
            LiveKind.NAVIGATION -> {
                // A compass needle pointing the way.
                path.rewind()
                path.moveTo(cx, cy - 9 * dp)
                path.lineTo(cx + 7 * dp, cy + 8 * dp)
                path.lineTo(cx, cy + 4 * dp)
                path.lineTo(cx - 7 * dp, cy + 8 * dp)
                path.close()
                canvas.drawPath(path, shape)
            }
            LiveKind.PROGRESS -> {
                canvas.drawLine(cx, cy - 6 * dp, cx, cy + 5 * dp, line)
                canvas.drawLine(cx - 4.5f * dp, cy + 0.5f * dp, cx, cy + 5 * dp, line)
                canvas.drawLine(cx + 4.5f * dp, cy + 0.5f * dp, cx, cy + 5 * dp, line)
            }
            LiveKind.OTHER -> canvas.drawCircle(cx, cy, 4 * dp, shape)
        }
    }

    private fun liveRow(v: IslandVisual.Live, cardWidth: Float): Float =
        (if (v.text.isEmpty()) 60 * dp else 42 * dp + bodyLayout(v.text, cardWidth).height) + (if (v.progress != null) 14 * dp else 0f)

    private fun liveHeight(v: IslandVisual.Live, cardWidth: Float): Float =
        22 * dp + liveRow(v, cardWidth) + if (v.actions.isEmpty()) 0f else (ACTION_HEIGHT + 8) * dp

    private fun drawLive(canvas: Canvas, v: IslandVisual.Live, g: IslandGeometry) {
        val ink = GlowTokens.Ink.toArgb()
        val value = v.valueAt(SystemClock.elapsedRealtime())
        val fallback = v.kind.name.lowercase().replaceFirstChar { it.uppercase() }
        drawHeader(canvas, g, v.appLabel.ifEmpty { fallback }, value)
        val row = cardRow(canvas, g, liveRow(v, target.width()))
        val textBottom = row.bottom - if (v.progress != null) 14 * dp else 0f
        val cy = (row.top + textBottom) / 2f
        val cx = row.left + 32 * dp
        val size = 40 * dp
        halo(canvas, cx, cy, size / 2f, v.glow)
        // Turn arrows are drawn for a colored background; pictures cover it.
        shape.color = withAlpha(v.glow, contentAlpha)
        canvas.drawCircle(cx, cy, size / 2f, shape)
        if (v.icon != null) {
            val half = if (v.kind == LiveKind.NAVIGATION) 14 * dp else size / 2f
            drawBitmap(canvas, v.icon, RectF(cx - half, cy - half, cx + half, cy + half), if (v.kind == LiveKind.NAVIGATION) 0f else half)
        } else drawLiveGlyph(canvas, v.kind, cx, cy, withAlpha(Color.WHITE, contentAlpha))

        val x = row.left + MESSAGE_TEXT_LEFT * dp
        val end = row.right - 14 * dp
        bold.textSize = 15.5f * dp
        leftText(canvas, v.title.ifEmpty { v.appLabel }.ifEmpty { fallback }, x, if (v.text.isEmpty()) cy else row.top + 20 * dp, end - x, bold, ink)
        if (v.text.isNotEmpty()) {
            val text = bodyLayout(v.text, target.width())
            bodyPaint.color = withAlpha(ink, 0.8f * contentAlpha)
            canvas.save()
            canvas.translate(x, row.top + 31 * dp)
            text.draw(canvas)
            canvas.restore()
        }
        if (v.progress != null) {
            val y = row.bottom - 14 * dp
            line.strokeWidth = 5 * dp
            line.color = withAlpha(ink, 0.16f * contentAlpha)
            canvas.drawLine(x, y, end - 3 * dp, y, line)
            line.color = withAlpha(v.glow, contentAlpha)
            canvas.drawLine(x, y, x + (end - 3 * dp - x) * v.progress, y, line)
        }

        val top = row.bottom + 8 * dp
        v.actions.forEachIndexed { i, label ->
            val box = actionBox(i, v.actions.size, row.left, row.right, top)
            // Hanging up should look like hanging up.
            val red = v.kind == LiveKind.CALL && (label.contains("hang", true) || label.contains("end", true))
            if (red) {
                shape.color = withAlpha(0xFFEF4444.toInt(), contentAlpha)
                canvas.drawRoundRect(box, 16 * dp, 16 * dp, shape)
            } else drawRow(canvas, box.left, box.top, box.right, box.bottom)
            bold.textSize = 13f * dp
            val width = min(bold.measureText(label) + 1f, box.width() - 12 * dp)
            leftText(canvas, label, box.centerX() - width / 2f, box.centerY(), width, bold, if (red) Color.WHITE else ink)
        }
    }

    private fun actionBox(i: Int, count: Int, left: Float, right: Float, top: Float): RectF {
        val gap = 8 * dp
        val width = (right - left - gap * (count - 1)) / count
        val x = left + i * (width + gap)
        return RectF(x, top, x + width, top + ACTION_HEIGHT * dp)
    }

    private fun drawDevice(canvas: Canvas, v: IslandVisual.Device, g: IslandGeometry) {
        val ink = GlowTokens.Ink.toArgb()
        drawHeader(canvas, g, "Bluetooth", "")
        val row = cardRow(canvas, g, DEVICE_ROW * dp)
        val cy = row.centerY()
        val cx = row.left + 32 * dp
        halo(canvas, cx, cy, 13 * dp, v.glow)
        // Headphones: a band and two cups.
        line.strokeWidth = 2.2f * dp
        line.color = withAlpha(ink, contentAlpha)
        val r = 9 * dp
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 180f, 180f, false, line)
        shape.color = line.color
        for (side in intArrayOf(-1, 1)) {
            val x = cx + side * r
            canvas.drawRoundRect(x - 2.8f * dp, cy - 0.5f * dp, x + 2.8f * dp, cy + 9 * dp, 2.4f * dp, 2.4f * dp, shape)
        }
        var end = row.right - 14 * dp
        if (v.battery != null) {
            val ring = 18 * dp
            val bx = row.right - 14 * dp - ring
            val low = v.battery <= 20
            line.strokeWidth = 3.5f * dp
            line.color = withAlpha(ink, 0.16f * contentAlpha)
            canvas.drawCircle(bx, cy, ring, line)
            line.color = withAlpha(if (low) 0xFFF87171.toInt() else 0xFF34D399.toInt(), contentAlpha)
            canvas.drawArc(bx - ring, cy - ring, bx + ring, cy + ring, -90f, 3.6f * v.battery.coerceIn(0, 100), false, line)
            bold.textSize = 12f * dp
            centeredText(canvas, "${v.battery}", bx, cy, bold, ink)
            end = bx - ring - 10 * dp
        }
        val x = row.left + MESSAGE_TEXT_LEFT * dp
        bold.textSize = 15.5f * dp
        leftText(canvas, v.name, x, cy - 10 * dp, end - x, bold, ink)
        plain.textSize = 13.5f * dp
        leftText(canvas, v.detail, x, cy + 10.5f * dp, end - x, plain, withAlpha(ink, 0.7f))
    }

    private fun drawVolume(canvas: Canvas, v: IslandVisual.Volume, g: IslandGeometry) {
        val cy = rowCenter(g)
        val level = v.percent / 100f
        if (shownLevel < 0f) shownLevel = level
        if (abs(level - shownLevel) > 0.004f) {
            // Glide between steps instead of jumping.
            shownLevel += (level - shownLevel) * 0.3f
            postInvalidateOnAnimation()
        } else shownLevel = level

        drawVolumeIcon(canvas, v.stream, v.percent == 0, rect.left + 21 * dp, cy)
        val start = rect.left + 39 * dp
        val stop = g.camera.left - 8 * dp
        if (stop - start > 16 * dp) {
            line.strokeWidth = 6 * dp
            line.color = withAlpha(Color.WHITE, 0.2f * contentAlpha)
            canvas.drawLine(start, cy, stop, cy, line)
            if (shownLevel > 0.01f) {
                line.color = withAlpha(v.glow, contentAlpha)
                canvas.drawLine(start, cy, start + (stop - start) * shownLevel, cy, line)
            }
        }
        bold.textSize = (if (v.percent == 100) 10.5f else 12f) * dp
        centeredText(canvas, "${v.percent}", (g.camera.right + rect.right) / 2f - 1.5f * dp, cy, bold, Color.WHITE)
    }

    /** The same glass as the launcher's Settings panel, in the same colors. */
    private fun drawGlass(canvas: Canvas, glow: Int, radius: Float) {
        val r = rect
        val a = contentAlpha
        // Without blur behind it, thin glass would leave the app underneath readable through it;
        // by day, the dimmed screen would turn it gray.
        val base = if (blurredBehind && !GlowTheme.isDay) intArrayOf(GlowTokens.OverlayTopTint.toArgb(), GlowTokens.OverlayMidTint.toArgb(), GlowTokens.OverlayBottomTint.toArgb())
        else intArrayOf(GlowTokens.SheetTop.toArgb(), GlowTokens.SheetMid.toArgb(), GlowTokens.SheetBottom.toArgb())
        // Nothing blurs the app behind a passing alert, so its text mustn't show through.
        if (!blurredBehind) for (i in base.indices) base[i] = withAlpha(base[i], 1f)
        glass.alpha = (255 * a).toInt()
        glass.shader = LinearGradient(0f, r.top, 0f, r.bottom, base, null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius, radius, glass)
        glass.shader = LinearGradient(
            0f, r.top, 0f, r.bottom,
            intArrayOf(GlowTokens.OverlaySheenTop.toArgb(), withAlpha(glow, 0.14f), Color.TRANSPARENT), null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(r, radius, radius, glass)
        canvas.save()
        path.rewind()
        path.addRoundRect(r, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        glowPaint.maskFilter = panelBlur
        glowPaint.strokeWidth = 18 * dp
        glowPaint.color = withAlpha(glow, 0.42f * a)
        canvas.drawRoundRect(r, radius, radius, glowPaint)
        canvas.restore()
        rim.strokeWidth = 1.6f * dp
        rim.color = tone(GlowTokens.OverlayRimColor.toArgb())
        canvas.drawRoundRect(r, radius, radius, rim)
    }

    private fun drawMixer(canvas: Canvas, v: IslandVisual.Mixer, g: IslandGeometry) {
        val ink = GlowTokens.Ink.toArgb()
        // The island itself stays put around the camera, set into the glass.
        drawPill(canvas, g)
        val pill = pillHalf(g)

        val headY = rowCenter(g) + 2 * dp
        bold.textSize = 19f * dp
        val title = "Volume"
        leftText(canvas, title, rect.left + 20 * dp, headY, g.centerX - pill - rect.left - 24 * dp, bold, ink)
        val chevron = rect.left + 20 * dp + bold.measureText(title) + 7 * dp
        leftText(canvas, "›", chevron, headY - 1 * dp, 20 * dp, bold, withAlpha(ink, 0.5f))
        drawRingerSwitch(canvas, v.ringer, g, headY, ink)

        val left = rect.left + CARD_INSET * dp
        val right = rect.right - CARD_INSET * dp
        val half = CARD_HEIGHT * dp / 2f
        var moving = false
        v.levels.forEachIndexed { i, level ->
            val cy = sliderTop(g) + (i + 0.5f) * SLIDER_PITCH * dp
            val slot = level.stream.ordinal
            val goal = level.percent / 100f
            if (sliderLevels[slot] < 0f) sliderLevels[slot] = goal
            if (abs(goal - sliderLevels[slot]) > 0.004f) {
                sliderLevels[slot] += (goal - sliderLevels[slot]) * 0.35f
                moving = true
            } else sliderLevels[slot] = goal

            drawRow(canvas, left, cy - half, right, cy + half)

            val color = if (level.stream == VolumeStream.MEDIA) v.glow else level.stream.color
            val iconX = left + 27 * dp
            soft.maskFilter = glowBlur
            soft.color = withAlpha(color, 0.75f * contentAlpha)
            canvas.drawCircle(iconX, cy, 10 * dp, soft)
            canvas.save()
            canvas.scale(1.1f, 1.1f, iconX, cy)
            drawVolumeIcon(canvas, level.stream, level.silent, iconX, cy, outline = true, ink = ink)
            canvas.restore()

            val textY = cy - 8.5f * dp
            val start = target.left + TRACK_LEFT * dp
            val stop = target.right - TRACK_RIGHT * dp
            bold.textSize = 14f * dp
            leftText(canvas, level.stream.label, start - 2 * dp, textY, 130 * dp, bold, ink)
            val note = when {
                level.silent && level.stream == VolumeStream.RING && v.ringer != Ringer.RING -> v.ringer.label
                level.silent -> "Muted"
                level.percent == 0 -> "Lowest"
                else -> "${level.percent}%"
            }
            plain.textSize = 12.5f * dp
            leftText(canvas, note, stop - plain.measureText(note) - 1f, textY, 130 * dp, plain, withAlpha(ink, 0.65f))

            // The track is the player's: a colored line, a pale marker, and the rest faint.
            val y = cy + 10 * dp
            val end = start + (stop - start) * sliderLevels[slot]
            line.strokeWidth = 4 * dp
            line.color = withAlpha(ink, 0.16f * contentAlpha)
            canvas.drawLine(end, y, stop, y, line)
            if (end - start > 1f) {
                soft.color = withAlpha(color, 0.5f * contentAlpha)
                canvas.drawRoundRect(start, y - 2 * dp, end, y + 2 * dp, 2 * dp, 2 * dp, soft)
                line.strokeWidth = 5 * dp
                line.color = withAlpha(color, contentAlpha)
                canvas.drawLine(start, y, end, y, line)
            }
            shape.color = withAlpha(if (GlowTheme.isDay) mix(color, Color.BLACK, 0.25f) else mix(color, Color.WHITE, 0.55f), contentAlpha)
            canvas.drawRoundRect(end - 2.5f * dp, y - 6.5f * dp, end + 2.5f * dp, y + 6.5f * dp, 2.5f * dp, 2.5f * dp, shape)
        }
        if (moving) postInvalidateOnAnimation()
    }

    /** Ring, vibrate, silent: a small switch whose thumb slides to the one that's on. */
    private fun drawRingerSwitch(canvas: Canvas, ringer: Ringer, g: IslandGeometry, cy: Float, ink: Int) {
        val seg = segmentWidth(g, rect)
        val start = switchLeft(g, rect)
        val half = 17 * dp
        shape.color = withAlpha(ink, 0.12f * contentAlpha)
        canvas.drawRoundRect(start - 3 * dp, cy - half, start + 3 * seg + 3 * dp, cy + half, half, half, shape)

        val goal = ringer.ordinal.toFloat()
        if (shownRinger < 0f) shownRinger = goal
        if (abs(goal - shownRinger) > 0.01f) {
            shownRinger += (goal - shownRinger) * 0.3f
            postInvalidateOnAnimation()
        } else shownRinger = goal
        val thumb = start + shownRinger * seg
        soft.maskFilter = lightBlur
        soft.color = withAlpha(Color.BLACK, 0.22f * contentAlpha)
        canvas.drawRoundRect(thumb, cy - half + 4 * dp, thumb + seg, cy + half - 2 * dp, half, half, soft)
        shape.color = withAlpha(Color.WHITE, contentAlpha)
        canvas.drawRoundRect(thumb, cy - half + 3 * dp, thumb + seg, cy + half - 3 * dp, half, half, shape)

        Ringer.entries.forEachIndexed { i, mode ->
            val cx = start + (i + 0.5f) * seg
            // Dark on the white thumb whatever the theme, and quieter when not chosen.
            val color = if (mode == ringer) 0xFF0F172A.toInt() else ink
            val alpha = if (mode == ringer) 1f else 0.7f
            if (mode == Ringer.VIBRATE) drawVibrateIcon(canvas, cx, cy, withAlpha(color, alpha * contentAlpha))
            else drawVolumeIcon(canvas, VolumeStream.RING, mode == Ringer.SILENT, cx, cy, alpha, outline = true, ink = color)
        }
    }

    private fun drawVibrateIcon(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        line.strokeWidth = 1.8f * dp
        line.color = color
        canvas.drawRoundRect(cx - 3.8f * dp, cy - 7 * dp, cx + 3.8f * dp, cy + 7 * dp, 2 * dp, 2 * dp, line)
        for (side in intArrayOf(-1, 1)) {
            canvas.drawLine(cx + side * 7.2f * dp, cy - 4 * dp, cx + side * 7.2f * dp, cy + 4 * dp, line)
            canvas.drawLine(cx + side * 10.4f * dp, cy - 2 * dp, cx + side * 10.4f * dp, cy + 2 * dp, line)
        }
    }

    private fun segmentWidth(g: IslandGeometry, card: RectF): Float {
        val room = card.right - 20 * dp - (g.centerX + g.compactHeight * IslandGeometry.REST_SHAPE / 2f)
        return min(38 * dp, room / 3f)
    }

    private fun switchLeft(g: IslandGeometry, card: RectF) = card.right - 17 * dp - 3 * segmentWidth(g, card)

    /** [color] with its own transparency, faded along with the content. */
    private fun tone(color: Int) = withAlpha(color, Color.alpha(color) / 255f * contentAlpha)

    private fun sliderTop(g: IslandGeometry) = g.top + g.compactHeight + 8 * dp

    /** The slider under a touch on the open volume card, if any. */
    fun sliderAt(x: Float, y: Float): VolumeStream? {
        val g = geometry ?: return null
        val levels = (visual as? IslandVisual.Mixer)?.levels ?: return null
        if (y < sliderTop(g) || x < target.left || x > target.right) return null
        return levels.getOrNull(((y - sliderTop(g)) / (SLIDER_PITCH * dp)).toInt())?.stream
    }

    fun sliderFraction(x: Float): Float {
        val start = target.left + TRACK_LEFT * dp
        return ((x - start) / (target.right - TRACK_RIGHT * dp - start)).coerceIn(0f, 1f)
    }

    fun isSliderIcon(x: Float): Boolean = x < target.left + (TRACK_LEFT - 8f) * dp

    private fun drawVolumeIcon(
        canvas: Canvas, stream: VolumeStream, muted: Boolean, cx: Float, cy: Float,
        alpha: Float = 1f, outline: Boolean = false, ink: Int = Color.WHITE
    ) {
        val body = if (outline) line else shape
        val white = withAlpha(ink, contentAlpha * alpha)
        shape.color = white
        line.color = white
        line.strokeWidth = 1.8f * dp
        when (stream) {
            VolumeStream.CALL -> {
                // A handset: the grip and its two ends, tilted.
                canvas.save()
                canvas.rotate(-45f, cx, cy)
                line.strokeWidth = 3 * dp
                canvas.drawArc(cx - 7 * dp, cy - 3 * dp, cx + 7 * dp, cy + 9 * dp, 200f, 140f, false, line)
                canvas.drawRoundRect(cx - 8.5f * dp, cy - 0.5f * dp, cx - 3.8f * dp, cy + 4 * dp, 1.2f * dp, 1.2f * dp, shape)
                canvas.drawRoundRect(cx + 3.8f * dp, cy - 0.5f * dp, cx + 8.5f * dp, cy + 4 * dp, 1.2f * dp, 1.2f * dp, shape)
                canvas.restore()
                line.strokeWidth = 1.8f * dp
            }
            VolumeStream.NOTIFICATION -> {
                // A speech bubble, tail and all in one outline.
                path.rewind()
                path.moveTo(cx - 5 * dp, cy - 6.5f * dp)
                path.lineTo(cx + 5 * dp, cy - 6.5f * dp)
                path.quadTo(cx + 7.5f * dp, cy - 6.5f * dp, cx + 7.5f * dp, cy - 4 * dp)
                path.lineTo(cx + 7.5f * dp, cy + 1.5f * dp)
                path.quadTo(cx + 7.5f * dp, cy + 4 * dp, cx + 5 * dp, cy + 4 * dp)
                path.lineTo(cx - 1 * dp, cy + 4 * dp)
                path.lineTo(cx - 5 * dp, cy + 7.5f * dp)
                path.lineTo(cx - 5 * dp, cy + 4 * dp)
                path.quadTo(cx - 7.5f * dp, cy + 4 * dp, cx - 7.5f * dp, cy + 1.5f * dp)
                path.lineTo(cx - 7.5f * dp, cy - 4 * dp)
                path.quadTo(cx - 7.5f * dp, cy - 6.5f * dp, cx - 5 * dp, cy - 6.5f * dp)
                path.close()
                canvas.drawPath(path, body)
            }
            VolumeStream.MEDIA -> {
                path.rewind()
                path.moveTo(cx - 8 * dp, cy - 2.8f * dp)
                path.lineTo(cx - 4.5f * dp, cy - 2.8f * dp)
                path.lineTo(cx, cy - 6.5f * dp)
                path.lineTo(cx, cy + 6.5f * dp)
                path.lineTo(cx - 4.5f * dp, cy + 2.8f * dp)
                path.lineTo(cx - 8 * dp, cy + 2.8f * dp)
                path.close()
                canvas.drawPath(path, body)
                if (!muted) {
                    canvas.drawArc(cx - 3.5f * dp, cy - 3.5f * dp, cx + 3.5f * dp, cy + 3.5f * dp, -50f, 100f, false, line)
                    canvas.drawArc(cx - 7 * dp, cy - 7 * dp, cx + 7 * dp, cy + 7 * dp, -50f, 100f, false, line)
                }
            }
            VolumeStream.RING -> {
                path.rewind()
                path.moveTo(cx - 6 * dp, cy + 4 * dp)
                path.quadTo(cx - 4.5f * dp, cy + 2 * dp, cx - 4.5f * dp, cy - 2 * dp)
                path.quadTo(cx - 4.5f * dp, cy - 7 * dp, cx, cy - 7 * dp)
                path.quadTo(cx + 4.5f * dp, cy - 7 * dp, cx + 4.5f * dp, cy - 2 * dp)
                path.quadTo(cx + 4.5f * dp, cy + 2 * dp, cx + 6 * dp, cy + 4 * dp)
                path.close()
                canvas.drawPath(path, body)
                canvas.drawCircle(cx, cy + 6 * dp, 1.7f * dp, shape)
            }
            VolumeStream.ALARM -> {
                canvas.drawCircle(cx, cy, 6.5f * dp, line)
                canvas.drawLine(cx, cy, cx, cy - 3.5f * dp, line)
                canvas.drawLine(cx, cy, cx + 2.5f * dp, cy + 1.5f * dp, line)
            }
        }
        if (muted) {
            line.color = withAlpha(0xFFF87171.toInt(), contentAlpha * alpha)
            canvas.drawLine(cx - 8 * dp, cy - 7 * dp, cx + 7 * dp, cy + 7 * dp, line)
        }
    }

    private fun drawMiniPlayer(canvas: Canvas, v: IslandVisual.Music, g: IslandGeometry) {
        val cy = rowCenter(g)
        val size = g.compactHeight - 10 * dp
        val left = rect.left + 5 * dp
        drawArt(canvas, v, RectF(left, cy - size / 2f, left + size, cy + size / 2f), size / 2f)
        val textLeft = left + size + 6 * dp
        serif.textSize = 12f * dp
        val room = g.camera.left - 3 * dp - textLeft
        if (room > 24 * dp) leftText(canvas, v.np.title, textLeft, cy, room, serif, Color.WHITE)
        drawBars(canvas, v, (g.camera.right + rect.right) / 2f - 1 * dp, cy, size * 0.5f)
    }

    private fun drawBars(canvas: Canvas, v: IslandVisual.Music, cx: Float, cy: Float, height: Float) {
        shape.color = withAlpha(v.glow, contentAlpha)
        val t = SystemClock.uptimeMillis() / 250f
        for (i in -1..1) {
            val lively = if (v.np.isPlaying) 0.55f + 0.45f * sin(t * (1.3f + 0.4f * i) + i * 1.9f) else 0.25f
            val h = max(3 * dp, height * lively)
            val x = cx + i * 5 * dp
            canvas.drawRoundRect(x - 1.5f * dp, cy - h / 2f, x + 1.5f * dp, cy + h / 2f, 1.5f * dp, 1.5f * dp, shape)
        }
    }

    /** The open card, styled after the Home pill's player so the two feel like one. */
    private fun drawPlayer(canvas: Canvas, v: IslandVisual.Music, g: IslandGeometry) {
        val np = v.np
        val pad = 20 * dp
        val top = g.top + g.compactHeight
        val day = GlowTheme.isDay
        val ink = GlowTokens.Ink.toArgb()
        // Readable on dark glass, and on light.
        val accent = if (day) mix(v.glow, Color.BLACK, 0.45f) else mix(v.glow, Color.WHITE, 0.42f)

        // The glass warms into the album's color toward the bottom.
        if (tintFor != v.glow || tintBottom != target.bottom) {
            tintFor = v.glow
            tintBottom = target.bottom
            tint.shader = LinearGradient(
                0f, top, 0f, target.bottom, v.glow and 0x00FFFFFF, withAlpha(v.glow, 0.26f), Shader.TileMode.CLAMP
            )
        }
        tint.alpha = (255 * contentAlpha).toInt()
        canvas.drawRect(rect, tint)
        drawPill(canvas, g)

        // Artwork sits left of the camera, using the row the status bar would.
        val art = RectF(rect.left + 18 * dp, g.top + 18 * dp, rect.left + 18 * dp + ART * dp, g.top + (18 + ART) * dp)
        soft.maskFilter = glowBlur
        soft.color = withAlpha(v.glow, 0.55f * contentAlpha)
        canvas.drawRoundRect(art, 18 * dp, 18 * dp, soft)
        drawArt(canvas, v, art, 18 * dp)

        val x = art.right + 16 * dp
        val width = rect.right - pad - x
        serif.textSize = 19f * dp
        val titleY = if (np.artist.isBlank()) top + 18 * dp else top + 14 * dp
        leftText(canvas, np.title, x, titleY, width, serif, ink)
        serif.textSize = 15f * dp
        if (np.artist.isNotBlank()) leftText(canvas, np.artist, x, top + 35 * dp, width, serif, accent)
        plain.textSize = 11.5f * dp
        if (v.appLabel.isNotEmpty()) {
            leftText(canvas, v.appLabel, x, top + (if (np.artist.isBlank()) 40 else 52) * dp, width, plain, withAlpha(ink, 0.55f))
        }
        drawBars(canvas, v, rect.right - pad - 8 * dp, rowCenter(g), 18 * dp)

        if (np.durationMs > 0L) {
            val at = if (np.isPlaying) np.positionMs + ((SystemClock.elapsedRealtime() - np.positionAtMs) * np.speed).toLong() else np.positionMs
            val pos = at.coerceIn(0L, np.durationMs)
            val y = top + 75 * dp
            drawWave(canvas, rect.left + pad, rect.right - pad, y, pos.toFloat() / np.durationMs, np.isPlaying, v.glow, accent)
            plain.textSize = 12f * dp
            val timeY = y + 19 * dp
            leftText(canvas, trackTime(pos), rect.left + pad, timeY, 90 * dp, plain, accent)
            val left = "−" + trackTime(np.durationMs - pos)
            leftText(canvas, left, rect.right - pad - plain.measureText(left) - 1f, timeY, 90 * dp, plain, accent)
        }

        val by = buttonRowY(g)
        val cx = rect.centerX()
        for (dir in intArrayOf(-1, 1)) {
            val bx = cx + dir * BUTTON_GAP * dp
            shape.color = withAlpha(if (day) Color.WHITE else ink, (if (day) 0.6f else 0.10f) * contentAlpha)
            canvas.drawCircle(bx, by, 22 * dp, shape)
            line.strokeWidth = 1 * dp
            line.color = withAlpha(Color.WHITE, (if (day) 0.9f else 0.22f) * contentAlpha)
            canvas.drawCircle(bx, by, 22 * dp, line)
            shape.color = withAlpha(ink, contentAlpha)
            skipGlyph(canvas, bx, by, dir.toFloat())
        }
        soft.color = withAlpha(v.glow, 0.5f * contentAlpha)
        canvas.drawCircle(cx, by, 27 * dp, soft)
        shape.color = withAlpha(accent, contentAlpha)
        canvas.drawCircle(cx, by, 27 * dp, shape)
        shape.color = withAlpha(if (day) Color.WHITE else mix(v.glow, Color.BLACK, 0.78f), contentAlpha)
        if (np.isPlaying) {
            canvas.drawRoundRect(cx - 7.5f * dp, by - 9 * dp, cx - 2.5f * dp, by + 9 * dp, 1.5f * dp, 1.5f * dp, shape)
            canvas.drawRoundRect(cx + 2.5f * dp, by - 9 * dp, cx + 7.5f * dp, by + 9 * dp, 1.5f * dp, 1.5f * dp, shape)
        } else {
            triangle(canvas, cx - 5.5f * dp, by, 16 * dp, 1f)
        }
    }

    /** The played part is a travelling wave, like the Home player; it lies flat when paused. */
    private fun drawWave(canvas: Canvas, start: Float, stop: Float, y: Float, fraction: Float, playing: Boolean, color: Int, marker: Int) {
        val stroke = 4.5f * dp
        val end = (start + (stop - start) * fraction).coerceIn(start + stroke / 2f, stop - stroke / 2f)
        line.strokeWidth = stroke * 0.8f
        line.color = withAlpha(color, 0.28f * contentAlpha)
        canvas.drawLine(end, y, stop - stroke / 2f, y, line)
        val amp = if (playing) 3.2f * dp else 0f
        val length = 26 * dp
        val phase = (SystemClock.uptimeMillis() % 1600L) / 1600f * length
        path.rewind()
        var x = start + stroke / 2f
        fun waveY(at: Float) = y + amp * ((end - at) / (length / 2f)).coerceIn(0f, 1f) *
            sin((at - start - phase) / length * 2f * Math.PI.toFloat())
        path.moveTo(x, waveY(x))
        while (x < end) {
            x = (x + 2f).coerceAtMost(end)
            path.lineTo(x, waveY(x))
        }
        line.strokeWidth = stroke
        line.color = withAlpha(color, contentAlpha)
        canvas.drawPath(path, line)
        shape.color = withAlpha(marker, contentAlpha)
        canvas.drawRoundRect(end - 2 * dp, y - 9 * dp, end + 2 * dp, y + 9 * dp, 2 * dp, 2 * dp, shape)
    }

    private fun trackTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600; val m = total % 3600 / 60; val sec = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        lerp(Color.red(a).toFloat(), Color.red(b).toFloat(), t).toInt(),
        lerp(Color.green(a).toFloat(), Color.green(b).toFloat(), t).toInt(),
        lerp(Color.blue(a).toFloat(), Color.blue(b).toFloat(), t).toInt()
    )

    private fun buttonRowY(g: IslandGeometry) = g.top + g.compactHeight + 135 * dp

    /** Two arrows and a bar, the same skip icon the Home player uses. */
    private fun skipGlyph(canvas: Canvas, cx: Float, cy: Float, dir: Float) {
        triangle(canvas, cx - dir * 9 * dp, cy, 8 * dp, dir)
        triangle(canvas, cx - dir * 1 * dp, cy, 8 * dp, dir)
        val bar = cx + dir * 8 * dp
        canvas.drawRoundRect(bar - 1.1f * dp, cy - 5 * dp, bar + 1.1f * dp, cy + 5 * dp, 1 * dp, 1 * dp, shape)
    }

    private fun triangle(canvas: Canvas, baseX: Float, cy: Float, len: Float, dir: Float) {
        path.rewind()
        path.moveTo(baseX, cy - len * 0.62f)
        path.lineTo(baseX + dir * len, cy)
        path.lineTo(baseX, cy + len * 0.62f)
        path.close()
        canvas.drawPath(path, shape)
    }

    private fun drawArt(canvas: Canvas, v: IslandVisual.Music, at: RectF, radius: Float) {
        val bitmap = v.np.art
        if (bitmap != null) drawBitmap(canvas, bitmap, at, radius)
        else {
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawRoundRect(at, radius, radius, shape)
        }
    }

    private fun drawBitmap(canvas: Canvas, bitmap: Bitmap, at: RectF, radius: Float) {
        if (shaderFor !== bitmap) {
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shaderFor = bitmap
        }
        val scale = max(at.width() / bitmap.width, at.height() / bitmap.height)
        shaderMatrix.setScale(scale, scale)
        shaderMatrix.postTranslate(at.centerX() - bitmap.width * scale / 2f, at.centerY() - bitmap.height * scale / 2f)
        shader?.setLocalMatrix(shaderMatrix)
        art.shader = shader
        art.alpha = (255 * contentAlpha).toInt()
        canvas.drawRoundRect(at, radius, radius, art)
    }

    private fun centeredText(canvas: Canvas, text: String, cx: Float, cy: Float, paint: TextPaint, color: Int) {
        paint.color = withAlpha(color, contentAlpha * Color.alpha(color) / 255f)
        canvas.drawText(text, cx - paint.measureText(text) / 2f, cy - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    private fun leftText(canvas: Canvas, text: String, x: Float, cy: Float, width: Float, paint: TextPaint, color: Int) {
        if (width <= 0f) return
        paint.color = withAlpha(color, contentAlpha * Color.alpha(color) / 255f)
        val line = text.replace('\n', ' ')
        val fitted = if (paint.measureText(line) <= width) line
        else line.take(paint.breakText(line, true, width - paint.measureText("…"), null)).trimEnd() + "…"
        canvas.drawText(fitted, x, cy - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    /** What a tap at screen position [x], [y] lands on. */
    fun buttonAt(x: Float, y: Float): IslandButton {
        val g = geometry ?: return IslandButton.BODY
        if (visual is IslandVisual.Mixer) {
            if (y >= sliderTop(g)) return IslandButton.BODY
            if (x < g.camera.left) return IslandButton.SETTINGS
            val i = (x - switchLeft(g, target)) / segmentWidth(g, target)
            return if (i < -0.15f) IslandButton.BODY else Ringer.entries[i.toInt().coerceIn(0, 2)].button
        }
        (visual as? IslandVisual.Live)?.let { live ->
            if (!live.expanded || live.actions.isEmpty() || y < target.bottom - (ACTION_HEIGHT + 18) * dp) return IslandButton.BODY
            val left = target.left + CARD_INSET * dp
            val each = (target.width() - 2 * CARD_INSET * dp) / live.actions.size
            return ACTIONS[((x - left) / each).toInt().coerceIn(0, live.actions.size - 1)]
        }
        val v = visual as? IslandVisual.Music ?: return IslandButton.BODY
        if (!v.expanded || y < buttonRowY(g) - 30 * dp) return IslandButton.BODY
        val dx = (x - target.centerX()) / dp
        return when {
            dx < -BUTTON_GAP * 1.6f || dx > BUTTON_GAP * 1.6f -> IslandButton.BODY
            dx < -BUTTON_GAP / 2f -> IslandButton.PREVIOUS
            dx > BUTTON_GAP / 2f -> IslandButton.NEXT
            else -> IslandButton.PLAY_PAUSE
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private companion object {
        const val BUTTON_GAP = 72f
        /** The open volume card's sliders, in dp. */
        const val SLIDER_PITCH = 50f
        const val CARD_HEIGHT = 44f
        const val CARD_INSET = 14f
        /** Rows on the alert cards. */
        const val DEVICE_ROW = 64f
        const val ACTION_HEIGHT = 42f
        val ACTIONS = listOf(IslandButton.ACTION_1, IslandButton.ACTION_2, IslandButton.ACTION_3)
        val DIGIT = Regex("\\d")
        const val MESSAGE_TEXT_LEFT = 66f
        /** Where a slider's track starts and stops, from the card's edges. */
        const val TRACK_LEFT = 68f
        const val TRACK_RIGHT = 30f
        /** Album art on the open card, in dp. */
        const val ART = 72f
    }
}
