package com.deutschklinik.core

/** Times as the server writes them (`2026-11-22T10:11:12.345678+00:00`), without `java.time`, which Android 7 lacks. */
object Iso {
    private val RE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.(\\d+))?)?(Z|[+-]\\d{2}(?::?\\d{2})?)?)?$")

    fun ms(s: String?): Long? {
        val m = RE.find(s?.trim().orEmpty()) ?: return null
        fun n(i: Int) = m.groupValues[i].ifEmpty { "0" }.toLong()
        val frac = m.groupValues[7].padEnd(3, '0').take(3).toLong(); val zone = m.groupValues[8]
        val off = if (zone.isEmpty() || zone == "Z") 0L else { val d = zone.drop(1).replace(":", "").padEnd(4, '0'); (d.take(2).toLong() * 60 + d.drop(2).toLong()) * if (zone[0] == '-') -1 else 1 }
        return (days(n(1), n(2).toInt(), n(3).toInt()) * 1440 + n(4) * 60 + n(5) - off) * 60_000 + n(6) * 1000 + frac
    }

    fun text(ms: Long): String {
        val day = Math.floorDiv(ms, 86_400_000L); val r = Math.floorMod(ms, 86_400_000L)
        val z = day + 719_468; val era = Math.floorDiv(z, 146_097L); val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153; val d = doy - (153 * mp + 2) / 5 + 1; val mo = if (mp < 10) mp + 3 else mp - 9; val y = yoe + era * 400 + if (mo <= 2) 1 else 0
        fun p(v: Long, n: Int = 2) = v.toString().padStart(n, '0')
        return "${p(y, 4)}-${p(mo)}-${p(d)}T${p(r / 3_600_000)}:${p(r / 60_000 % 60)}:${p(r / 1000 % 60)}.${p(r % 1000, 3)}Z"
    }

    private fun days(y0: Long, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0; val era = Math.floorDiv(y, 400L); val yoe = y - era * 400
        val doy = (153 * (m + if (m > 2) -3 else 9) + 2) / 5 + d - 1
        return era * 146_097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719_468
    }
}
