package com.example.foodlens

/** 사진 한 장에 대한 분석 결과. 모든 수치는 사진 속 분량 기준의 "추정치"입니다. */
data class NutritionResult(
    val isFood: Boolean,
    val dishName: String,
    val servingDescription: String,
    val total: Nutrients,
    val items: List<FoodItem>,
    val confidence: Confidence,
    val notes: String,
)

data class Nutrients(
    val caloriesKcal: Double,
    val carbsG: Double,
    val proteinG: Double,
    val fatG: Double,
    val sugarG: Double,
    val fiberG: Double,
    val sodiumMg: Double,
)

data class FoodItem(
    val name: String,
    val estimatedWeightG: Double,
    val caloriesKcal: Double,
    val carbsG: Double,
    val proteinG: Double,
    val fatG: Double,
)

enum class Confidence(val label: String) {
    LOW("낮음"),
    MEDIUM("보통"),
    HIGH("높음"),
}
