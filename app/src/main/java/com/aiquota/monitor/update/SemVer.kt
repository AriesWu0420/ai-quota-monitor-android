package com.aiquota.monitor.update

import java.math.BigInteger

data class SemVer(val major: BigInteger,val minor: BigInteger,val patch: BigInteger,val pre: List<String>) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        for ((a,b) in listOf(major to other.major,minor to other.minor,patch to other.patch)) {
            val c = a.compareTo(b); if(c != 0) return c
        }
        if(pre.isEmpty() || other.pre.isEmpty()) return when {
            pre.isEmpty() && other.pre.isNotEmpty() -> 1
            pre.isNotEmpty() && other.pre.isEmpty() -> -1
            else -> 0
        }
        for(i in 0 until minOf(pre.size,other.pre.size)) {
            val a=pre[i]; val b=other.pre[i]
            val an=a.toBigIntegerOrNull(); val bn=b.toBigIntegerOrNull()
            val c=when { an!=null && bn!=null -> an.compareTo(bn); an!=null -> -1; bn!=null -> 1; else -> a.compareTo(b) }
            if(c!=0)return c
        }
        return pre.size.compareTo(other.pre.size)
    }
    companion object {
        private val re=Regex("""^[vV]?(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?$""")
        fun parse(raw:String): SemVer? {
            val m=re.matchEntire(raw.trim()) ?: return null
            val pre=m.groupValues[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
            if(pre.any { it.all(Char::isDigit) && it.length>1 && it.startsWith("0") }) return null
            return SemVer(m.groupValues[1].toBigInteger(),m.groupValues[2].toBigInteger(),m.groupValues[3].toBigInteger(),pre)
        }
    }
}
