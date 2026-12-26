package com.aiquota.monitor.update

import com.aiquota.monitor.BuildConfig
import com.aiquota.monitor.data.validateRepo
import com.aiquota.monitor.data.wireJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.TimeUnit

@Serializable
data class ReleaseAsset(val name: String,@SerialName("browser_download_url") val url: String,val digest: String? = null)
@Serializable
private data class GitHubRelease(@SerialName("tag_name") val tag: String,val body: String? = null,val assets: List<ReleaseAsset> = emptyList())
data class AvailableUpdate(val tag: String,val notes: String,val asset: ReleaseAsset,val repo: String)

class GitHubUpdates {
    private val client = OkHttpClient.Builder().callTimeout(20,TimeUnit.SECONDS).followRedirects(false).build()
    suspend fun check(repoInput: String): AvailableUpdate? = withContext(Dispatchers.IO) {
        val repo=validateRepo(repoInput)
        val req=Request.Builder().url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept","application/vnd.github+json")
            .header("User-Agent","AI-Quota-Monitor-Android").build()
        client.newCall(req).execute().use { res ->
            check(res.isSuccessful) { "GitHub HTTP ${res.code}（確認公開 Repo 與 Release）" }
            val release=wireJson.decodeFromString<GitHubRelease>(checkNotNull(res.body).string())
            val current=checkNotNull(SemVer.parse(BuildConfig.VERSION_NAME)) { "目前版本非 SemVer" }
            val latest=checkNotNull(SemVer.parse(release.tag)) { "Release tag 需使用 vX.Y.Z" }
            if(latest <= current) return@withContext null
            val apks=release.assets.filter { it.name.endsWith(".apk",true) }
            val asset=apks.firstOrNull { it.name.contains("universal",true) }
                ?: apks.singleOrNull() ?: error("請上傳單一通用 APK，或檔名包含 universal")
            val url=asset.url.toHttpUrl()
            val parts=url.pathSegments
            require(url.isHttps && url.host=="github.com" && url.username.isEmpty() && url.password.isEmpty() &&
                parts.size>=5 && parts.take(2).joinToString("/").equals(repo,true) &&
                parts[2]=="releases" && parts[3]=="download") { "APK 不是指定 Repo 的 Release asset" }
            AvailableUpdate(release.tag,release.body.orEmpty(),asset,repo)
        }
    }
}
