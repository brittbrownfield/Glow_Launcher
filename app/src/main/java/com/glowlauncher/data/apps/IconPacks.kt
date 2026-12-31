package com.glowlauncher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.LinearGradient
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import android.util.Xml
import com.glowlauncher.domain.AppFilter
import com.glowlauncher.domain.DarkIcon
import com.glowlauncher.domain.IconShape
import kotlinx.coroutines.flow.MutableStateFlow
import org.xmlpull.v1.XmlPullParser

data class IconPackInfo(val packageName: String, val label: String)

/** An app's icon and glow after an icon pack or a choice of its own. */
class AppIconLook(val icon: Bitmap, val glow: Int)

/** Icon packs are ordinary apps that follow a shared convention: an appfilter.xml pairing apps with pictures. */
object IconPacks {
    /** Changed icons by package, so the island matches Home. */
    val looks = MutableStateFlow<Map<String, AppIconLook>>(emptyMap())

    private val markers = listOf(
        "com.novalauncher.THEME", "org.adw.launcher.THEMES", "com.teslacoilsw.launcher.THEME", "com.gau.go.launcherex.theme"
    )

    fun installed(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        return markers.flatMap { action ->
            runCatching { pm.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(0)) }.getOrDefault(emptyList())
        }
            .distinctBy { it.activityInfo.packageName }
            .map { IconPackInfo(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /** Null when the pack isn't installed. [packages] are the apps worth remembering from its list. */
    fun open(context: Context, packageName: String, packages: Set<String>): IconPack? = runCatching {
        val pm = context.packageManager
        val version = pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).longVersionCode
        IconPack(packageName, version, pm.getResourcesForApplication(packageName), pm.getApplicationInfo(packageName, 0).icon, packages)
    }.getOrNull()
}

class IconPack(val packageName: String, version: Long, private val res: Resources, appIcon: Int, val packages: Set<String>) {
    val id = "$packageName@$version"

    val filter: AppFilter by lazy {
        AppFilter.Builder { it in packages }.also { b -> readXml("appfilter", b::tag) }.build()
    }

    /** Every picture the pack offers, in its own order. */
    fun pictures(): List<String> {
        val listed = LinkedHashSet<String>()
        readXml("drawable") { tag, attrs -> if (tag == "item") attrs["drawable"]?.let(listed::add) }
        if (listed.isEmpty()) {
            listed += AppFilter.Builder().also { b -> readXml("appfilter", b::tag) }.build().pictures
        }
        return listed.filter { idOf(it) != 0 }
    }

    /** One picture, as the pack drew it. */
    fun picture(name: String): Bitmap? = load(name)?.let { IconArt.raster(it, IconArt.WORK) }

    /** What the pack does for an app: its picture, else the app's own icon in the pack's frame, else null. */
    fun iconFor(appKey: String, onlyIconOfItsApp: Boolean, dayOfMonth: Int, own: () -> Drawable?): PackIcon? {
        filter.picturesFor(appKey, onlyIconOfItsApp, dayOfMonth).forEach { name ->
            picture(name)?.let { raw -> IconArt.fit(raw)?.let { return PackIcon(raw, it, framed = false) } }
        }
        if (!filter.framesOthers) return null
        val raw = own()?.let { frame(it, appKey) } ?: return null
        return IconArt.fit(raw)?.let { PackIcon(raw, it, framed = true) }
    }

    private fun frame(own: Drawable, appKey: String): Bitmap? {
        fun one(names: List<String>) = names.takeIf { it.isNotEmpty() }?.let { load(it[Math.floorMod(appKey.hashCode(), it.size)]) }
        val back = one(filter.backs)
        val mask = one(filter.masks)
        val over = one(filter.overlays)
        if (back == null && mask == null && over == null) return null
        val size = IconArt.WORK
        val icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        val inner = IconArt.raster(own, (size * filter.scale).toInt())
        val at = (size - inner.width) / 2f
        canvas.drawBitmap(inner, at, at, null)
        mask?.let { canvas.drawBitmap(IconArt.raster(it, size), 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }) }
        val out = back?.let { IconArt.raster(it, size) } ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(icon, 0f, 0f, null)
        over?.let { Canvas(out).drawBitmap(IconArt.raster(it, size), 0f, 0f, null) }
        return out
    }

    // The code package inside an app can differ from its name on the Play Store.
    private val resourcePackages: List<String> =
        listOfNotNull(packageName, runCatching { res.getResourcePackageName(appIcon) }.getOrNull()).distinct()

    private fun find(name: String, vararg types: String): Int {
        for (pkg in resourcePackages) for (type in types) {
            res.getIdentifier(name, type, pkg).let { if (it != 0) return it }
        }
        return 0
    }

    private fun idOf(name: String): Int = find(name, "drawable", "mipmap")

    private fun load(name: String): Drawable? = idOf(name).takeIf { it != 0 }?.let { id ->
        runCatching { res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null) }.getOrNull()
    }

    private fun readXml(name: String, onTag: (String, Map<String, String>) -> Unit) {
        runCatching {
            val id = find(name, "xml")
            if (id != 0) res.getXml(id).use { read(it, onTag) }
            else res.assets.open("$name.xml").use { stream -> read(Xml.newPullParser().apply { setInput(stream, null) }, onTag) }
        }
    }

    private fun read(parser: XmlPullParser, onTag: (String, Map<String, String>) -> Unit) {
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                onTag(parser.name, (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) })
            }
        }
    }
}

/** [raw] is what the pack drew, for reading its colors; [icon] is that made round. */
class PackIcon(val raw: Bitmap, val icon: Bitmap, val framed: Boolean)

/** Makes any picture into one of Glow's round icons. */
object IconArt {
    /** Big enough for the largest tile on a sharp screen. */
    const val SIZE = 176
    const val WORK = 256

    fun raster(drawable: Drawable, sizePx: Int): Bitmap {
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        copy.setBounds(0, 0, sizePx, sizePx)
        copy.draw(Canvas(bitmap))
        return bitmap
    }

    /**
     * Round, square and squircle icons fill the circle. Anything else (outlines, letters, loose shapes) sits whole on
     * a dark or light disc, whichever shows it best. Null when the picture is empty.
     */
    fun fit(raw: Bitmap, sizePx: Int = SIZE): Bitmap? {
        val pixels = raw.pixels()
        val shape = IconShape.measure(pixels, raw.width) ?: return null
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val half = sizePx / 2f
        val scale = sizePx * (if (shape.fillsCircle) 1.03f else 0.64f) / shape.side
        val place = Matrix().apply {
            setTranslate(-shape.centerX, -shape.centerY)
            postScale(scale, scale)
            postTranslate(half, half)
        }
        if (shape.fillsCircle) {
            canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) }
            })
        } else {
            canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isDark(pixels)) LIGHT_DISC else DARK_DISC })
            canvas.drawBitmap(raw, place, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** The app's icon on black, like iOS dark icons. A picture with no logo to lift is dimmed instead. */
    fun dark(own: Drawable, sizePx: Int = SIZE): Bitmap? {
        val layers = (own.constantState?.newDrawable()?.mutate() ?: own) as? AdaptiveIconDrawable
        val back = layers?.background?.let(::layer)
        val front = layers?.foreground?.let(::layer)
        val flat = if (back != null && front != null) {
            back.copy(Bitmap.Config.ARGB_8888, true).also { Canvas(it).drawBitmap(front, 0f, 0f, null) }
        } else {
            val raw = raster(own, WORK)
            val shape = IconShape.measure(raw.pixels(), WORK) ?: return null
            // An older icon that is only a logo is ready to go on black as it is.
            if (!shape.fillsCircle) return onBlack(place(raw, shape, 0.64f), sizePx)
            place(raw, shape, 1.03f)
        }
        val logo = DarkIcon.lift(flat.pixels(), WORK, back?.pixels(), front?.pixels())
            ?: return fit(flat, sizePx)?.also { Canvas(it).drawColor(0x40000000, PorterDuff.Mode.SRC_ATOP) }
        return onBlack(Bitmap.createBitmap(logo, WORK, WORK, Bitmap.Config.ARGB_8888), sizePx)
    }

    /** One layer of an icon, cut to the part that shows: the middle two thirds. */
    private fun layer(drawable: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(WORK, WORK, Bitmap.Config.ARGB_8888)
        drawable.setBounds(-WORK / 4, -WORK / 4, WORK + WORK / 4, WORK + WORK / 4)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun place(raw: Bitmap, shape: IconShape, share: Float): Bitmap {
        val out = Bitmap.createBitmap(WORK, WORK, Bitmap.Config.ARGB_8888)
        val scale = WORK * share / shape.side
        Canvas(out).drawBitmap(raw, Matrix().apply {
            setTranslate(-shape.centerX, -shape.centerY)
            postScale(scale, scale)
            postTranslate(WORK / 2f, WORK / 2f)
        }, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun onBlack(logo: Bitmap, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val half = sizePx / 2f
        canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, sizePx.toFloat(), 0xFF2B2C30.toInt(), 0xFF101114.toInt(), Shader.TileMode.CLAMP)
        })
        canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(logo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(sizePx / logo.width.toFloat(), sizePx / logo.height.toFloat()) })
            }
        })
        return out
    }

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun isDark(pixels: IntArray): Boolean {
        var sum = 0L
        var n = 0
        for (p in pixels) if ((p ushr 24) >= 128) {
            sum += ((p shr 16) and 0xFF) * 299L + ((p shr 8) and 0xFF) * 587L + (p and 0xFF) * 114L
            n++
        }
        return n > 0 && sum / n < 70_000
    }

    private const val DARK_DISC = 0xFF171C26.toInt()
    private const val LIGHT_DISC = 0xFFEEF2F7.toInt()
}
