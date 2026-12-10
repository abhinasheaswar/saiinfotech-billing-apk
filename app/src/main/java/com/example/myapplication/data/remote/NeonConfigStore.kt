package com.example.myapplication.data.remote

import android.content.Context
import android.content.SharedPreferences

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

class NeonConfigStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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

    companion object {
        private const val PREFS_NAME = "sai_neon_server_prefs"
        private const val KEY_ENABLED = "neon_enabled"
        private const val KEY_DATABASE_URL = "neon_database_url"
        private const val KEY_API_KEY = "neon_api_key"
        private const val KEY_LAST_SYNCED_AT = "neon_last_synced_at"
        private const val KEY_LAST_SYNC_SUMMARY = "neon_last_sync_summary"
    }
}
