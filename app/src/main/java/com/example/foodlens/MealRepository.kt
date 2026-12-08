package com.example.foodlens

import android.content.Context
import java.time.LocalDate

/**
 * 식사 기록과 하루 목표 열량을 휴대폰 안(SharedPreferences)에 저장합니다.
 * 앱을 껐다 켜도 기록이 남고, 최근 [KEEP_DAYS] 일치만 보관합니다.
 */
class MealRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("meal_log", Context.MODE_PRIVATE)

    var dailyGoalKcal: Int
        get() = prefs.getInt(KEY_GOAL, DEFAULT_GOAL_KCAL)
        set(value) {
            prefs.edit().putInt(KEY_GOAL, value).apply()
        }

    fun entriesOn(date: LocalDate): List<MealEntry> = loadAll().filter { it.date == date }

    fun add(entry: MealEntry) {
        val cutoff = entry.date.minusDays(KEEP_DAYS)
        save(loadAll().filter { it.date.isAfter(cutoff) } + entry)
    }

    fun remove(id: String) {
        save(loadAll().filterNot { it.id == id })
    }

    private fun loadAll(): List<MealEntry> = MealJson.decode(prefs.getString(KEY_ENTRIES, null))

    private fun save(entries: List<MealEntry>) {
        prefs.edit().putString(KEY_ENTRIES, MealJson.encode(entries)).apply()
    }

    companion object {
        /** 성인 기준 일반적인 하루 권장 열량. 화면에서 바꿀 수 있습니다. */
        const val DEFAULT_GOAL_KCAL = 2000
        const val MIN_GOAL_KCAL = 800
        const val MAX_GOAL_KCAL = 5000
        private const val KEEP_DAYS = 30L
        private const val KEY_ENTRIES = "entries"
        private const val KEY_GOAL = "daily_goal_kcal"
    }
}
