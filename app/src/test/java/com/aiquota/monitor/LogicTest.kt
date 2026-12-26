package com.aiquota.monitor

import com.aiquota.monitor.data.*
import com.aiquota.monitor.update.SemVer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class LogicTest {
    private val t=Instant.parse("2026-12-23T15:00:00Z")
    @Test fun countdownExpiryAndWarnings() {
        assertEquals("2h 14m",countdown(t.plusSeconds(8040).toString(),t))
        assertEquals("已重置 / 待更新",countdown(t.toString(),t))
        assertTrue(isStale(t.minusSeconds(901).toString(),t))
        assertEquals(QuotaTone.WARNING,QuotaPool("a","a",20.0,"normal").tone())
        assertEquals(QuotaTone.EMPTY,QuotaPool("a","a",0.0,"normal").tone())
        assertEquals("未知",QuotaPool("a","a").displayValue())
    }
    @Test fun reservePatchDoesNotContainUsage() {
        val patch=ReserveRequest(platforms=mapOf("claude" to ReservePlatformPatch(ReservePatch(true,2))))
        assertEquals(Json.parseToJsonElement("""{"schemaVersion":1,"platforms":{"claude":{"reserve":{"enabled":true,"count":2}}}}"""),Json.parseToJsonElement(wireJson.encodeToString(patch)))
    }
    @Test fun mergeDoesNotRegress() {
        val old=mockSnapshot(t)
        val oldClaude=old.platforms.getValue("claude")
        val patched=mergeSnapshot(old,QuotaSnapshot(1,mapOf("claude" to PlatformQuota(reserve=Reserve(true,7,t.plusSeconds(3).toString())))))
        val late=mergeSnapshot(patched,old)
        assertEquals(7,late.platforms["claude"]?.reserve?.count)
        assertEquals(oldClaude.pools,late.platforms["claude"]?.pools)
        assertEquals(old.platforms["gemini"],late.platforms["gemini"])
    }
    @Test fun versions() {
        fun v(s:String)=SemVer.parse(s)!!
        assertTrue(v("v1.10.0")>v("1.9.9"))
        assertTrue(v("1.0.0")>v("1.0.0-rc.9"))
        assertTrue(v("1.0.0-rc.10")>v("1.0.0-rc.2"))
        assertEquals(0,v("1.0.0+abc").compareTo(v("1.0.0+def")))
        assertNull(SemVer.parse("1.01.0"))
    }
    @Test fun urlAndRepo() {
        assertEquals("https://example.com",normalizeWorkerUrl("https://example.com/quota///"))
        assertEquals("owner/my-repo",validateRepo("owner/my-repo"))
        assertThrows(IllegalArgumentException::class.java){normalizeWorkerUrl("http://example.com")}
    }
}
