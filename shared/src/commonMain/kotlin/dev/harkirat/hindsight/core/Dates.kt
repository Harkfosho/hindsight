package dev.harkirat.hindsight.core

/** Minimal UTC calendar formatting, so the prompt can carry entry dates without a datetime dependency. */
object Dates {
    private const val MILLIS_PER_DAY: Long = 86_400_000L

    /** Formats epoch milliseconds as an ISO date (yyyy-MM-dd) in UTC. */
    fun isoDate(epochMillis: Long): String {
        val (year, month, day) = civilFromDays(floorDiv(epochMillis, MILLIS_PER_DAY))
        return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }

    /** Epoch milliseconds at 12:00 UTC on the given date (used for fixtures). */
    fun epochMillis(year: Int, month: Int, day: Int): Long = daysFromCivil(year, month, day) * MILLIS_PER_DAY + MILLIS_PER_DAY / 2

    // Howard Hinnant's days_from_civil / civil_from_days algorithms.
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = floorDiv(y, 400)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    private fun civilFromDays(days: Long): Triple<Int, Int, Int> {
        val z = days + 719_468
        val era = floorDiv(z, 146_097)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
        return Triple(year, month, day)
    }

    private fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q
    }
}
