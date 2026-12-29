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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.palette.graphics.Palette
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.LauncherLayoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

interface InstalledAppsSource {
    val appsFlow: StateFlow<List<AppEntry>>
    val glowColorsFlow: StateFlow<Map<String, Int>>
    fun getIconBitmap(appKey: String): ImageBitmap?
    fun launchApp(appKey: String): Boolean
    fun openAppInfo(packageName: String)
    fun requestUninstall(packageName: String)
    fun isPackageReplacing(packageName: String): Boolean
    fun isPackageInstalled(packageName: String): Boolean
    fun unregister()
    fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState
}

class InstalledAppsRepository(context: Context) : InstalledAppsSource {

    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val packageManager = appContext.packageManager
    private val userHandle: UserHandle = Process.myUserHandle()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshMutex = Mutex()

    private val _appsFlow = MutableStateFlow<List<AppEntry>>(emptyList())
    override val appsFlow: StateFlow<List<AppEntry>> = _appsFlow.asStateFlow()

    private val _glowColorsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val glowColorsFlow: StateFlow<Map<String, Int>> = _glowColorsFlow.asStateFlow()

    private val iconBitmapCache = ConcurrentHashMap<String, Pair<Long, ImageBitmap>>()
    private val colorCache = ConcurrentHashMap<String, Pair<Long, Int>>()
    private val componentMap = ConcurrentHashMap<String, ComponentName>()
    private val replacingPackages = ConcurrentHashMap.newKeySet<String>()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            replacingPackages.remove(packageName)
            refreshApps()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            replacingPackages.remove(packageName)
            refreshApps()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            replacingPackages.remove(packageName)
            refreshApps()
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach { replacingPackages.remove(it) }
            refreshApps()
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            if (replacing) {
                packageNames.forEach { replacingPackages.add(it) }
            }
            refreshApps()
        }
    }

    init {
        launcherApps.registerCallback(callback)
        refreshApps()
    }

    override fun unregister() {
        runCatching { launcherApps.unregisterCallback(callback) }
        scope.cancel()
    }

    override fun isPackageReplacing(packageName: String): Boolean = packageName in replacingPackages

    override fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            true
        }.getOrDefault(false)
    }

    fun refreshApps() {
        scope.launch {
            refreshMutex.withLock {
                val activityList: List<LauncherActivityInfo> = runCatching {
                    launcherApps.getActivityList(null, userHandle)
                }.getOrDefault(emptyList())

                val entries = mutableListOf<AppEntry>()
                val colors = mutableMapOf<String, Int>()
                val activeKeys = HashSet<String>(activityList.size)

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
                    activeKeys += entry.key
                    componentMap[entry.key] = info.componentName

                    val cachedIcon = iconBitmapCache[entry.key]
                    val cachedColor = colorCache[entry.key]
                    val needIcon = cachedIcon == null || cachedIcon.first != versionCode
                    val needColor = cachedColor == null || cachedColor.first != versionCode

                    if (needIcon || needColor) {
                        val drawable = runCatching { info.getBadgedIcon(0) }.getOrNull()
                        if (drawable != null) {
                            val iconBitmap = runCatching { rasterizeDrawable(drawable, 128) }.getOrNull()
                            if (iconBitmap != null) {
                                if (needIcon) {
                                    iconBitmapCache[entry.key] = versionCode to iconBitmap.asImageBitmap()
                                }
                                if (needColor) {
                                    val extracted = extractColorFromBitmap(pkg, iconBitmap)
                                    colorCache[entry.key] = versionCode to extracted
                                }
                            } else if (needColor) {
                                colorCache[entry.key] = versionCode to BrandGlowColors.selectGlowColor(pkg, emptyList())
                            }
                        } else if (needColor) {
                            colorCache[entry.key] = versionCode to BrandGlowColors.selectGlowColor(pkg, emptyList())
                        }
                    }

                    colors[entry.key] = colorCache[entry.key]?.second ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                }

                // Evict removed apps from caches cleanly
                componentMap.keys.retainAll(activeKeys)
                iconBitmapCache.keys.retainAll(activeKeys)
                colorCache.keys.retainAll(activeKeys)

                _glowColorsFlow.value = colors
                _appsFlow.value = entries.sortedBy { it.label.lowercase() }
            }
        }
    }

    private fun extractColorFromBitmap(packageName: String, bitmap: Bitmap): Int {
        val candidates = runCatching {
            val palette = Palette.from(bitmap).maximumColorCount(12).generate()
            listOfNotNull(
                palette.vibrantSwatch?.rgb,
                palette.lightVibrantSwatch?.rgb,
                palette.dominantSwatch?.rgb,
                palette.darkVibrantSwatch?.rgb,
                palette.mutedSwatch?.rgb
            )
        }.getOrDefault(emptyList())
        return BrandGlowColors.selectGlowColor(packageName, candidates)
    }

    private fun rasterizeDrawable(drawable: Drawable, sizePx: Int): Bitmap {
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        copy.setBounds(0, 0, sizePx, sizePx)
        copy.draw(canvas)
        return bitmap
    }

    override fun getIconBitmap(appKey: String): ImageBitmap? = iconBitmapCache[appKey]?.second

    override fun launchApp(appKey: String): Boolean {
        val component = componentMap[appKey] ?: return false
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
