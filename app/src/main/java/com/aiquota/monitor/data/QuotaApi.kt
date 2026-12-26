package com.aiquota.monitor.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.util.concurrent.TimeUnit

fun normalizeWorkerUrl(value: String): String {
    val url = value.trim().trimEnd('/').toHttpUrl()
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) {
        "Worker URL 必須為 HTTPS，且不可含帳密、查詢參數或錨點"
    }
    return url.toString().trimEnd('/').removeSuffix("/quota").trimEnd('/')
}
fun validateRepo(value: String): String {
    val repo = value.trim()
    require(Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}").matches(repo) &&
        repo.substringAfter('/') !in setOf(".","..")) { "Repository 格式應為 owner/repo" }
    return repo
}
class QuotaApi {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(10,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build()
    fun get(c: Config): QuotaSnapshot = request(c,null)
    fun reserve(c: Config,id: String,enabled: Boolean,count: Int): QuotaSnapshot {
        require(id in platformNames && count in 0..9999)
        return request(c,wireJson.encodeToString(ReserveRequest(platforms = mapOf(id to ReservePlatformPatch(ReservePatch(enabled,count))))))
    }
    private fun request(c: Config, body: String?): QuotaSnapshot {
        require(c.token.isNotBlank() && c.token.none { it.isWhitespace() }) { "請輸入有效 API_TOKEN" }
        val r = Request.Builder().url(normalizeWorkerUrl(c.workerUrl) + "/quota")
            .header("Authorization","Bearer ${c.token}")
            .header("Accept","application/json")
        if (body != null) r.post(body.toRequestBody("application/json".toMediaType()))
        return client.newCall(r.build()).execute().use { response ->
            check(response.isSuccessful) { "Worker HTTP ${response.code}（請確認 URL、Token 或稍後再試）" }
            val snapshot = wireJson.decodeFromString<QuotaSnapshot>(checkNotNull(response.body).string())
            require(snapshot.schemaVersion == 1) { "不支援的 schemaVersion" }
            for (p in snapshot.platforms.values) {
                require(p.pools == null || (parseTime(p.quotaUpdatedAt) != null && p.pools.all {
                    it.remainingPercent == null || (it.remainingPercent.isFinite() && it.remainingPercent in 0.0..100.0)
                })) { "額度資料格式錯誤" }
                require(p.reserve == null || (p.reserve.count in 0..9999 && parseTime(p.reserve.updatedAt) != null)) { "備用額度格式錯誤" }
            }
            snapshot
        }
    }
}
