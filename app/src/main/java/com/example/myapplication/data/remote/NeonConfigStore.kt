package com.example.myapplication.data.remote

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class NeonServerConfig(
    val enabled: Boolean = true,
    val databaseUrl: String = DEFAULT_DATABASE_URL,
    val apiKey: String = DEFAULT_API_KEY,
    val lastSyncedAt: Long = 0L,
    val lastSyncSummary: String = ""
) {
    companion object {
        const val DEFAULT_DATABASE_URL =
            "postgresql://neondb_owner:npg_Ozre7xH6nmDu@ep-soft-feather-bi3kuuci-pooler.c-5.ap-southeast-1.aws.neon.tech/neondb?channel_binding=require&sslmode=require"
        const val DEFAULT_API_KEY = "Samsung@123"
    }
}

data class PendingCloudDelete(
    val entityType: String,
    val recordKey: String,
    val payloadJson: String = "",
    val deletedAtMs: Long = System.currentTimeMillis()
)

class NeonConfigStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val queueLock = Any()

    fun load(): NeonServerConfig {
        return NeonServerConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            databaseUrl = prefs.getString(KEY_DATABASE_URL, NeonServerConfig.DEFAULT_DATABASE_URL)
                ?.ifBlank { NeonServerConfig.DEFAULT_DATABASE_URL }
                ?: NeonServerConfig.DEFAULT_DATABASE_URL,
            apiKey = prefs.getString(KEY_API_KEY, NeonServerConfig.DEFAULT_API_KEY)
                ?: NeonServerConfig.DEFAULT_API_KEY,
            lastSyncedAt = prefs.getLong(KEY_LAST_SYNCED_AT, 0L),
            lastSyncSummary = prefs.getString(KEY_LAST_SYNC_SUMMARY, "") ?: ""
        )
    }

    fun save(enabled: Boolean, databaseUrl: String, apiKey: String): NeonServerConfig {
        val cleanUrl = databaseUrl.trim()
        val cleanKey = apiKey.trim()
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_DATABASE_URL, cleanUrl)
            .putString(KEY_API_KEY, cleanKey)
            .apply()
        return load()
    }

    fun recordSyncSuccess(summary: String) {
        prefs.edit()
            .putLong(KEY_LAST_SYNCED_AT, System.currentTimeMillis())
            .putString(KEY_LAST_SYNC_SUMMARY, summary)
            .apply()
    }

    fun enqueuePendingDelete(item: PendingCloudDelete) {
        synchronized(queueLock) {
            val current = readPendingDeletesLocked().filterNot {
                it.entityType == item.entityType && it.recordKey == item.recordKey
            } + item
            writePendingDeletesLocked(current)

            // Deleting supersedes any pending tombstone-clear for the same record
            val clears = readPendingTombstoneClearsLocked().toMutableSet()
            if (clears.remove(encodeKey(item.entityType, item.recordKey))) {
                writePendingTombstoneClearsLocked(clears)
            }
        }
    }

    fun removePendingDelete(entityType: String, recordKey: String) {
        synchronized(queueLock) {
            val current = readPendingDeletesLocked()
            val updated = current.filterNot {
                it.entityType == entityType && it.recordKey == recordKey
            }
            if (updated.size != current.size) {
                writePendingDeletesLocked(updated)
            }
        }
    }

    fun getPendingDeletes(): List<PendingCloudDelete> = synchronized(queueLock) {
        readPendingDeletesLocked()
    }

    fun enqueueTombstoneClear(entityType: String, recordKey: String) {
        synchronized(queueLock) {
            // Re-creating/updating supersedes any queued delete for the same record
            val deletes = readPendingDeletesLocked()
            val filteredDeletes = deletes.filterNot {
                it.entityType == entityType && it.recordKey == recordKey
            }
            if (filteredDeletes.size != deletes.size) {
                writePendingDeletesLocked(filteredDeletes)
            }

            val clears = readPendingTombstoneClearsLocked().toMutableSet()
            if (clears.add(encodeKey(entityType, recordKey))) {
                writePendingTombstoneClearsLocked(clears)
            }
        }
    }

    fun removeTombstoneClear(entityType: String, recordKey: String) {
        synchronized(queueLock) {
            val clears = readPendingTombstoneClearsLocked().toMutableSet()
            if (clears.remove(encodeKey(entityType, recordKey))) {
                writePendingTombstoneClearsLocked(clears)
            }
        }
    }

    fun getPendingTombstoneClears(): List<Pair<String, String>> = synchronized(queueLock) {
        readPendingTombstoneClearsLocked().mapNotNull { encoded ->
            val sep = encoded.indexOf('|')
            if (sep <= 0 || sep >= encoded.length - 1) null
            else encoded.substring(0, sep) to encoded.substring(sep + 1)
        }
    }

    fun hasPendingCloudOperations(): Boolean = synchronized(queueLock) {
        readPendingDeletesLocked().isNotEmpty() || readPendingTombstoneClearsLocked().isNotEmpty()
    }

    private fun readPendingDeletesLocked(): List<PendingCloudDelete> {
        val raw = prefs.getString(KEY_PENDING_DELETES, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = obj.optString("entityType").trim()
                    val key = obj.optString("recordKey").trim()
                    if (type.isNotBlank() && key.isNotBlank()) {
                        add(
                            PendingCloudDelete(
                                entityType = type,
                                recordKey = key,
                                payloadJson = obj.optString("payloadJson", ""),
                                deletedAtMs = obj.optLong("deletedAtMs", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writePendingDeletesLocked(items: List<PendingCloudDelete>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("entityType", item.entityType)
                    put("recordKey", item.recordKey)
                    put("payloadJson", item.payloadJson)
                    put("deletedAtMs", item.deletedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_PENDING_DELETES, arr.toString()).apply()
    }

    private fun readPendingTombstoneClearsLocked(): Set<String> {
        return prefs.getStringSet(KEY_PENDING_TOMBSTONE_CLEARS, emptySet())?.toSet() ?: emptySet()
    }

    private fun writePendingTombstoneClearsLocked(keys: Set<String>) {
        prefs.edit().putStringSet(KEY_PENDING_TOMBSTONE_CLEARS, keys).apply()
    }

    private fun encodeKey(entityType: String, recordKey: String): String = "$entityType|$recordKey"

    companion object {
        private const val PREFS_NAME = "sai_neon_server_prefs"
        private const val KEY_ENABLED = "neon_enabled"
        private const val KEY_DATABASE_URL = "neon_database_url"
        private const val KEY_API_KEY = "neon_api_key"
        private const val KEY_LAST_SYNCED_AT = "neon_last_synced_at"
        private const val KEY_LAST_SYNC_SUMMARY = "neon_last_sync_summary"
        private const val KEY_PENDING_DELETES = "neon_pending_cloud_deletes"
        private const val KEY_PENDING_TOMBSTONE_CLEARS = "neon_pending_tombstone_clears"
    }
}
