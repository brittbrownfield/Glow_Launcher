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

class GlowWidgetHostManager(context: Context) {

    companion object {
        const val HOST_ID = 1024
    }

    private val appContext = context.applicationContext
    private val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    val appWidgetHost: AppWidgetHost = AppWidgetHost(appContext, HOST_ID)
    private val cachedViews = ConcurrentHashMap<Int, AppWidgetHostView>()

    fun startListening() {
        runCatching { appWidgetHost.startListening() }
    }

    fun stopListening() {
        runCatching { appWidgetHost.stopListening() }
    }

    fun allocateId(): Int = appWidgetHost.allocateAppWidgetId()

    fun deleteId(appWidgetId: Int) {
        cachedViews.remove(appWidgetId)
        runCatching { appWidgetHost.deleteAppWidgetId(appWidgetId) }
    }

    fun getAppWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? {
        return runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull()
    }

    fun tryBindWidget(appWidgetId: Int, provider: ComponentName): Boolean {
        return runCatching {
            appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider)
        }.getOrDefault(false)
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
    ): AppWidgetHostView {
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
        return view
    }

    fun loadInstalledWidgets(): List<InstalledWidgetOption> {
        val pm = appContext.packageManager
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

            val spanX = info.targetCellWidth.takeIf { it > 0 }
                ?: ceil((info.minWidth + 30.0) / 70.0).toInt().coerceIn(2, 4)
            val spanY = info.targetCellHeight.takeIf { it > 0 }
                ?: ceil((info.minHeight + 30.0) / 70.0).toInt().coerceIn(1, 4)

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
