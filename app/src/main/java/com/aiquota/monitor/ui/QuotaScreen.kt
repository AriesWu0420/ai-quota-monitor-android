package com.aiquota.monitor.ui

import android.Manifest
import android.app.DownloadManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aiquota.monitor.BuildConfig
import com.aiquota.monitor.data.*
import com.aiquota.monitor.update.*
import com.aiquota.monitor.widget.QuotaWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private val background=Color(0xFF0B1018)
private val card=Color(0xFF131B27)
private val ink=Color(0xFFF1F5FA)
private val muted=Color(0xFFADB9C9)
private val orange=Color(0xFFF3BC68)
private fun toneColor(t:QuotaTone)=when(t) {
    QuotaTone.NORMAL -> Color(0xFF78E0AD)
    QuotaTone.WARNING -> orange
    QuotaTone.EMPTY -> Color(0xFFFF8592)
    QuotaTone.UNKNOWN -> muted
}
private val scheme=darkColorScheme(primary=Color(0xFF80B8FF),onPrimary=Color(0xFF10243C),background=background,
    onBackground=ink,surface=card,onSurface=ink,surfaceVariant=Color(0xFF233043),onSurfaceVariant=muted)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotaScreen(activity: ComponentActivity) {
    val repo=remember { QuotaRepository.get(activity.applicationContext) }
    val config by repo.config.collectAsStateWithLifecycle()
    val snapshot by repo.snapshot.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    val updates=remember { GitHubUpdates() }
    val installer=remember { ApkInstaller(activity.applicationContext) }
    var setting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(Instant.now()) }
    var available by remember { mutableStateOf<AvailableUpdate?>(null) }
    var download by remember { mutableStateOf<DownloadState?>(null) }
    var awaitingPermission by remember { mutableStateOf(false) }
    var reserveCooling by remember { mutableStateOf(false) }
    var reserveNeedsRefresh by remember { mutableStateOf(false) }
    var downloadAfterPermission by remember { mutableStateOf<AvailableUpdate?>(null) }
    fun runTask(block: suspend () -> Unit) {
        if(busy)return
        busy=true;message=""
        scope.launch {
            try { block() } catch(e:CancellationException){throw e}
            catch(e:Exception){message=e.message ?: "操作失敗"}
            finally { busy=false }
        }
    }
    fun refresh()=runTask {
        try { repo.refresh();reserveNeedsRefresh=false;message=if(config.mock)"Mock 資料未連線；已重繪" else "額度已同步" }
        finally { QuotaWidget().updateAll(activity) }
    }
    fun checkUpdate()=runTask {
        available=updates.check(config.githubRepo)
        if(available==null)message="目前已是最新版本"
    }
    fun startDownload(update: AvailableUpdate) {
        runTask {
            installer.enqueue(update);download=installer.state();available=null
            message="已開始下載；完成後按安裝 APK"
        }
    }
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val pending=downloadAfterPermission
        downloadAfterPermission=null
        if(pending!=null)startDownload(pending)
    }
    val unknownSources=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        awaitingPermission=false
        if(installer.canInstall()) runTask { activity.startActivity(installer.installIntent()) }
        else message="未授權安裝；APK 保留，之後可再試"
    }
    fun install() {
        if(installer.canInstall())runTask { activity.startActivity(installer.installIntent()) }
        else awaitingPermission=true
    }
    LaunchedEffect(Unit) {
        refresh()
        if(config.autoCheck) {
            // Wait until initial refresh releases the shared UI task.
            while(busy)delay(100)
            checkUpdate()
        }
    }
    LaunchedEffect(Unit) {
        while(true) {
            now=Instant.now()
            download=runCatching { installer.state() }.getOrNull()
            delay(1000)
        }
    }
    MaterialTheme(colorScheme=scheme) {
        Scaffold(topBar={
            TopAppBar(title={Column { Text("AI Quota Monitor",fontWeight=FontWeight.Bold)
                Text(if(config.mock)"離線 Mock · 範例資料" else "Worker API",style=MaterialTheme.typography.labelSmall,color=muted)}},
                actions={
                    TextButton(enabled=!busy,onClick={if(setting)setting=false else refresh()}) { Text(if(setting)"返回" else "↻ 更新") }
                    TextButton(enabled=!busy,onClick={setting=!setting}){Text(if(setting)"詳情" else "設定")}
                })
        }) { inset ->
            Column(Modifier.fillMaxSize().background(background).padding(inset).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(message.isNotEmpty())Text(message,color=orange,style=MaterialTheme.typography.bodySmall)
                if(setting) {
                    SettingsPanel(config,busy,
                        onSave={draft->runTask{
                            repo.saveConfig(draft);setting=false
                            try {repo.refresh();reserveNeedsRefresh=false;message="設定已保存"} finally {QuotaWidget().updateAll(activity)}
                        }},
                        onTest={draft->runTask{
                            val count=repo.testConnection(draft)
                            message="連線成功 · 讀取 $count 個平台（未修改設定）"
                        }},
                        onReset={runTask {repo.resetMock();QuotaWidget().updateAll(activity);message="Mock 已重設"}})
                } else {
                    for((id,name) in platformNames) {
                        val p=snapshot.platforms[id]
                        PlatformCard(name,p,now,busy||reserveCooling||reserveNeedsRefresh,{enabled,count->
                            runTask {
                                reserveCooling=true
                                try {
                                    repo.editReserve(id,enabled,count)
                                    QuotaWidget().updateAll(activity)
                                    message="備用額度已更新"
                                } catch(e:Exception) {
                                    // A timed-out write may have succeeded; do not blindly retry.
                                    reserveNeedsRefresh=true
                                    message="回寫結果未確認：${e.message}；請先重新整理"
                                    if(e is CancellationException)throw e
                                } finally { delay(1200);reserveCooling=false }
                            }
                        })
                    }
                }
                HorizontalDivider(color=Color(0xFF293544))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("版本 v${BuildConfig.VERSION_NAME}",color=muted,modifier=Modifier.weight(1f))
                    OutlinedButton(onClick={checkUpdate()},enabled=!busy){Text("檢查更新")}
                }
                download?.let { d ->
                    Card(colors=CardDefaults.cardColors(containerColor=card)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text("APK ${d.tag}",fontWeight=FontWeight.Bold)
                            when(d.status) {
                                DownloadManager.STATUS_SUCCESSFUL -> {
                                    Text("下載完成，安裝前將驗證 APK、版本與簽章")
                                    Button(onClick={install()},enabled=!busy){Text("安裝 APK")}
                                }
                                DownloadManager.STATUS_FAILED -> Text("下載失敗（${d.reason}）",color=orange)
                                else -> {
                                    Text("下載中 / 等待網路 ${d.percent?.let {"$it%"} ?: ""}")
                                    if(d.percent!=null)LinearProgressIndicator(progress={d.percent/100f},modifier=Modifier.fillMaxWidth())
                                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            }
                            TextButton(onClick={runTask {installer.cancel();download=null}},enabled=!busy){Text("取消 / 清除下載")}
                        }
                    }
                }
                Text("Widget 自動同步約每 30 分鐘；倒數與過期標記以最近重繪時間為準。",color=muted,style=MaterialTheme.typography.labelSmall)
            }
        }
        available?.let { update ->
            AlertDialog(onDismissRequest={available=null},
                title={Text("發現新版 ${update.tag}")},
                text={Column(Modifier.heightIn(max=280.dp).verticalScroll(rememberScrollState())){
                    Text(update.notes.ifBlank {"未提供更新說明"})
                    Spacer(Modifier.height(8.dp));Text(update.asset.name,color=muted)
                }},
                confirmButton={Button(onClick={
                    if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(activity,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                        downloadAfterPermission=update
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }else startDownload(update)
                },enabled=!busy){Text("下載並安裝")}},
                dismissButton={TextButton(onClick={available=null}){Text("稍後")}})
        }
        if(awaitingPermission)AlertDialog(onDismissRequest={awaitingPermission=false},
            title={Text("允許安裝此來源")},
            text={Text("Android 需要你在系統設定允許 AI Quota Monitor 安裝未知來源 APK。返回後將開啟系統安裝器；仍須你親自確認。")},
            confirmButton={TextButton(onClick={try{unknownSources.launch(installer.permissionIntent())}catch(e:Exception){awaitingPermission=false;message=e.message.orEmpty()}}){Text("前往系統設定")}},
            dismissButton={TextButton(onClick={awaitingPermission=false}){Text("取消")}})
    }
}

@Composable
private fun PlatformCard(name:String,p:PlatformQuota?,now:Instant,busy:Boolean,onReserve:(Boolean,Int)->Unit) {
    val reserve=p?.reserve ?: Reserve()
    Card(colors=CardDefaults.cardColors(containerColor=card),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                val stale=isStale(p?.quotaUpdatedAt,now)
                Text((if(stale)"⚠ 過期 · " else "")+age(p?.quotaUpdatedAt,now),color=if(stale)orange else muted,style=MaterialTheme.typography.labelSmall)
            }
            if(p?.pools.isNullOrEmpty())Text("尚無額度資料",color=muted)
            for(pool in p?.pools.orEmpty()) {
                HorizontalDivider(color=Color(0xFF293544))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(pool.label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                    Text(pool.displayValue(),color=toneColor(pool.tone()),fontWeight=FontWeight.SemiBold)
                }
                pool.remainingPercent?.let {
                    LinearProgressIndicator(progress={(it/100).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth(),
                        color=toneColor(pool.tone()),trackColor=Color(0xFF344254))
                }
                Text("重置 · ${countdown(pool.resetAt,now)}",color=muted,style=MaterialTheme.typography.labelSmall)
            }
            HorizontalDivider(color=Color(0xFF293544))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("備用額度",modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                Switch(checked=reserve.enabled,onCheckedChange={onReserve(it,reserve.count)},enabled=!busy)
                OutlinedButton(onClick={onReserve(reserve.enabled,reserve.count-1)},enabled=!busy&&reserve.enabled&&reserve.count>0,
                    contentPadding=PaddingValues(horizontal=10.dp)){Text("−")}
                Text(reserve.count.toString(),fontWeight=FontWeight.Bold)
                OutlinedButton(onClick={onReserve(reserve.enabled,reserve.count+1)},enabled=!busy&&reserve.enabled&&reserve.count<9999,
                    contentPadding=PaddingValues(horizontal=10.dp)){Text("+")}
            }
            Text("備用額度更新：${age(reserve.updatedAt,now)}",color=muted,style=MaterialTheme.typography.labelSmall)
        }
    }
}
@Composable
private fun SettingsPanel(config:Config,busy:Boolean,onSave:(Config)->Unit,onTest:(Config)->Unit,onReset:()->Unit) {
    var url by remember(config) { mutableStateOf(config.workerUrl) }
    var token by remember(config) { mutableStateOf(config.token) }
    var gh by remember(config) { mutableStateOf(config.githubRepo) }
    var mock by remember(config) { mutableStateOf(config.mock) }
    var auto by remember(config) { mutableStateOf(config.autoCheck) }
    fun draft()=Config(url,token,gh,mock,auto)
    Card(colors=CardDefaults.cardColors(containerColor=card)){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("連線設定",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            OutlinedTextField(value=url,onValueChange={url=it},label={Text("Worker URL")},placeholder={Text("https://…workers.dev")},modifier=Modifier.fillMaxWidth(),singleLine=true)
            OutlinedTextField(value=token,onValueChange={token=it},label={Text("API_TOKEN")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
            OutlinedTextField(value=gh,onValueChange={gh=it},label={Text("GitHub Repository")},modifier=Modifier.fillMaxWidth(),singleLine=true)
            Row(verticalAlignment=Alignment.CenterVertically){Text("離線 Mock",modifier=Modifier.weight(1f));Switch(mock,{mock=it})}
            Row(verticalAlignment=Alignment.CenterVertically){Text("啟動時自動檢查更新",modifier=Modifier.weight(1f));Switch(auto,{auto=it})}
            Text("Token 與快取使用 Android Keystore 支援的加密偏好設定；GitHub 不接收 Worker Token。",color=muted,style=MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={onSave(draft())},enabled=!busy,modifier=Modifier.weight(1f)){Text("儲存")}
                OutlinedButton(onClick={onTest(draft())},enabled=!busy,modifier=Modifier.weight(1f)){Text("測試連線")}
            }
            TextButton(onClick=onReset,enabled=!busy){Text("重設 Mock 範例")}
        }
    }
}
