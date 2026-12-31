package com.glowlauncher.data.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

data class InstalledWidgetOption(
    val provider: ComponentName,
    val appLabel: String,
    val widgetLabel: String,
    val packageName: String,
    val defaultSpanX: Int,
    val defaultSpanY: Int,
    val providerInfo: AppWidgetProviderInfo
)

class GlowWidgetHostManager private constructor(context: Context) {

    companion object {
        const val HOST_ID = 1024

        @Volatile
        private var instance: GlowWidgetHostManager? = null

        fun getInstance(context: Context): GlowWidgetHostManager {
            return instance ?: synchronized(this) {
                instance ?: GlowWidgetHostManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val appContext = context.applicationContext
    private val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    val appWidgetHost: AppWidgetHost = AppWidgetHost(appContext, HOST_ID)
    private val cachedViews = ConcurrentHashMap<Int, AppWidgetHostView>()

    /** Last size each widget was told about, so it can be re-sent on return. */
    private val lastSizes = ConcurrentHashMap<Int, android.util.SizeF>()

    fun rememberSize(appWidgetId: Int, size: android.util.SizeF) { lastSizes[appWidgetId] = size }

    fun startListening() {
        runCatching { appWidgetHost.startListening() }
        // An update sent while we weren't listening can be lost, leaving a widget blank until
        // it's resized. Re-sending its size asks the app to redraw it, same as a resize does.
        cachedViews.forEach { (id, view) ->
            val size = lastSizes[id] ?: return@forEach
            runCatching { view.updateAppWidgetSize(android.os.Bundle.EMPTY, listOf(size)) }
        }
    }

    fun stopListening() {
        runCatching { appWidgetHost.stopListening() }
    }

    fun clearViewCache() {
        cachedViews.values.forEach { view ->
            (view.parent as? ViewGroup)?.removeView(view)
        }
        cachedViews.clear()
    }

    fun allocateId(): Int = appWidgetHost.allocateAppWidgetId()

    fun deleteId(appWidgetId: Int) {
        cachedViews.remove(appWidgetId)?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
        }
        runCatching { appWidgetHost.deleteAppWidgetId(appWidgetId) }
    }

    fun getAppWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? {
        return runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull()
    }

    fun findProviderInfo(provider: ComponentName): AppWidgetProviderInfo? {
        return runCatching {
            appWidgetManager.installedProviders.firstOrNull { it.provider == provider }
        }.getOrNull()
    }

    fun tryBindWidget(appWidgetId: Int, provider: ComponentName): Boolean {
        return runCatching {
            appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider)
        }.getOrDefault(false)
    }

    /** Keeps a restored widget that's still ours, or makes a new one if Android allows it without asking. */
    fun revive(widget: com.glowlauncher.model.WidgetSlot): com.glowlauncher.model.WidgetSlot? {
        val provider = ComponentName(widget.providerPackage, widget.providerClass)
        if (getAppWidgetInfo(widget.appWidgetId)?.provider == provider) return widget
        // One with its own setup screen would come back blank.
        val info = findProviderInfo(provider)?.takeIf { it.configure == null } ?: return null
        val id = allocateId()
        if (tryBindWidget(id, info.provider)) return widget.copy(appWidgetId = id)
        deleteId(id)
        return null
    }

    fun createBindIntent(appWidgetId: Int, provider: ComponentName): Intent {
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }
    }

    fun createOrReuseHostView(
        activityContext: Context,
        appWidgetId: Int,
        info: AppWidgetProviderInfo
    ): AppWidgetHostView? {
        return runCatching {
            val existing = cachedViews[appWidgetId]
            val view = if (existing != null) {
                existing
            } else {
                appWidgetHost.createView(activityContext, appWidgetId, info).also { created ->
                    created.setAppWidget(appWidgetId, info)
                    cachedViews[appWidgetId] = created
                }
            }
            (view.parent as? ViewGroup)?.removeView(view)
            view
        }.getOrNull()
    }

    fun loadInstalledWidgets(): List<InstalledWidgetOption> {
        val pm = appContext.packageManager
        val density = appContext.resources.displayMetrics.density.coerceAtLeast(1f)
        val providers = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
        return providers.mapNotNull { info ->
            val provider = info.provider ?: return@mapNotNull null
            val pkg = provider.packageName
            if (pkg == appContext.packageName) return@mapNotNull null
            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull().orEmpty().ifEmpty { pkg.substringAfterLast('.') }

            val widgetLabel = runCatching { info.loadLabel(pm)?.trim().orEmpty() }
                .getOrDefault("")
                .ifEmpty { appLabel }

            // minWidth/minHeight are in pixels — convert to dp before computing 70dp cell spans
            val minWidthDp = info.minWidth / density
            val minHeightDp = info.minHeight / density
            val spanX = info.targetCellWidth.takeIf { it > 0 }
                ?: ceil((minWidthDp + 30.0) / 70.0).toInt().coerceIn(2, 4)
            val spanY = info.targetCellHeight.takeIf { it > 0 }
                ?: ceil((minHeightDp + 30.0) / 70.0).toInt().coerceIn(1, 4)

            InstalledWidgetOption(
                provider = provider,
                appLabel = appLabel,
                widgetLabel = widgetLabel,
                packageName = pkg,
                defaultSpanX = spanX.coerceIn(2, 4),
                defaultSpanY = spanY.coerceIn(1, 4),
                providerInfo = info
            )
        }.sortedWith(
            compareBy<InstalledWidgetOption> { it.appLabel.lowercase() }
                .thenBy { it.widgetLabel.lowercase() }
        )
    }
}
