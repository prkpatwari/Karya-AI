package com.example.util

import com.example.model.PublicHoliday
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object WorkingDayCalendar {

    fun toIsoDate(epochMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun toIsoDate(cal: Calendar): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }

    fun formatReadableDay(cal: Calendar): String {
        val sdf = SimpleDateFormat("EEE, MMM d", Locale.US)
        return sdf.format(cal.time)
    }

    fun nonWorkingReason(
        cal: Calendar,
        holidays: List<PublicHoliday>
    ): String? {
        val iso = toIsoDate(cal)
        val matchedHoliday = holidays.firstOrNull { it.dateIso == iso }
        if (matchedHoliday != null) {
            return if (matchedHoliday.name.isNotBlank()) {
                "Public Holiday (${matchedHoliday.name})"
            } else {
                "Public Holiday"
            }
        }
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "Sunday"
            Calendar.SATURDAY -> when (cal.get(Calendar.DAY_OF_WEEK_IN_MONTH)) {
                2 -> "2nd Saturday"
                4 -> "4th Saturday"
                else -> null
            }
            else -> null
        }
    }

    fun isWorkingDay(
        cal: Calendar,
        holidays: List<PublicHoliday>
    ): Boolean = nonWorkingReason(cal, holidays) == null

    fun isTodayWorkingDay(holidays: List<PublicHoliday>): Boolean =
        isWorkingDay(Calendar.getInstance(), holidays)

    fun todayNonWorkingReason(holidays: List<PublicHoliday>): String? =
        nonWorkingReason(Calendar.getInstance(), holidays)

    fun nextWorkingDay(
        from: Calendar = Calendar.getInstance(),
        holidays: List<PublicHoliday>,
        strictlyAfter: Boolean = true
    ): Calendar {
        val cursor = from.clone() as Calendar
        cursor.set(Calendar.HOUR_OF_DAY, 9)
        cursor.set(Calendar.MINUTE, 0)
        cursor.set(Calendar.SECOND, 0)
        cursor.set(Calendar.MILLISECOND, 0)
        if (strictlyAfter) {
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        var guard = 0
        while (!isWorkingDay(cursor, holidays) && guard < 400) {
            cursor.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        return cursor
    }

    fun nextWorkingDayLabel(holidays: List<PublicHoliday>): String {
        val next = nextWorkingDay(Calendar.getInstance(), holidays, strictlyAfter = true)
        return formatReadableDay(next)
    }

    val DEFAULT_PUBLIC_HOLIDAYS: List<PublicHoliday> = listOf(
        // 2026 standard national & bank holidays (editable in Settings)
        PublicHoliday("2026-01-01", "New Year's Day"),
        PublicHoliday("2026-01-14", "Makar Sankranti / Pongal"),
        PublicHoliday("2026-01-26", "Republic Day"),
        PublicHoliday("2026-03-04", "Holi"),
        PublicHoliday("2026-03-19", "Ugadi / Gudi Padwa"),
        PublicHoliday("2026-03-21", "Id-ul-Fitr"),
        PublicHoliday("2026-03-27", "Ram Navami"),
        PublicHoliday("2026-04-03", "Good Friday"),
        PublicHoliday("2026-04-14", "Ambedkar Jayanti"),
        PublicHoliday("2026-05-01", "May Day"),
        PublicHoliday("2026-05-27", "Id-ul-Zuha (Bakrid)"),
        PublicHoliday("2026-08-15", "Independence Day"),
        PublicHoliday("2026-08-26", "Milad-un-Nabi"),
        PublicHoliday("2026-09-04", "Janmashtami"),
        PublicHoliday("2026-09-14", "Ganesh Chaturthi"),
        PublicHoliday("2026-10-02", "Gandhi Jayanti"),
        PublicHoliday("2026-10-20", "Dussehra"),
        PublicHoliday("2026-11-08", "Diwali"),
        PublicHoliday("2026-11-24", "Guru Nanak Jayanti"),
        PublicHoliday("2026-12-25", "Christmas Day"),
        // 2027 standard national & bank holidays
        PublicHoliday("2027-01-01", "New Year's Day"),
        PublicHoliday("2027-01-14", "Makar Sankranti / Pongal"),
        PublicHoliday("2027-01-26", "Republic Day"),
        PublicHoliday("2027-03-10", "Id-ul-Fitr"),
        PublicHoliday("2027-03-22", "Holi"),
        PublicHoliday("2027-03-26", "Good Friday"),
        PublicHoliday("2027-04-14", "Ambedkar Jayanti"),
        PublicHoliday("2027-05-01", "May Day"),
        PublicHoliday("2027-08-15", "Independence Day"),
        PublicHoliday("2027-10-02", "Gandhi Jayanti"),
        PublicHoliday("2027-10-29", "Diwali"),
        PublicHoliday("2027-12-25", "Christmas Day")
    )
}
