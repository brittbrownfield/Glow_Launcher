package com.glowlauncher.data.catchup

import android.content.Context
import com.glowlauncher.domain.CatchUpClassifier
import com.glowlauncher.model.CatchUpItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class CatchUpDigestStore(context: Context) {

    private val digestFile = File(context.applicationContext.filesDir, "catchup_digest.json")
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(nowMs: Long = System.currentTimeMillis()): List<CatchUpItem> {
        synchronized(lock) {
            if (!digestFile.exists()) return emptyList()
            val raw = runCatching { digestFile.readText() }.getOrNull().orEmpty()
            if (raw.isBlank()) return emptyList()
            val decoded = runCatching { json.decodeFromString<List<CatchUpItem>>(raw) }
                .getOrDefault(emptyList())
            return CatchUpClassifier.pruneExpired(decoded, nowMs)
        }
    }

    fun save(items: List<CatchUpItem>, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val pruned = CatchUpClassifier.pruneExpired(items, nowMs)
                .take(CatchUpClassifier.DEFAULT_MAX_ITEMS)
            val encoded = json.encodeToString(pruned)
            val tmpFile = File(digestFile.parentFile, "catchup_digest.json.tmp")
            runCatching {
                tmpFile.writeText(encoded)
                if (!tmpFile.renameTo(digestFile)) {
                    digestFile.writeText(encoded)
                    tmpFile.delete()
                }
            }
        }
    }
}
