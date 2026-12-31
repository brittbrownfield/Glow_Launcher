package com.glowlauncher.model

/** Which icons Glow draws: a pack ("" for none) and any apps with their own choice. */
data class IconChoice(val pack: String = "", val overrides: Map<String, String> = emptyMap())

val GlowSettings.iconChoice: IconChoice get() = IconChoice(iconPack, iconOverrides)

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
