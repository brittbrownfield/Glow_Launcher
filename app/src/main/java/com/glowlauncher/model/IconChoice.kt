package com.glowlauncher.model

/** Which icons Glow draws: a pack ("" for none, [DARK] for dark icons) and any apps with their own choice. */
data class IconChoice(val pack: String = "", val overrides: Map<String, String> = emptyMap()) {
    companion object {
        /** In place of a pack or a picture: Glow's own dark icons. No app can have this name. */
        const val DARK = "dark"
    }
}

/** What [GlowSettings.iconPack] holds when it isn't a pack. */
object IconStyle {
    /** Dark icons in dark mode, normal ones in light mode. */
    const val AUTO = ""
    const val NORMAL = "always_normal"
    const val DARK = "always_dark"

    fun isPack(style: String) = '.' in style
}

/** The style in use; a name this version doesn't know (an early "dark") means automatic. */
val GlowSettings.iconStyle: String
    get() = iconPack.takeIf { IconStyle.isPack(it) || it == IconStyle.NORMAL || it == IconStyle.DARK } ?: IconStyle.AUTO

/** Glow's own day or night setting, or the phone's when it follows that. */
fun GlowSettings.isNight(systemDark: Boolean): Boolean = when (themeMode) {
    "day" -> false
    "night" -> true
    else -> systemDark
}

fun GlowSettings.iconChoice(systemDark: Boolean): IconChoice {
    val style = iconStyle
    val dark = style == IconStyle.DARK || (style == IconStyle.AUTO && isNight(systemDark))
    return IconChoice(if (dark) IconChoice.DARK else style.takeIf(IconStyle::isPack).orEmpty(), iconOverrides)
}

/** One picture in one pack, as kept in [GlowSettings.iconOverrides]. */
data class IconRef(val pack: String, val picture: String) {
    override fun toString() = "$pack/$picture"

    companion object {
        /** The override that means "this app's own icon, whatever the pack says". */
        const val OWN = ""

        fun parse(raw: String): IconRef? {
            val pack = raw.substringBefore('/', "")
            val picture = raw.substringAfter('/', "")
            return if (pack.isEmpty() || picture.isEmpty()) null else IconRef(pack, picture)
        }
    }
}
