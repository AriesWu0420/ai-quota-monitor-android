package com.aiquota.monitor.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

class QuotaRepository private constructor(context: Context) {
    private val prefs = Preferences(context)
    private val api = QuotaApi()
    private val mutex = Mutex()
    private val _config = MutableStateFlow(prefs.config())
    val config = _config.asStateFlow()
    private fun initial(mock: Boolean) = prefs.readCache(mock) ?: if (mock) mockSnapshot().also { prefs.writeCache(true,it) } else emptySnapshot
    private val _snapshot = MutableStateFlow(initial(_config.value.mock))
    val snapshot = _snapshot.asStateFlow()
    suspend fun saveConfig(input: Config) = withContext(Dispatchers.IO) { mutex.withLock {
        val c = input.copy(workerUrl = if (input.workerUrl.isBlank()) "" else normalizeWorkerUrl(input.workerUrl),
            token = input.token.trim(), githubRepo = input.githubRepo.trim().let { if (it == "YOUR_GITHUB_USER/ai-quota-monitor-android") it else validateRepo(it) })
        if (!c.mock) require(c.workerUrl.isNotBlank() && c.token.isNotBlank() && c.token.none(Char::isWhitespace)) { "API 模式需 Worker URL 與 Token" }
        val changed = c.workerUrl != _config.value.workerUrl || c.token != _config.value.token
        prefs.saveConfig(c,changed)
        val next = initial(c.mock)
        _config.value = c
        _snapshot.value = next
    } }
    suspend fun testConnection(c: Config): Int = withContext(Dispatchers.IO) { api.get(c).platforms.size }
    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock {
        val c = _config.value
        if (!c.mock) persist(false,mergeSnapshot(_snapshot.value,api.get(c)))
    } }
    suspend fun resetMock() = withContext(Dispatchers.IO) { mutex.withLock {
        val mock = mockSnapshot()
        prefs.writeCache(true,mock)
        if (_config.value.mock) _snapshot.value = mock
    } }
    suspend fun editReserve(id: String, enabled: Boolean, count: Int) = withContext(Dispatchers.IO) { mutex.withLock {
        require(id in platformNames && count in 0..9999)
        val c = _config.value
        if (c.mock) {
            val current = _snapshot.value
            val p = current.platforms[id] ?: PlatformQuota()
            persist(true,current.copy(platforms = current.platforms + (id to p.copy(reserve = Reserve(enabled,count,Instant.now().toString())))))
        } else {
            val patch = api.reserve(c,id,enabled,count)
            check(patch.platforms[id]?.reserve != null) { "Worker 未回傳備用額度" }
            persist(false,mergeSnapshot(_snapshot.value,patch))
        }
    } }
    private fun persist(mock: Boolean, value: QuotaSnapshot) {
        prefs.writeCache(mock,value)
        _snapshot.value = value
    }
    companion object {
        @Volatile private var instance: QuotaRepository? = null
        fun get(context: Context): QuotaRepository = instance ?: synchronized(this) {
            instance ?: QuotaRepository(context.applicationContext).also { instance = it }
        }
    }
}
