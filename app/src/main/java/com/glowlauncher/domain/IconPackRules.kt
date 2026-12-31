package com.glowlauncher.domain

import kotlin.math.max

/** What an icon pack's appfilter.xml says: which of its pictures belongs to which app. */
class AppFilter(
    private val icons: Map<String, String>,
    private val calendars: Map<String, String>,
    /** Backgrounds, cut-outs and overlays for apps the pack has no picture for. */
    val backs: List<String>,
    val masks: List<String>,
    val overlays: List<String>,
    val scale: Float
) {
    private val iconByPackage = firstPerPackage(icons)
    private val calendarByPackage = firstPerPackage(calendars)

    val framesOthers: Boolean get() = backs.isNotEmpty() || masks.isNotEmpty() || overlays.isNotEmpty()
    val pictures: List<String> get() = icons.values.distinct()

    /**
     * Pictures to try for an app, best first. Apps rename their screens in updates, so when an app has only one
     * launcher icon, any entry for its package will do.
     */
    fun picturesFor(appKey: String, onlyIconOfItsApp: Boolean, dayOfMonth: Int): List<String> {
        val pkg = appKey.substringBefore('/')
        val calendar = calendars[appKey] ?: calendarByPackage[pkg].takeIf { onlyIconOfItsApp }
        val icon = icons[appKey] ?: iconByPackage[pkg].takeIf { onlyIconOfItsApp }
        return listOfNotNull(calendar?.let { it + dayOfMonth }, icon)
    }

    private fun firstPerPackage(map: Map<String, String>): Map<String, String> {
        val out = HashMap<String, String>()
        map.forEach { (key, value) -> out.putIfAbsent(key.substringBefore('/'), value) }
        return out
    }

    /** Takes the file one tag at a time, keeping only apps [keep] says yes to. */
    class Builder(private val keep: (packageName: String) -> Boolean = { true }) {
        private val icons = LinkedHashMap<String, String>()
        private val calendars = LinkedHashMap<String, String>()
        private val backs = mutableListOf<String>()
        private val masks = mutableListOf<String>()
        private val overlays = mutableListOf<String>()
        private var scale = 1f

        fun tag(name: String, attrs: Map<String, String>) {
            fun images() = attrs.filterKeys { it.startsWith("img") }.values.filter(String::isNotBlank)
            when (name) {
                "item" -> put(icons, attrs["component"], attrs["drawable"])
                "calendar" -> put(calendars, attrs["component"], attrs["prefix"])
                "iconback" -> backs += images()
                "iconmask" -> masks += images()
                "iconupon" -> overlays += images()
                "scale" -> attrs["factor"]?.toFloatOrNull()?.let { scale = it.coerceIn(0.3f, 1.5f) }
            }
        }

        private fun put(into: MutableMap<String, String>, component: String?, picture: String?) {
            val key = component?.let(::appKeyOf) ?: return
            if (!picture.isNullOrBlank() && keep(key.substringBefore('/'))) into.putIfAbsent(key, picture)
        }

        fun build() = AppFilter(icons, calendars, backs, masks, overlays, scale)
    }

    companion object {
        /** "ComponentInfo{com.app/.Main}" to "com.app/com.app.Main"; null for anything else. */
        fun appKeyOf(component: String): String? {
            val inner = component.substringAfter('{', "").substringBefore('}').trim()
            val pkg = inner.substringBefore('/', "").trim()
            val cls = inner.substringAfter('/', "").trim()
            if (pkg.isEmpty() || cls.isEmpty()) return null
            return if (cls.startsWith(".")) "$pkg/$pkg$cls" else "$pkg/$cls"
        }
    }
}

object IconNames {
    /** "google_maps_alt_1" to "google maps alt 1" */
    fun words(name: String): String = name.replace('_', ' ').trim()

    /** The pack's pictures for a search, or everything with the likely ones for [appLabel] first. */
    fun arrange(names: List<String>, query: String, appLabel: String): List<String> {
        val q = squash(query)
        if (q.isNotEmpty()) return names.filter { squash(it).contains(q) }
        val label = squash(appLabel)
        if (label.length < 3) return names
        val (likely, rest) = names.partition { squash(it).let { n -> n.contains(label) || (n.length >= 4 && label.contains(n)) } }
        return likely + rest
    }

    private fun squash(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
}

/** Where a picture's solid part sits, and whether it can fill Glow's round tile by itself. */
data class IconShape(val centerX: Float, val centerY: Float, val side: Int, val fillsCircle: Boolean) {
    companion object {
        private const val SOLID = 128

        /** Null when there's nothing to see. [pixels] is ARGB, row by row. */
        fun measure(pixels: IntArray, width: Int): IconShape? {
            val height = pixels.size / width
            fun solid(x: Int, y: Int) = x in 0 until width && y in 0 until height && (pixels[y * width + x] ushr 24) >= SOLID
            var left = width; var right = -1; var top = height; var bottom = -1
            for (y in 0 until height) for (x in 0 until width) if (solid(x, y)) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                bottom = y
            }
            if (right < 0) return null
            val side = max(right - left, bottom - top) + 1
            val cx = (left + right + 1) / 2f
            val cy = (top + bottom + 1) / 2f
            // Soft edges are left out, so a plain round icon counts as filling the circle.
            val r = side * 0.47f
            var inside = 0
            var covered = 0
            for (y in (cy - r).toInt()..(cy + r).toInt()) for (x in (cx - r).toInt()..(cx + r).toInt()) {
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                if (dx * dx + dy * dy > r * r) continue
                inside++
                if (solid(x, y)) covered++
            }
            return IconShape(cx, cy, side, inside > 0 && covered >= inside * 0.96f)
        }
    }
}
