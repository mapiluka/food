package com.example.foodlens

import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/**
 * 끼니 구분. [share] 는 하루 목표 열량 중 이 끼니에 배정하는 비율입니다 (합계 100%).
 */
enum class MealType(val label: String, val share: Double) {
    BREAKFAST("아침", 0.30),
    LUNCH("점심", 0.35),
    DINNER("저녁", 0.35);

    companion object {
        /** 현재 시각으로 끼니를 추측합니다. (~10시 아침, ~15시 점심, 그 이후 저녁) */
        fun forHour(hour: Int): MealType = when {
            hour < 11 -> BREAKFAST
            hour < 16 -> LUNCH
            else -> DINNER
        }
    }
}

/** 기록된 식사 한 건 */
data class MealEntry(
    val id: String = UUID.randomUUID().toString(),
    val date: LocalDate,
    val mealType: MealType,
    val dishName: String,
    val caloriesKcal: Double,
    val carbsG: Double,
    val proteinG: Double,
    val fatG: Double,
    val sodiumMg: Double,
)

/** 하루 동안 먹은 양의 합계 */
data class DailySummary(
    val goalKcal: Int,
    val entries: List<MealEntry>,
) {
    val totalKcal: Double get() = entries.sumOf { it.caloriesKcal }
    val remainingKcal: Double get() = goalKcal - totalKcal
    val progress: Float get() = if (goalKcal <= 0) 0f else (totalKcal / goalKcal).toFloat()

    fun kcalFor(meal: MealType): Double = entries.filter { it.mealType == meal }.sumOf { it.caloriesKcal }
    fun budgetFor(meal: MealType): Double = goalKcal * meal.share
}

/** 이 음식을 먹어도 되는지에 대한 판정 */
enum class Verdict(val title: String) {
    SAFE("먹어도 괜찮아요"),
    CAUTION("주의가 필요해요"),
    DANGER("하루 열량을 넘어요"),
}

data class CalorieCheck(
    val verdict: Verdict,
    /** 이 음식을 먹은 뒤의 하루 총 열량 */
    val totalAfterKcal: Double,
    val goalKcal: Int,
    /** 화면에 보여줄 설명 문장들 */
    val reasons: List<String>,
)

object CalorieChecker {
    /** 하루 목표의 이 비율 이상이면 "주의" */
    const val CAUTION_RATIO = 0.9

    /** 끼니 배정량의 이 배수를 넘으면 "주의" */
    const val MEAL_OVER_RATIO = 1.2

    /**
     * 오늘 이미 먹은 양([today])에 [foodKcal] 을 [meal] 로 더했을 때 하루 목표를 넘는지 판정합니다.
     *
     * - 하루 목표 초과 → 위험
     * - 하루 목표의 90% 이상, 또는 이번 끼니가 배정량의 1.2배 초과 → 주의
     * - 그 외 → 괜찮음
     */
    fun check(today: DailySummary, foodKcal: Double, meal: MealType): CalorieCheck {
        val goal = today.goalKcal
        val after = today.totalKcal + foodKcal
        val mealAfter = today.kcalFor(meal) + foodKcal
        val mealBudget = today.budgetFor(meal)

        val reasons = mutableListOf<String>()
        val verdict = when {
            after > goal -> {
                reasons += "먹으면 하루 목표 ${goal} kcal 보다 ${kcal(after - goal)} 더 먹게 됩니다."
                Verdict.DANGER
            }

            after >= goal * CAUTION_RATIO || mealAfter > mealBudget * MEAL_OVER_RATIO -> {
                if (after >= goal * CAUTION_RATIO) {
                    reasons += "먹으면 하루 목표의 ${percent(after, goal.toDouble())}를 채웁니다. 남은 끼니는 가볍게 드세요."
                }
                if (mealAfter > mealBudget * MEAL_OVER_RATIO) {
                    reasons += "${meal.label} 권장량 ${kcal(mealBudget)} 보다 많습니다 (${meal.label} 합계 ${kcal(mealAfter)})."
                }
                Verdict.CAUTION
            }

            else -> {
                reasons += "먹은 뒤에도 하루 목표까지 ${kcal(goal - after)} 남습니다."
                Verdict.SAFE
            }
        }
        return CalorieCheck(verdict, after, goal, reasons)
    }

    private fun kcal(value: Double) = "${value.roundToInt()} kcal"
    private fun percent(part: Double, whole: Double) = "${(part / whole * 100).roundToInt()}%"
}

/** 식사 기록을 JSON 문자열로 저장/복원합니다. (SharedPreferences 에 문자열로 보관) */
object MealJson {
    fun encode(entries: List<MealEntry>): String {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id)
                    .put("date", e.date.toString())
                    .put("meal", e.mealType.name)
                    .put("name", e.dishName)
                    .put("kcal", e.caloriesKcal)
                    .put("carbs", e.carbsG)
                    .put("protein", e.proteinG)
                    .put("fat", e.fatG)
                    .put("sodium", e.sodiumMg)
            )
        }
        return array.toString()
    }

    /** 형식이 깨진 항목은 건너뜁니다. */
    fun decode(json: String?): List<MealEntry> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                MealEntry(
                    id = o.getString("id"),
                    date = LocalDate.parse(o.getString("date")),
                    mealType = MealType.valueOf(o.getString("meal")),
                    dishName = o.getString("name"),
                    caloriesKcal = o.getDouble("kcal"),
                    carbsG = o.optDouble("carbs", 0.0),
                    proteinG = o.optDouble("protein", 0.0),
                    fatG = o.optDouble("fat", 0.0),
                    sodiumMg = o.optDouble("sodium", 0.0),
                )
            }.getOrNull()
        }
    }
}
