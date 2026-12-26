package com.aiquota.monitor.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import com.aiquota.monitor.MainActivity
import com.aiquota.monitor.data.*
import java.time.Instant

class QuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuotaWidget()
}
class RefreshQuotaAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        QuotaWork.refresh(context)
    }
}

private val bg = Color(0xFF0B1018)
private val panel = Color(0xFF172231)
private val text = Color(0xFFF1F5FA)
private val muted = Color(0xFFA3AFBF)
private val warning = Color(0xFFF3BC68)
private fun toneColor(t: QuotaTone): Color = when(t) {
    QuotaTone.NORMAL -> Color(0xFF78E0AD)
    QuotaTone.WARNING -> warning
    QuotaTone.EMPTY -> Color(0xFFFF8592)
    QuotaTone.UNKNOWN -> muted
}
class QuotaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(240.dp,110.dp),DpSize(240.dp,180.dp)))
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = QuotaRepository.get(context)
        provideContent {
            val snapshot by repository.snapshot.collectAsState()
            val config by repository.config.collectAsState()
            WidgetContent(snapshot,config.mock,LocalSize.current.height >= 180.dp,Instant.now())
        }
    }
}
@Composable
private fun WidgetText(value: String, color: Color = text, size: Int = 11, bold: Boolean = false, lines: Int = 1,
                       modifier: GlanceModifier = GlanceModifier) {
    Text(value,modifier = modifier,style = TextStyle(color = ColorProvider(color),fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),maxLines = lines)
}
@Composable
private fun WidgetContent(snapshot: QuotaSnapshot,mock: Boolean,detailed: Boolean,now: Instant) {
    Column(GlanceModifier.fillMaxSize().background(bg).cornerRadius(14.dp).padding(7.dp)
        .clickable(actionStartActivity<MainActivity>())) {
        Row(GlanceModifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            WidgetText("AI Quota",size = 12,bold = true)
            Spacer(GlanceModifier.width(6.dp))
            WidgetText(if(mock) "MOCK" else "API",Color(0xFF80B8FF),9)
            Spacer(GlanceModifier.defaultWeight())
            Box(GlanceModifier.size(28.dp,22.dp).background(panel).cornerRadius(5.dp)
                .clickable(actionRunCallback<RefreshQuotaAction>()),contentAlignment = Alignment.Center) {
                WidgetText("↻",size = 16,bold = true)
            }
        }
        Spacer(GlanceModifier.height(3.dp))
        if (detailed) {
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                for ((key,name) in platformNames) {
                    val p = snapshot.platforms[key]
                    item { DetailHeader(name,p,now) }
                    val pools = p?.pools.orEmpty()
                    if (pools.isEmpty()) item { WidgetText("尚無額度",muted,10) }
                    items(pools) { pool -> DetailPool(pool,now) }
                }
            }
        } else {
            for ((key,name) in platformNames) CompactPlatform(name,snapshot.platforms[key],now)
        }
    }
}
private fun worst(pools: List<QuotaPool>): QuotaPool? = pools.minWithOrNull(
    compareBy<QuotaPool> { when(it.tone()) { QuotaTone.EMPTY -> 0; QuotaTone.WARNING -> 1; QuotaTone.UNKNOWN -> 2; QuotaTone.NORMAL -> 3 } }
        .thenBy { it.remainingPercent ?: 101.0 }
)
@Composable
private fun CompactPlatform(name: String,p: PlatformQuota?,now: Instant) {
    val pool = worst(p?.pools.orEmpty())
    Row(GlanceModifier.fillMaxWidth().height(21.dp).clickable(actionStartActivity<MainActivity>()),verticalAlignment = Alignment.CenterVertically) {
        WidgetText(name, size = 10,bold = true,modifier = GlanceModifier.width(54.dp))
        if (isStale(p?.quotaUpdatedAt,now)) WidgetText("⚠",warning,10)
        Spacer(GlanceModifier.width(3.dp))
        WidgetText(pool?.displayValue() ?: "未知",pool?.let { toneColor(it.tone()) } ?: muted,10,true)
        Spacer(GlanceModifier.width(5.dp))
        if (pool?.remainingPercent != null) {
            LinearProgressIndicator(progress = (pool.remainingPercent / 100).toFloat().coerceIn(0f,1f),
                modifier = GlanceModifier.width(20.dp).height(4.dp),color = ColorProvider(toneColor(pool.tone())),backgroundColor = ColorProvider(panel))
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetText(countdown(pool?.resetAt,now).replace("已重置 / 待更新","待更新"),muted,9)
        Spacer(GlanceModifier.width(4.dp))
        WidgetText(if(p?.reserve?.enabled == true) "券:${p.reserve.count}" else if (p?.reserve != null) "券:關" else "券:—",muted,9)
    }
}
@Composable
private fun DetailHeader(name: String,p: PlatformQuota?,now: Instant) {
    Column(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp).background(panel).cornerRadius(8.dp).padding(5.dp)
        .clickable(actionStartActivity<MainActivity>())) {
        Row(GlanceModifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            WidgetText(name,size = 12,bold = true)
            Spacer(GlanceModifier.width(5.dp))
            WidgetText(if(isStale(p?.quotaUpdatedAt,now)) "⚠ 過期" else age(p?.quotaUpdatedAt,now),
                if(isStale(p?.quotaUpdatedAt,now)) warning else muted,9)
            Spacer(GlanceModifier.defaultWeight())
            WidgetText(if(p?.reserve?.enabled == true) "券: ${p.reserve.count}" else if(p?.reserve != null) "券: 關" else "券: —",muted,10)
        }
    }
}
@Composable
private fun DetailPool(pool: QuotaPool,now: Instant) {
    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 2.dp)
        .clickable(actionStartActivity<MainActivity>())) {
        Row(GlanceModifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            WidgetText(pool.label,size = 10,modifier = GlanceModifier.defaultWeight())
            WidgetText(pool.displayValue(),toneColor(pool.tone()),10,true)
        }
        pool.remainingPercent?.let {
            LinearProgressIndicator(progress = (it/100).toFloat().coerceIn(0f,1f),
                modifier = GlanceModifier.fillMaxWidth().height(4.dp),color = ColorProvider(toneColor(pool.tone())),backgroundColor = ColorProvider(Color(0xFF344254)))
        }
        WidgetText("重置 · ${countdown(pool.resetAt,now)}",muted,9,lines = 2)
    }
}
