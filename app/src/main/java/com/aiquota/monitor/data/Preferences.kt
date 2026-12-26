package com.aiquota.monitor.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

data class Config(
    val workerUrl: String = "",
    val token: String = "",
    val githubRepo: String = "YOUR_GITHUB_USER/ai-quota-monitor-android",
    val mock: Boolean = true,
    val autoCheck: Boolean = false
)
val wireJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Suppress("DEPRECATION")
class Preferences(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context, "quota_secure", MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun config() = Config(
        prefs.getString("worker_url","").orEmpty(), prefs.getString("token","").orEmpty(),
        prefs.getString("github_repo","YOUR_GITHUB_USER/ai-quota-monitor-android").orEmpty(),
        prefs.getBoolean("mock",true), prefs.getBoolean("auto_check",false)
    )
    fun saveConfig(c: Config, clearApi: Boolean) {
        val edit = prefs.edit().putString("worker_url",c.workerUrl).putString("token",c.token)
            .putString("github_repo",c.githubRepo).putBoolean("mock",c.mock).putBoolean("auto_check",c.autoCheck)
        if (clearApi) edit.remove("api_cache")
        check(edit.commit()) { "無法儲存設定" }
    }
    fun readCache(mock: Boolean): QuotaSnapshot? = prefs.getString(if (mock) "mock_cache" else "api_cache",null)?.let {
        runCatching { wireJson.decodeFromString<QuotaSnapshot>(it) }.getOrNull()?.takeIf { it.schemaVersion == 1 }
    }
    fun writeCache(mock: Boolean, snapshot: QuotaSnapshot) {
        check(prefs.edit().putString(if (mock) "mock_cache" else "api_cache",wireJson.encodeToString(snapshot)).commit()) { "無法儲存快取" }
    }
}
