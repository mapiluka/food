package com.example.foodlens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// 판정 색상 (밝은 배경 위에서 잘 보이는 초록/주황/빨강)
private val SafeColor = Color(0xFF2E7D32)
private val CautionColor = Color(0xFFEF6C00)
private val DangerColor = Color(0xFFC62828)

fun Verdict.color(): Color = when (this) {
    Verdict.SAFE -> SafeColor
    Verdict.CAUTION -> CautionColor
    Verdict.DANGER -> DangerColor
}

private fun Double.kcal() = "${roundToInt()} kcal"

/** 화면 위쪽: 오늘 먹은 열량 / 목표, 끼니별 합계 */
@Composable
fun TodaySummaryCard(today: DailySummary, onEditGoal: () -> Unit) {
    val barColor = when {
        today.totalKcal > today.goalKcal -> DangerColor
        today.totalKcal >= today.goalKcal * CalorieChecker.CAUTION_RATIO -> CautionColor
        else -> SafeColor
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "오늘 먹은 열량",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEditGoal) { Text("목표 변경") }
            }
            Text(
                "${today.totalKcal.roundToInt()} / ${today.goalKcal} kcal",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = barColor,
            )
            LinearProgressIndicator(
                progress = { today.progress.coerceIn(0f, 1f) },
                color = barColor,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (today.remainingKcal >= 0) "남은 열량 ${today.remainingKcal.kcal()}"
                else "목표보다 ${(-today.remainingKcal).kcal()} 더 먹었습니다",
                color = if (today.remainingKcal >= 0) MaterialTheme.colorScheme.onSurfaceVariant else DangerColor,
            )
            Row(Modifier.fillMaxWidth()) {
                MealType.entries.forEach { meal ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(meal.label, style = MaterialTheme.typography.labelLarge)
                        Text(today.kcalFor(meal).kcal(), fontWeight = FontWeight.Medium)
                        Text(
                            "권장 ${today.budgetFor(meal).kcal()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 분석 결과 아래: 끼니 선택 + "먹어도 되는지" 판정 + 기록 버튼.
 * [savedAs] 가 있으면 이미 기록한 상태로 표시합니다.
 */
@Composable
fun MealCheckSection(
    today: DailySummary,
    foodKcal: Double,
    selectedMeal: MealType,
    savedAs: MealType?,
    onSelectMeal: (MealType) -> Unit,
    onRecord: () -> Unit,
) {
    Text("언제 먹나요?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MealType.entries.forEach { meal ->
            FilterChip(
                selected = meal == (savedAs ?: selectedMeal),
                enabled = savedAs == null,
                onClick = { onSelectMeal(meal) },
                label = { Text(meal.label) },
            )
        }
    }

    if (savedAs != null) {
        Text(
            "${savedAs.label}으로 기록했습니다. 위의 오늘 열량에 반영되었습니다.",
            color = SafeColor,
            fontWeight = FontWeight.Medium,
        )
        return
    }

    val check = CalorieChecker.check(today, foodKcal, selectedMeal)
    val color = check.verdict.color()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                check.verdict.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color,
            )
            Spacer(Modifier.height(4.dp))
            Text("먹은 뒤 오늘 합계: ${check.totalAfterKcal.kcal()} / ${check.goalKcal} kcal")
            check.reasons.forEach { Text("· $it") }
        }
    }
    Button(onClick = onRecord, modifier = Modifier.fillMaxWidth()) {
        Text("${selectedMeal.label}으로 기록하기")
    }
}

/** 화면 아래쪽: 오늘 기록 목록 (끼니별) */
@Composable
fun TodayLogCard(today: DailySummary, onRemove: (String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("오늘의 식사 기록", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (today.entries.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "아직 기록이 없습니다. 음식을 분석한 뒤 '기록하기'를 누르세요.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            MealType.entries.forEach { meal ->
                val entries = today.entries.filter { it.mealType == meal }
                if (entries.isEmpty()) return@forEach
                Spacer(Modifier.height(8.dp))
                Text(meal.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                entries.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.dishName, modifier = Modifier.weight(1f))
                        Text(entry.caloriesKcal.kcal())
                        TextButton(onClick = { onRemove(entry.id) }) { Text("삭제") }
                    }
                }
            }
        }
    }
}

/** 하루 목표 열량 입력 창 */
@Composable
fun GoalDialog(
    currentGoal: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Boolean,
) {
    var text by remember { mutableStateOf(currentGoal.toString()) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("하루 목표 열량") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { value ->
                        text = value.filter { it.isDigit() }.take(4)
                        error = false
                    },
                    label = { Text("kcal") },
                    singleLine = true,
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (error) "${MealRepository.MIN_GOAL_KCAL}~${MealRepository.MAX_GOAL_KCAL} 사이로 입력하세요."
                    else "성인 평균은 약 2000 kcal (남성 약 2500, 여성 약 2000)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val saved = text.toIntOrNull()?.let(onSave) ?: false
                if (saved) onDismiss() else error = true
            }) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
