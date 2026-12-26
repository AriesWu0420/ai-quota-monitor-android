package com.aiquota.monitor.data

import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.math.ceil

@Serializable
data class QuotaSnapshot(val schemaVersion: Int, val platforms: Map<String, PlatformQuota> = emptyMap())
@Serializable
data class PlatformQuota(
    val quotaUpdatedAt: String? = null,
    val source: String? = null,
    val pools: List<QuotaPool>? = null,
    val reserve: Reserve? = null
)
@Serializable
data class QuotaPool(
    val id: String, val label: String, val remainingPercent: Double? = null,
    val status: String = "unknown", val resetAt: String? = null
)
@Serializable
data class Reserve(val enabled: Boolean = false, val count: Int = 0, val updatedAt: String? = null)
@Serializable
data class ReservePatch(val enabled: Boolean, val count: Int)
@Serializable
data class ReservePlatformPatch(val reserve: ReservePatch)
@Serializable
data class ReserveRequest(val schemaVersion: Int = 1, val platforms: Map<String, ReservePlatformPatch>)

val platformNames = linkedMapOf("gemini" to "Gemini", "chatgpt" to "ChatGPT", "claude" to "Claude")
val emptySnapshot = QuotaSnapshot(1)
enum class QuotaTone { NORMAL, WARNING, EMPTY, UNKNOWN }
fun QuotaPool.tone(): QuotaTone = when {
    status == "exhausted" || remainingPercent == 0.0 -> QuotaTone.EMPTY
    status == "near_limit" || (remainingPercent != null && remainingPercent <= 20.0) -> QuotaTone.WARNING
    status == "normal" || remainingPercent != null -> QuotaTone.NORMAL
    else -> QuotaTone.UNKNOWN
}
fun QuotaPool.displayValue(): String = remainingPercent?.let { n ->
    if (n % 1.0 == 0.0) "${n.toInt()}%" else "${java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()}%"
} ?: when (tone()) {
    QuotaTone.NORMAL -> "正常"
    QuotaTone.WARNING -> "接近上限"
    QuotaTone.EMPTY -> "已額滿"
    QuotaTone.UNKNOWN -> "未知"
}
fun parseTime(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }
fun isStale(value: String?, now: Instant = Instant.now()): Boolean =
    parseTime(value)?.let { it.isBefore(now.minusSeconds(900)) || it.isAfter(now.plusSeconds(60)) } ?: true
fun countdown(value: String?, now: Instant = Instant.now()): String {
    val reset = parseTime(value) ?: return "未提供"
    val seconds = (reset.toEpochMilli() - now.toEpochMilli()) / 1000.0
    if (seconds <= 0) return "已重置 / 待更新"
    val minutes = ceil(seconds / 60).toLong()
    return when {
        minutes >= 1440 -> "${minutes / 1440}d ${minutes % 1440 / 60}h"
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "${minutes}m"
    }
}
fun age(value: String?, now: Instant = Instant.now()): String {
    val time = parseTime(value) ?: return "未更新"
    val minutes = (now.epochSecond - time.epochSecond) / 60
    return when {
        time.isAfter(now.plusSeconds(60)) -> "時間異常"
        minutes < 1 -> "剛剛"
        minutes < 60 -> "${minutes} 分鐘前"
        else -> "${minutes / 60} 小時前"
    }
}
fun mergeSnapshot(old: QuotaSnapshot, incoming: QuotaSnapshot): QuotaSnapshot {
    require(incoming.schemaVersion == 1)
    val result = old.platforms.toMutableMap()
    fun newer(next: String?, prev: String?) = parseTime(next)?.let { t -> parseTime(prev)?.let { t >= it } ?: true } ?: false
    for ((id, next) in incoming.platforms) {
        if (id !in platformNames) continue
        val current = result[id] ?: PlatformQuota()
        val usage = if (next.pools != null && newer(next.quotaUpdatedAt,current.quotaUpdatedAt))
            current.copy(pools = next.pools, source = next.source, quotaUpdatedAt = next.quotaUpdatedAt) else current
        result[id] = if (next.reserve != null && newer(next.reserve.updatedAt,current.reserve?.updatedAt))
            usage.copy(reserve = next.reserve) else usage
    }
    return QuotaSnapshot(1,result)
}
fun mockSnapshot(now: Instant = Instant.now()): QuotaSnapshot {
    fun at(minutes: Long) = now.plusSeconds(minutes * 60).toString()
    fun pool(id: String, label: String, percent: Double?, status: String, reset: Long?) =
        QuotaPool(id,label,percent,status,reset?.let { at(it) })
    fun platform(age: Long, pools: List<QuotaPool>, enabled: Boolean, count: Int) =
        PlatformQuota(at(-age),"mock",pools,Reserve(enabled,count,at(0)))
    return QuotaSnapshot(1, linkedMapOf(
        "gemini" to platform(2,listOf(pool("pro","Pro 模型",68.0,"normal",240),pool("deep-research","Deep Research",null,"normal",null)),false,0),
        "chatgpt" to platform(3,listOf(pool("thinking","Thinking · 滾動額度",18.0,"near_limit",134),pool("instant","Instant",null,"normal",null),pool("codex","Codex · 5h",42.0,"normal",80)),true,2),
        "claude" to platform(20,listOf(pool("5h","5h session",0.0,"exhausted",95),pool("weekly","Weekly",56.0,"normal",4800)),true,1)
    ))
}
