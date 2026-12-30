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
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws the island: a black capsule that grows out of the camera cutout, with a colored glow
 * behind it. Drawn on a plain canvas so it stays light enough to sit over other apps and can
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
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val glowBlur = BlurMaskFilter(12f * dp, BlurMaskFilter.Blur.NORMAL)
    private val lightBlur = BlurMaskFilter(5f * dp, BlurMaskFilter.Blur.NORMAL)
    private val path = Path()
    private val shaderMatrix = Matrix()
    private var shaderFor: Bitmap? = null
    private var shader: BitmapShader? = null

    /** Called when a closing animation has finished and there is nothing left to draw. */
    var onEmpty: (() -> Unit)? = null

    private val ticker = object : Runnable {
        override fun run() {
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
        val sameKind = !reopening && previous != null && next != null && previous::class == next::class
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
        if (next !is IslandVisual.Resting) lastGlow = next.glow
        layoutFor(next, geo, target)
        // A new playback position redraws in place; only a real change of shape animates.
        val settled = sameKind && rect == target && contentAlpha >= 1f
        if (!settled) animateShape(closing = false)
        if (!sameKind || next !is IslandVisual.Music) playGlow(next)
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
        // Only playing music moves on its own; four frames a second is plenty for its bars.
        if ((visual as? IslandVisual.Music)?.np?.isPlaying == true && isAttachedToWindow) postDelayed(ticker, 250L)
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
            is IslandVisual.Score -> floatArrayOf(glowLevel, 1f, 0.45f, 1f, 0.45f, 0.9f, 0.6f)
            is IslandVisual.Message -> floatArrayOf(glowLevel, 1f, 0.6f)
            is IslandVisual.Charging -> floatArrayOf(glowLevel, 0.9f, 0.4f)
            is IslandVisual.Music -> floatArrayOf(glowLevel, 0.3f)
            is IslandVisual.Outline -> floatArrayOf(glowLevel, 0.8f)
            is IslandVisual.Resting -> floatArrayOf(glowLevel, 0f)
            is IslandVisual.Light -> return
        }
        glowAnimator = ValueAnimator.ofFloat(*steps).apply {
            duration = when (next) {
                is IslandVisual.Score -> 2_600L
                is IslandVisual.Message, is IslandVisual.Charging -> 1_300L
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
            // Narrow enough to stay clear of the status bar icons on either side.
            is IslandVisual.Resting -> place(g, h * 2.1f, h, out)
            is IslandVisual.Light -> place(g, h * 2.1f, h, out).also { out.offset(v.shiftX, v.shiftY) }
            is IslandVisual.Outline -> place(g, cam + 2 * (h + 8 * dp), h, out)
            is IslandVisual.Charging -> {
                bold.textSize = 13f * dp
                place(g, cam + 2 * max(h, bold.measureText("${v.percent}%") + 20 * dp), h, out)
            }
            is IslandVisual.Score -> {
                bold.textSize = 14f * dp
                val side = max(bold.measureText(v.left), bold.measureText(v.right)) + 28 * dp
                place(g, cam + 2 * side, h, out)
            }
            is IslandVisual.Message -> place(g, g.maxWidth, h + (if (v.body.isEmpty()) 34 else 52) * dp, out)
            is IslandVisual.Music ->
                if (v.expanded) place(g, g.maxWidth, h + 104 * dp, out)
                else place(g, cam + 2 * (h + 4 * dp), h, out)
        }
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
        fill.alpha = (255 * shapeAlpha).toInt()
        canvas.drawRoundRect(rect, radius, radius, fill)
        rim.strokeWidth = 1.4f * dp
        rim.color = withAlpha(lastGlow, (0.25f + 0.7f * glowLevel).coerceAtMost(1f) * shapeAlpha * min(1f, glowLevel * 4f))
        canvas.drawRoundRect(rect, radius, radius, rim)

        if (contentAlpha <= 0.01f) return
        canvas.save()
        path.rewind()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        when (v) {
            is IslandVisual.Charging -> drawCharging(canvas, v, g)
            is IslandVisual.Score -> drawScore(canvas, v, g)
            is IslandVisual.Message -> drawMessage(canvas, v, g)
            is IslandVisual.Music -> if (v.expanded) drawPlayer(canvas, v, g) else drawMiniPlayer(canvas, v, g)
            is IslandVisual.Resting, is IslandVisual.Outline, is IslandVisual.Light -> Unit
        }
        canvas.restore()
    }

    private fun drawLight(canvas: Canvas, v: IslandVisual.Light) {
        val alpha = when (v.brightness) { 0 -> 0.4f; 1 -> 0.7f; else -> 1f }
        val r = rect.height() / 2f
        glowPaint.maskFilter = lightBlur
        glowPaint.strokeWidth = 5f * dp
        glowPaint.color = withAlpha(v.glow, alpha * 0.6f)
        canvas.drawRoundRect(rect, r, r, glowPaint)
        rim.strokeWidth = 2f * dp
        rim.color = withAlpha(v.glow, alpha)
        canvas.drawRoundRect(rect, r, r, rim)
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

    private fun drawScore(canvas: Canvas, v: IslandVisual.Score, g: IslandGeometry) {
        val cy = rowCenter(g)
        bold.textSize = 14f * dp
        centeredText(canvas, v.left, (rect.left + g.camera.left) / 2f, cy, bold, Color.WHITE)
        centeredText(canvas, v.right, (g.camera.right + rect.right) / 2f, cy, bold, 0xB3FFFFFF.toInt())
    }

    private fun drawMessage(canvas: Canvas, v: IslandVisual.Message, g: IslandGeometry) {
        val pad = 16 * dp
        val size = 34 * dp
        val top = g.top + g.compactHeight
        val textHeight = if (v.body.isEmpty()) 34 * dp else 52 * dp
        val cy = top + (textHeight - 12 * dp) / 2f
        val iconRect = RectF(rect.left + pad, cy - size / 2f, rect.left + pad + size, cy + size / 2f)
        if (v.icon != null) drawBitmap(canvas, v.icon, iconRect, size / 2f)
        else {
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawCircle(iconRect.centerX(), iconRect.centerY(), size / 2f, shape)
        }
        val x = iconRect.right + 12 * dp
        val width = rect.right - pad - x
        bold.textSize = 15f * dp
        plain.textSize = 13.5f * dp
        if (v.body.isEmpty()) {
            leftText(canvas, v.title, x, cy, width, bold, Color.WHITE)
        } else {
            leftText(canvas, v.title, x, cy - 9.5f * dp, width, bold, Color.WHITE)
            leftText(canvas, v.body, x, cy + 10 * dp, width, plain, 0xCCFFFFFF.toInt())
        }
    }

    private fun drawMiniPlayer(canvas: Canvas, v: IslandVisual.Music, g: IslandGeometry) {
        val cy = rowCenter(g)
        val size = g.compactHeight - 10 * dp
        val left = rect.left + 5 * dp
        drawArt(canvas, v, RectF(left, cy - size / 2f, left + size, cy + size / 2f), size / 2f)
        val cx = rect.right - 5 * dp - size / 2f
        shape.color = withAlpha(v.glow, contentAlpha)
        val t = SystemClock.uptimeMillis() / 250f
        for (i in -1..1) {
            val lively = if (v.np.isPlaying) 0.55f + 0.45f * sin(t * (1.3f + 0.4f * i) + i * 1.9f) else 0.25f
            val h = max(3 * dp, size * 0.55f * lively)
            val x = cx + i * 5 * dp
            canvas.drawRoundRect(x - 1.5f * dp, cy - h / 2f, x + 1.5f * dp, cy + h / 2f, 1.5f * dp, 1.5f * dp, shape)
        }
    }

    private fun drawPlayer(canvas: Canvas, v: IslandVisual.Music, g: IslandGeometry) {
        val pad = 18 * dp
        val top = g.top + g.compactHeight
        val size = 46 * dp
        drawArt(canvas, v, RectF(rect.left + pad, top, rect.left + pad + size, top + size), 12 * dp)
        val x = rect.left + pad + size + 12 * dp
        val width = rect.right - pad - x
        bold.textSize = 15f * dp
        plain.textSize = 13f * dp
        if (v.np.artist.isBlank()) leftText(canvas, v.np.title, x, top + size / 2f, width, bold, Color.WHITE)
        else {
            leftText(canvas, v.np.title, x, top + 13 * dp, width, bold, Color.WHITE)
            leftText(canvas, v.np.artist, x, top + 33 * dp, width, plain, 0xB3FFFFFF.toInt())
        }

        val lineY = top + size + 11 * dp
        if (v.np.durationMs > 0L) {
            val np = v.np
            val pos = if (np.isPlaying) np.positionMs + ((SystemClock.elapsedRealtime() - np.positionAtMs) * np.speed).toLong() else np.positionMs
            val done = (pos.toFloat() / np.durationMs).coerceIn(0f, 1f)
            val l = rect.left + pad
            val w = rect.width() - 2 * pad
            shape.color = withAlpha(Color.WHITE, 0.2f * contentAlpha)
            canvas.drawRoundRect(l, lineY - 1.5f * dp, l + w, lineY + 1.5f * dp, 2 * dp, 2 * dp, shape)
            shape.color = withAlpha(v.glow, contentAlpha)
            canvas.drawRoundRect(l, lineY - 1.5f * dp, l + w * done, lineY + 1.5f * dp, 2 * dp, 2 * dp, shape)
        }

        val by = buttonRowY(g)
        val cx = rect.centerX()
        shape.color = withAlpha(Color.WHITE, contentAlpha)
        skipGlyph(canvas, cx - BUTTON_GAP * dp, by, -1f)
        skipGlyph(canvas, cx + BUTTON_GAP * dp, by, 1f)
        if (v.np.isPlaying) {
            canvas.drawRoundRect(cx - 7 * dp, by - 9 * dp, cx - 2.5f * dp, by + 9 * dp, 1.5f * dp, 1.5f * dp, shape)
            canvas.drawRoundRect(cx + 2.5f * dp, by - 9 * dp, cx + 7 * dp, by + 9 * dp, 1.5f * dp, 1.5f * dp, shape)
        } else {
            triangle(canvas, cx - 6 * dp, by, 14 * dp, 1f)
        }
    }

    private fun buttonRowY(g: IslandGeometry) = g.top + g.compactHeight + 80 * dp

    private fun skipGlyph(canvas: Canvas, cx: Float, cy: Float, dir: Float) {
        triangle(canvas, cx - dir * 8 * dp, cy, 9 * dp, dir)
        triangle(canvas, cx, cy, 9 * dp, dir)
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
        val v = visual as? IslandVisual.Music ?: return IslandButton.BODY
        if (!v.expanded || y < buttonRowY(g) - 22 * dp) return IslandButton.BODY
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
        const val BUTTON_GAP = 64f
    }
}
