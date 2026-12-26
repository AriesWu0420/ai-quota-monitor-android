package com.aiquota.monitor.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aiquota.monitor.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DownloadState(val status: Int,val percent: Int?,val tag: String,val reason: Int = 0)
class ApkInstaller(private val context: Context) {
    private val dm = context.getSystemService(DownloadManager::class.java)
    private val prefs=context.getSharedPreferences("apk_download",Context.MODE_PRIVATE)
    private fun folder(): File {
        val root=checkNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)) { "無法使用下載目錄" }
        return File(root,"updates").apply { mkdirs() }
    }
    fun enqueue(update: AvailableUpdate) {
        cancel()
        val filename="quota-${UUID.randomUUID()}.apk"
        val req=DownloadManager.Request(Uri.parse(update.asset.url))
            .setTitle("AI Quota Monitor ${update.tag}")
            .setDescription("下載 APK，完成後回到 App 安裝")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context,Environment.DIRECTORY_DOWNLOADS,"updates/$filename")
        folder()
        val id=dm.enqueue(req)
        if(!prefs.edit().putLong("id",id).putString("filename",filename).putString("tag",update.tag)
                .putString("digest",update.asset.digest).commit()) {
            dm.remove(id); error("無法保存下載資訊")
        }
    }
    fun state(): DownloadState? {
        val id=prefs.getLong("id",-1)
        if(id<0)return null
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            val tag=prefs.getString("tag","").orEmpty()
            if(!c.moveToFirst())return DownloadState(DownloadManager.STATUS_FAILED,null,tag)
            val status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return DownloadState(status,if(total>0)(done.toDouble()/total*100).toInt().coerceIn(0,100) else null,tag,
                c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)))
        }
    }
    fun cancel() {
        val id=prefs.getLong("id",-1)
        if(id>=0)dm.remove(id)
        prefs.getString("filename",null)?.takeIf { Regex("quota-[a-f0-9-]+\\.apk").matches(it) }?.let { File(folder(),it).delete() }
        prefs.edit().clear().commit()
    }
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()
    fun permissionIntent()=Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${context.packageName}"))
    suspend fun installIntent(): Intent = withContext(Dispatchers.IO) {
        check(canInstall()) { "請先允許此 App 安裝未知來源應用程式" }
        check(state()?.status==DownloadManager.STATUS_SUCCESSFUL) { "下載尚未完成" }
        val filename=checkNotNull(prefs.getString("filename",null))
        require(Regex("quota-[a-f0-9-]+\\.apk").matches(filename))
        val file=File(folder(),filename)
        check(file.isFile && file.length()>0) { "APK 檔案不存在" }
        val digest=prefs.getString("digest",null)
        if(digest?.startsWith("sha256:",true)==true) {
            val sha=MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buf=ByteArray(64*1024)
                while(true){val n=input.read(buf);if(n<0)break;sha.update(buf,0,n)}
            }
            val actual=sha.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
            check(actual.equals(digest.substringAfter(':'),true)) { "APK SHA-256 不一致" }
        }
        verifyPackage(file)
        val uri=FileProvider.getUriForFile(context,"${context.packageName}.fileprovider",file)
        Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File) {
        val pm=context.packageManager
        val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val incoming=checkNotNull(pm.getPackageArchiveInfo(file.absolutePath,flags)) { "無法解析 APK" }
        val installed=pm.getPackageInfo(context.packageName,flags)
        fun certs(p: PackageInfo): Set<String> {
            val signatures=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
            return signatures.orEmpty().map { it.toCharsString() }.toSet()
        }
        check(incoming.packageName==context.packageName) { "APK applicationId 不符" }
        check(certs(incoming).isNotEmpty() && certs(incoming)==certs(installed)) { "APK 簽章與目前 App 不符" }
        val code=if(Build.VERSION.SDK_INT>=28)incoming.longVersionCode else incoming.versionCode.toLong()
        check(code>BuildConfig.VERSION_CODE.toLong()) { "APK versionCode 必須大於目前版本" }
        val tag=SemVer.parse(prefs.getString("tag","").orEmpty())
        val version=SemVer.parse(incoming.versionName.orEmpty())
        check(tag!=null && version!=null && version.compareTo(tag)==0) { "APK versionName 與 Release tag 不符" }
    }
}
