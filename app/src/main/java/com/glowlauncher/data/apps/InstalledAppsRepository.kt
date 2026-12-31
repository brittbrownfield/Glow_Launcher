package com.glowlauncher.data.apps

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.IconChoice
import com.glowlauncher.model.IconRef
import com.glowlauncher.model.LauncherLayoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

interface InstalledAppsSource {
    val appsFlow: StateFlow<List<AppEntry>>
    val glowColorsFlow: StateFlow<Map<String, Int>>
    /** Goes up when icons have been redrawn. */
    val iconEpochFlow: StateFlow<Int>
    fun getIconBitmap(appKey: String): ImageBitmap?
    fun launchApp(appKey: String): Boolean
    fun openAppInfo(packageName: String)
    fun requestUninstall(packageName: String)
    fun isPackageReplacing(packageName: String): Boolean
    fun isPackageInstalled(packageName: String): Boolean
    fun unregister()
    fun computeDefaultSeedLayout(apps: List<AppEntry>): LauncherLayoutState
}

class InstalledAppsRepository(
    context: Context,
    iconChoiceFlow: Flow<IconChoice> = flowOf(IconChoice())
) : InstalledAppsSource {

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

    private val _iconEpochFlow = MutableStateFlow(0)
    override val iconEpochFlow: StateFlow<Int> = _iconEpochFlow.asStateFlow()

    /** [stamp] says what it was drawn from; a different one means it's out of date. */
    private class Look(val stamp: String, val bitmap: Bitmap?, val glow: Int, val changed: Boolean) {
        val image: ImageBitmap? = bitmap?.asImageBitmap()
    }

    private class IconPlan(val stamp: String, val chosen: Pair<IconPack, String>?, val pack: IconPack?, val onlyIcon: Boolean, val day: Int, val dark: Boolean = false)

    private val lookCache = ConcurrentHashMap<String, Look>()
    /** What each app looked like before, so going between light and dark mode doesn't draw it all again. */
    private val lastLooks = ConcurrentHashMap<String, Look>()
    private var openedPacks: Map<String, IconPack> = emptyMap()
    @Volatile private var choice: IconChoice? = null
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

    private val dayWatcher = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (choice?.pack?.isNotEmpty() == true) refreshApps()
        }
    }

    init {
        launcherApps.registerCallback(callback)
        // Some packs draw today's date on calendar apps.
        ContextCompat.registerReceiver(
            appContext,
            dayWatcher,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        scope.launch {
            iconChoiceFlow.distinctUntilChanged().collect {
                choice = it
                refreshApps()
            }
        }
    }

    override fun unregister() {
        runCatching { launcherApps.unregisterCallback(callback) }
        runCatching { appContext.unregisterReceiver(dayWatcher) }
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
                // Nothing is drawn until the choice is known, or packs would flash the usual icons first.
                val wanted = choice ?: return@withLock
                // Mid-update the pack can't be read; another refresh follows when it's back.
                if (wanted.pack in replacingPackages) return@withLock
                val activityList: List<LauncherActivityInfo> = runCatching {
                    launcherApps.getActivityList(null, userHandle)
                }.getOrDefault(emptyList())

                val entries = mutableListOf<AppEntry>()
                val infos = HashMap<String, LauncherActivityInfo>()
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

                    infos[entry.key] = info
                }

                val icons = wanted.takeIf { it != IconChoice() }?.let { openPacks(it, entries) }
                val changed = HashMap<String, AppIconLook>()
                var redrawn = false
                val looks = coroutineScope {
                    entries.map { entry ->
                        async {
                            val plan = planIcon(entry, wanted, icons, entries)
                            listOfNotNull(lookCache[entry.key], lastLooks[entry.key]).firstOrNull { it.stamp == plan.stamp }
                                ?: drawIcon(entry, infos.getValue(entry.key), plan)
                        }
                    }.awaitAll()
                }
                // Swapped in together, so Home never shows a mix of old and new.
                entries.zip(looks) { entry, look ->
                    val before = lookCache.put(entry.key, look)
                    if (before !== look) {
                        redrawn = true
                        if (before != null) lastLooks[entry.key] = before
                    }
                    colors[entry.key] = look.glow
                    if (look.changed && look.bitmap != null) changed.putIfAbsent(entry.packageName, AppIconLook(look.bitmap, look.glow))
                }

                // Evict removed apps from caches cleanly
                componentMap.keys.retainAll(activeKeys)
                lookCache.keys.retainAll(activeKeys)
                lastLooks.keys.retainAll(activeKeys)

                _glowColorsFlow.value = colors
                _appsFlow.value = entries.sortedBy { it.label.lowercase() }
                if (redrawn) {
                    _iconEpochFlow.value++
                    IconPacks.looks.value = changed
                }
            }
        }
    }

    /** The packs this choice needs, reusing ones already read while they and the app list are the same. */
    private fun openPacks(wanted: IconChoice, entries: List<AppEntry>): Map<String, IconPack> {
        val packages = entries.mapTo(HashSet()) { it.packageName }
        val names = wanted.overrides.values.mapNotNull { IconRef.parse(it)?.pack } + wanted.pack
        return names.filter { it.isNotEmpty() && it != IconChoice.DARK }.distinct().mapNotNull { name ->
            val fresh = IconPacks.open(appContext, name, packages) ?: return@mapNotNull null
            openedPacks[name]?.takeIf { it.id == fresh.id && it.packages.containsAll(packages) } ?: fresh
        }.associateBy { it.packageName }.also { openedPacks = it }
    }

    private fun planIcon(entry: AppEntry, wanted: IconChoice, packs: Map<String, IconPack>?, entries: List<AppEntry>): IconPlan {
        val override = wanted.overrides[entry.key]
        if (override == IconChoice.DARK || (override == null && wanted.pack == IconChoice.DARK)) {
            return IconPlan("${entry.versionCode}|dark", null, null, false, 0, dark = true)
        }
        if (packs.isNullOrEmpty() || override == IconRef.OWN) return IconPlan("${entry.versionCode}", null, null, false, 0)
        val chosen = override?.let(IconRef::parse)?.let { ref -> packs[ref.pack]?.let { it to ref.picture } }
        val pack = packs[wanted.pack]
        val onlyIcon = entries.count { it.packageName == entry.packageName } == 1
        val day = LocalDate.now().dayOfMonth
        val pictures = pack?.filter?.picturesFor(entry.key, onlyIcon, day)
        return IconPlan("${entry.versionCode}|${chosen?.first?.id}|${chosen?.second}|${pack?.id}|$pictures", chosen, pack, onlyIcon, day)
    }

    private fun drawIcon(entry: AppEntry, info: LauncherActivityInfo, plan: IconPlan): Look {
        val own by lazy { runCatching { info.getBadgedIcon(0) }.getOrNull() }
        val ownBitmap by lazy { own?.let { runCatching { IconArt.raster(it, IconArt.SIZE) }.getOrNull() } }
        val ownGlow by lazy { BrandGlowColors.selectGlowColor(entry.packageName, ownBitmap?.let(::glowCandidates).orEmpty()) }
        if (plan.dark) {
            val dark = own?.let { runCatching { IconArt.dark(it) }.getOrNull() }
            return Look(plan.stamp, dark ?: ownBitmap, ownGlow, changed = dark != null)
        }
        val dressed = runCatching {
            plan.chosen?.let { (pack, name) -> pack.picture(name)?.let { raw -> IconArt.fit(raw)?.let { PackIcon(raw, it, framed = false) } } }
                ?: plan.pack?.iconFor(entry.key, plan.onlyIcon, plan.day) { own }
        }.getOrNull()
        if (dressed == null) return Look(plan.stamp, ownBitmap, ownGlow, changed = false)
        // A framed icon is still the app's own, and a one-tone pack has no color to give, so both keep the app's glow.
        val glow = if (dressed.framed) ownGlow else BrandGlowColors.firstUsable(glowCandidates(dressed.raw)) ?: ownGlow
        return Look(plan.stamp, dressed.icon, glow, changed = true)
    }

    private fun glowCandidates(bitmap: Bitmap): List<Int> = runCatching {
        val palette = Palette.from(bitmap).maximumColorCount(12).generate()
        listOfNotNull(
            palette.vibrantSwatch?.rgb,
            palette.lightVibrantSwatch?.rgb,
            palette.dominantSwatch?.rgb,
            palette.darkVibrantSwatch?.rgb,
            palette.mutedSwatch?.rgb
        )
    }.getOrDefault(emptyList())

    override fun getIconBitmap(appKey: String): ImageBitmap? = lookCache[appKey]?.image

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
