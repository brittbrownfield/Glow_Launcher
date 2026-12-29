package com.glowlauncher.data.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import androidx.palette.graphics.Palette
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface InstalledAppsSource {
    val appsFlow: StateFlow<List<AppEntry>>
    val glowColorsFlow: StateFlow<Map<String, Int>>
    fun getIconDrawable(appKey: String): Drawable?
    fun launchApp(appKey: String): Boolean
    fun openAppInfo(packageName: String)
    fun requestUninstall(packageName: String)
    fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState
}

class InstalledAppsRepository(context: Context) : InstalledAppsSource {

    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val packageManager = appContext.packageManager
    private val userHandle: UserHandle = Process.myUserHandle()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _appsFlow = MutableStateFlow<List<AppEntry>>(emptyList())
    override val appsFlow: StateFlow<List<AppEntry>> = _appsFlow.asStateFlow()

    private val _glowColorsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val glowColorsFlow: StateFlow<Map<String, Int>> = _glowColorsFlow.asStateFlow()

    private val iconCache = LruCache<String, Drawable>(160)
    private val colorCache = mutableMapOf<String, Pair<Long, Int>>()
    private val componentMap = mutableMapOf<String, ComponentName>()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refreshApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refreshApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refreshApps()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refreshApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refreshApps()
    }

    init {
        launcherApps.registerCallback(callback)
        refreshApps()
    }

    fun unregister() {
        runCatching { launcherApps.unregisterCallback(callback) }
    }

    fun refreshApps() {
        scope.launch {
            val activityList: List<LauncherActivityInfo> = runCatching {
                launcherApps.getActivityList(null, userHandle)
            }.getOrDefault(emptyList())

            val entries = mutableListOf<AppEntry>()
            val colors = mutableMapOf<String, Int>()
            val newComponents = mutableMapOf<String, ComponentName>()

            for (info in activityList) {
                val pkg = info.componentName.packageName
                if (pkg == appContext.packageName) continue

                val versionCode = runCatching {
                    packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).longVersionCode
                }.getOrDefault(0L)

                val entry = AppEntry(
                    packageName = pkg,
                    activityName = info.componentName.className,
                    label = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg },
                    versionCode = versionCode
                )
                entries += entry
                newComponents[entry.key] = info.componentName

                val icon = runCatching { info.getBadgedIcon(0) }.getOrNull()
                if (icon != null) {
                    iconCache.put(entry.key, icon)
                }

                val cached = colorCache[entry.key]
                val glowColor = if (cached != null && cached.first == versionCode) {
                    cached.second
                } else {
                    val extracted = extractColorForApp(pkg, icon)
                    colorCache[entry.key] = versionCode to extracted
                    extracted
                }
                colors[entry.key] = glowColor
            }

            synchronized(componentMap) {
                componentMap.clear()
                componentMap.putAll(newComponents)
            }

            _glowColorsFlow.value = colors
            _appsFlow.value = entries.sortedBy { it.label.lowercase() }
        }
    }

    private fun extractColorForApp(packageName: String, drawable: Drawable?): Int {
        val candidates = if (drawable != null) {
            runCatching {
                val bitmap = drawableToBitmap(drawable, 48)
                val palette = Palette.from(bitmap).generate()
                bitmap.recycle()
                listOfNotNull(
                    palette.vibrantSwatch?.rgb,
                    palette.lightVibrantSwatch?.rgb,
                    palette.dominantSwatch?.rgb,
                    palette.darkVibrantSwatch?.rgb,
                    palette.mutedSwatch?.rgb
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return BrandGlowColors.selectGlowColor(packageName, candidates)
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    override fun getIconDrawable(appKey: String): Drawable? = iconCache.get(appKey)

    override fun launchApp(appKey: String): Boolean {
        val component = synchronized(componentMap) { componentMap[appKey] } ?: return false
        return runCatching {
            launcherApps.startMainActivity(component, userHandle, null, null)
            true
        }.getOrDefault(false)
    }

    override fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun requestUninstall(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    override fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState {
        if (apps.isEmpty()) return LauncherLayoutState()

        val dockPackages = listOfNotNull(
            resolveDefaultPackage(Intent(Intent.ACTION_DIAL)),
            resolveDefaultPackage(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            resolveDefaultPackage(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
            resolveDefaultPackage(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
        ).distinct()

        val dockEntries = mutableListOf<AppEntry>()
        for (pkg in dockPackages) {
            apps.firstOrNull { it.packageName == pkg }?.let { entry ->
                if (dockEntries.none { it.key == entry.key } && dockEntries.size < 4) {
                    dockEntries += entry
                }
            }
        }
        // Fill remaining dock slots if fewer than 4 resolved
        for (app in apps) {
            if (dockEntries.size >= 4) break
            if (dockEntries.none { it.key == app.key }) {
                dockEntries += app
            }
        }

        val dockSlots = dockEntries.mapIndexed { idx, entry ->
            DockSlot(index = idx, appKey = entry.key)
        }
        val dockKeys = dockEntries.map { it.key }.toSet()

        // Seed Home 4x4 grid with up to 16 remaining apps (prioritizing popular staples if installed)
        val priorityPackages = listOf(
            "com.google.android.gm",
            "com.microsoft.teams",
            "com.google.android.calendar",
            "com.google.android.apps.maps",
            "com.spotify.music",
            "com.google.android.youtube",
            "com.netflix.mediaclient",
            "com.disney.disneyplus",
            "com.instagram.android",
            "com.google.android.apps.photos",
            "com.plexapp.android",
            "com.hulu.plus"
        )
        val remaining = apps.filterNot { it.key in dockKeys }
        val prioritized = remaining.sortedWith(
            compareBy<AppEntry> { entry ->
                val idx = priorityPackages.indexOf(entry.packageName)
                if (idx >= 0) idx else Int.MAX_VALUE
            }.thenBy { it.label.lowercase() }
        ).take(16)

        val gridSlots = prioritized.mapIndexed { idx, entry ->
            GridSlot(page = 0, col = idx % 4, row = idx / 4, appKey = entry.key)
        }

        return LauncherLayoutState(gridSlots = gridSlots, dockSlots = dockSlots)
    }

    private fun resolveDefaultPackage(intent: Intent): String? {
        return runCatching {
            val info = packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
            info?.activityInfo?.packageName
        }.getOrNull()
    }
}
