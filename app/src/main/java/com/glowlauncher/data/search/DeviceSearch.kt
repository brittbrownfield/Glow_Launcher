package com.glowlauncher.data.search

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Process
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.glowlauncher.domain.ShortcutPicker
import com.glowlauncher.model.AppEntry

/** A settings page reachable from search. */
data class SettingsEntry(val title: String, val keywords: List<String>, val action: String)

data class ShortcutResult(
    val id: String,
    val packageName: String,
    val label: String,
    val appLabel: String,
    val info: ShortcutInfo
)

data class ContactResult(
    val contactId: Long,
    val lookupKey: String,
    val name: String,
    val phone: String?,
    val photoUri: String?
)

/** Searches the phone beyond app names: app shortcuts, contacts and settings pages. */
object DeviceSearch {

    val settingsEntries: List<SettingsEntry> = listOf(
        SettingsEntry("Wi-Fi", listOf("wifi", "wi-fi", "wireless", "internet", "network"), Settings.ACTION_WIFI_SETTINGS),
        SettingsEntry("Bluetooth", listOf("bluetooth", "bt", "pair", "headphones", "earbuds"), Settings.ACTION_BLUETOOTH_SETTINGS),
        SettingsEntry("Battery", listOf("battery", "power", "charging", "saver"), Intent.ACTION_POWER_USAGE_SUMMARY),
        SettingsEntry("Display & brightness", listOf("display", "brightness", "dark mode", "screen", "font size"), Settings.ACTION_DISPLAY_SETTINGS),
        SettingsEntry("Sound & vibration", listOf("sound", "volume", "ringtone", "vibration", "vibrate"), Settings.ACTION_SOUND_SETTINGS),
        SettingsEntry("Do Not Disturb", listOf("do not disturb", "dnd", "quiet", "silence"), Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS),
        SettingsEntry("Hotspot & tethering", listOf("hotspot", "tether", "tethering"), "android.settings.TETHER_SETTINGS"),
        SettingsEntry("Mobile network", listOf("mobile data", "cellular", "data usage", "sim", "5g", "roaming"), Settings.ACTION_DATA_ROAMING_SETTINGS),
        SettingsEntry("Airplane mode", listOf("airplane", "flight mode"), Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        SettingsEntry("Location", listOf("location", "gps"), Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        SettingsEntry("Notifications", listOf("notifications", "notification"), "android.settings.NOTIFICATION_SETTINGS"),
        SettingsEntry("Apps", listOf("apps", "applications", "app info", "uninstall", "default apps"), Settings.ACTION_APPLICATION_SETTINGS),
        SettingsEntry("Storage", listOf("storage", "space", "free up"), Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        SettingsEntry("Security & privacy", listOf("security", "privacy", "fingerprint", "face unlock", "screen lock", "password"), Settings.ACTION_SECURITY_SETTINGS),
        SettingsEntry("Accessibility", listOf("accessibility"), Settings.ACTION_ACCESSIBILITY_SETTINGS),
        SettingsEntry("Date & time", listOf("date", "time", "time zone", "clock"), Settings.ACTION_DATE_SETTINGS),
        SettingsEntry("Languages & keyboard", listOf("language", "keyboard", "input"), Settings.ACTION_LOCALE_SETTINGS),
        SettingsEntry("NFC & payments", listOf("nfc", "tap to pay", "contactless"), Settings.ACTION_NFC_SETTINGS),
        SettingsEntry("Cast", listOf("cast", "screen cast", "mirror"), Settings.ACTION_CAST_SETTINGS),
        SettingsEntry("Wallpaper", listOf("wallpaper", "background"), Intent.ACTION_SET_WALLPAPER),
        SettingsEntry("Digital Wellbeing", listOf("screen time", "wellbeing", "bedtime"), "android.settings.DIGITAL_WELLBEING_SETTINGS"),
        SettingsEntry("Software update", listOf("update", "system update", "android version"), Settings.ACTION_DEVICE_INFO_SETTINGS),
        SettingsEntry("All settings", listOf("settings"), Settings.ACTION_SETTINGS)
    )

    fun matchSettings(query: String): List<SettingsEntry> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return settingsEntries.filter { e ->
            e.title.lowercase().contains(q) || e.keywords.any { it.startsWith(q) || (q.length >= 4 && q.contains(it)) }
        }.take(4)
    }

    fun openSettings(context: Context, entry: SettingsEntry) {
        val intent = Intent(entry.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    // ---------- App shortcuts (only the default launcher may read these)

    @Volatile private var shortcutCache: List<ShortcutResult>? = null
    @Volatile private var shortcutCacheAt = 0L

    fun loadShortcuts(context: Context, labelFor: (String) -> String): List<ShortcutResult> {
        val now = System.currentTimeMillis()
        shortcutCache?.let { if (now - shortcutCacheAt < 5 * 60_000L) return it }
        val la = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
        if (!runCatching { la.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val query = LauncherApps.ShortcutQuery().setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
        )
        val list = runCatching { la.getShortcuts(query, Process.myUserHandle()) }.getOrNull().orEmpty()
        val results = list.filter { it.isEnabled }.map {
            ShortcutResult(
                id = "${it.`package`}/${it.id}",
                packageName = it.`package`,
                label = (it.shortLabel ?: it.longLabel ?: "").toString(),
                appLabel = labelFor(it.`package`),
                info = it
            )
        }.filter { it.label.isNotBlank() }.distinctBy { it.id }
        shortcutCache = results
        shortcutCacheAt = now
        return results
    }

    /** What [app] offers in its hold menu, always read fresh because apps change these as you use them. */
    fun appShortcuts(context: Context, app: AppEntry): List<ShortcutResult> {
        val la = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
        if (!runCatching { la.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setActivity(ComponentName(app.packageName, app.activityName))
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val usable = runCatching { la.getShortcuts(query, Process.myUserHandle()) }.getOrNull().orEmpty()
            .filter { it.isEnabled && !(it.shortLabel ?: it.longLabel).isNullOrBlank() }
        return ShortcutPicker.pick(usable, { it.isDeclaredInManifest }, { it.rank }).map {
            ShortcutResult("${it.`package`}/${it.id}", it.`package`, (it.shortLabel?.takeIf(CharSequence::isNotBlank) ?: it.longLabel).toString(), app.label, it)
        }
    }

    fun invalidateShortcuts() { shortcutCache = null }

    /** Shortcut label matches first; then shortcuts of apps whose name matches. */
    fun matchShortcuts(all: List<ShortcutResult>, query: String): List<ShortcutResult> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val byLabel = all.filter { it.label.lowercase().split(" ").any { w -> w.startsWith(q) } || it.label.lowercase().startsWith(q) }
        val byApp = all.filter { it.appLabel.lowercase().startsWith(q) || it.appLabel.lowercase().split(" ").any { w -> w.startsWith(q) } }
        return (byLabel + byApp).distinctBy { it.id }.take(6)
    }

    fun startShortcut(context: Context, s: ShortcutResult): Boolean {
        val la = context.getSystemService(LauncherApps::class.java) ?: return false
        return runCatching { la.startShortcut(s.info, null, null); true }.getOrDefault(false)
    }

    private val iconCache = HashMap<String, ImageBitmap?>()

    fun shortcutIcon(context: Context, s: ShortcutResult): ImageBitmap? = synchronized(iconCache) {
        // An app can give the same shortcut a new picture.
        iconCache.getOrPut("${s.id}@${s.info.lastChangedTimestamp}") {
            runCatching {
                val la = context.getSystemService(LauncherApps::class.java)
                val d = la.getShortcutIconDrawable(s.info, context.resources.displayMetrics.densityDpi) ?: return@runCatching null
                val size = (40 * context.resources.displayMetrics.density).toInt()
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, size, size)
                d.draw(Canvas(bmp))
                bmp.asImageBitmap()
            }.getOrNull()
        }
    }

    // ---------- Contacts

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun searchContacts(context: Context, query: String, limit: Int = 4): List<ContactResult> {
        val q = query.trim()
        if (q.length < 2 || !hasContactsPermission(context)) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(q))
        val out = mutableListOf<ContactResult>()
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                    ContactsContract.Contacts.HAS_PHONE_NUMBER
                ),
                null, null,
                null
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    val hasPhone = c.getInt(4) > 0
                    out += ContactResult(
                        contactId = id,
                        lookupKey = c.getString(1).orEmpty(),
                        name = c.getString(2).orEmpty(),
                        phone = if (hasPhone) primaryPhone(context, id) else null,
                        photoUri = c.getString(3)
                    )
                }
            }
        }
        return out.filter { it.name.isNotBlank() }
    }

    private fun primaryPhone(context: Context, contactId: Long): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC"
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun openContact(context: Context, c: ContactResult) {
        val uri = ContactsContract.Contacts.getLookupUri(c.contactId, c.lookupKey)
            ?: ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, c.contactId)
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun call(context: Context, phone: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun text(context: Context, phone: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun contactPhoto(context: Context, c: ContactResult): ImageBitmap? = synchronized(iconCache) {
        val key = "contact_${c.contactId}"
        iconCache.getOrPut(key) {
            val uri = c.photoUri ?: return@getOrPut null
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                    android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    // ---------- Web

    fun webSearch(context: Context, query: String) {
        val q = query.trim()
        val web = Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(web) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun playStoreSearch(context: Context, query: String) {
        val q = Uri.encode(query.trim())
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$q&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=$q&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
