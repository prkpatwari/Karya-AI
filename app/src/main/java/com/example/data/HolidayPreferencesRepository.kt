package com.example.data

import android.content.Context
import com.example.model.PublicHoliday
import com.example.util.WorkingDayCalendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private const val HOLIDAY_PREFS_NAME = "karya_public_holidays"
private const val KEY_HOLIDAYS_JSON = "holidays_json"

class HolidayPreferencesRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        HOLIDAY_PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _holidaysFlow = MutableStateFlow(loadHolidays())
    val holidaysFlow: StateFlow<List<PublicHoliday>> = _holidaysFlow.asStateFlow()

    private fun loadHolidays(): List<PublicHoliday> {
        val raw = prefs.getString(KEY_HOLIDAYS_JSON, null)
        if (raw.isNullOrBlank()) {
            return WorkingDayCalendar.DEFAULT_PUBLIC_HOLIDAYS
        }
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dateIso = obj.optString("dateIso").trim()
                    val name = obj.optString("name").trim()
                    if (dateIso.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
                        add(PublicHoliday(dateIso = dateIso, name = name))
                    }
                }
            }.sortedBy { it.dateIso }
        } catch (_: Exception) {
            WorkingDayCalendar.DEFAULT_PUBLIC_HOLIDAYS
        }
    }

    private fun persist(list: List<PublicHoliday>) {
        val sorted = list.distinctBy { it.dateIso }.sortedBy { it.dateIso }
        val arr = JSONArray()
        sorted.forEach { holiday ->
            arr.put(
                JSONObject().apply {
                    put("dateIso", holiday.dateIso)
                    put("name", holiday.name)
                }
            )
        }
        prefs.edit().putString(KEY_HOLIDAYS_JSON, arr.toString()).apply()
        _holidaysFlow.value = sorted
    }

    fun addHoliday(dateIso: String, name: String): Result<Unit> {
        val cleanDate = dateIso.trim()
        if (!cleanDate.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
            return Result.failure(IllegalArgumentException("Use date format YYYY-MM-DD (e.g., 2026-12-31)."))
        }
        val cleanName = name.trim().ifBlank { "Public Holiday" }.take(60)
        val updated = _holidaysFlow.value.filterNot { it.dateIso == cleanDate } +
            PublicHoliday(dateIso = cleanDate, name = cleanName)
        persist(updated)
        return Result.success(Unit)
    }

    fun removeHoliday(dateIso: String) {
        persist(_holidaysFlow.value.filterNot { it.dateIso == dateIso })
    }

    fun resetDefaults() {
        persist(WorkingDayCalendar.DEFAULT_PUBLIC_HOLIDAYS)
    }
}
