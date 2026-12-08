package com.example.foodlens

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: FoodViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                FoodLensScreen(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 자정이 지나 앱으로 돌아오면 "오늘" 기록을 새 날짜로 바꿔 보여주기 위함
        viewModel.refreshToday()
    }
}

/** 카메라 앱이 촬영 결과를 써 넣을 임시 파일의 content:// URI */
private fun newPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "photos").apply { mkdirs() }
    val file = File(dir, "food_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
fun FoodLensScreen(viewModel: FoodViewModel) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val today by viewModel.today.collectAsState()
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var pendingPhotoUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    // 시스템 카메라 앱으로 촬영 (앱 자체에 CAMERA 권한이 필요 없음)
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingPhotoUri
        if (saved && uri != null) viewModel.analyze(uri)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.analyze(uri)
    }

    val busy = state is UiState.Loading

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("FoodLens", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

            TodaySummaryCard(today, onEditGoal = { showGoalDialog = true })

            when (val s = state) {
                UiState.Idle -> Text(
                    "음식 사진을 찍으면 열량과 영양 성분을 추정해 드립니다.",
                    style = MaterialTheme.typography.bodyLarge,
                )

                is UiState.Loading -> {
                    Photo(s.photo)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                        Text("음식을 분석하는 중…")
                    }
                }

                is UiState.Success -> {
                    Photo(s.photo)
                    ResultView(s.result)
                    if (s.result.isFood) {
                        // 새 분석 결과가 나올 때마다 현재 시각 기준 끼니로 초기화
                        var selectedMeal by remember(s.result) { mutableStateOf(viewModel.suggestedMeal()) }
                        MealCheckSection(
                            today = today,
                            foodKcal = s.result.total.caloriesKcal,
                            selectedMeal = selectedMeal,
                            savedAs = s.savedAs,
                            onSelectMeal = { selectedMeal = it },
                            onRecord = { viewModel.recordMeal(selectedMeal) },
                        )
                    }
                }

                is UiState.Error -> {
                    s.photo?.let { Photo(it) }
                    Text(s.message, color = MaterialTheme.colorScheme.error)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val uri = newPhotoUri(context)
                        pendingPhotoUri = uri
                        cameraLauncher.launch(uri)
                    },
                ) { Text("사진 찍기") }

                OutlinedButton(
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                ) { Text("갤러리에서 선택") }
            }

            TodayLogCard(today, onRemove = viewModel::removeMeal)
        }
    }

    if (showGoalDialog) {
        GoalDialog(
            currentGoal = today.goalKcal,
            onDismiss = { showGoalDialog = false },
            onSave = viewModel::setDailyGoal,
        )
    }
}

@Composable
private fun Photo(bitmap: Bitmap) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "분석할 음식 사진",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .clip(RoundedCornerShape(16.dp)),
    )
}

@Composable
private fun ResultView(result: NutritionResult) {
    if (!result.isFood) {
        Text("사진에서 음식을 찾지 못했습니다.", style = MaterialTheme.typography.titleMedium)
        if (result.notes.isNotBlank()) Text(result.notes)
        return
    }

    Column {
        Text(result.dishName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(result.servingDescription, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    // 열량
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${result.total.caloriesKcal.roundToInt()} kcal",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text("추정 열량 · 신뢰도 ${result.confidence.label}")
        }
    }

    // 영양 성분
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("영양 성분", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            NutrientRow("탄수화물", result.total.carbsG, "g")
            NutrientRow("  당류", result.total.sugarG, "g")
            NutrientRow("  식이섬유", result.total.fiberG, "g")
            NutrientRow("단백질", result.total.proteinG, "g")
            NutrientRow("지방", result.total.fatG, "g")
            NutrientRow("나트륨", result.total.sodiumMg, "mg")
        }
    }

    // 음식별 내역
    if (result.items.size > 1) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("음식별 내역", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                result.items.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.Medium)
                            Text(
                                "약 ${item.estimatedWeightG.roundToInt()}g · 탄 ${fmt(item.carbsG)} · 단 ${fmt(item.proteinG)} · 지 ${fmt(item.fatG)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("${item.caloriesKcal.roundToInt()} kcal")
                    }
                }
            }
        }
    }

    if (result.notes.isNotBlank()) {
        Text(result.notes, style = MaterialTheme.typography.bodyMedium)
    }
    Text(
        "사진을 바탕으로 한 추정치이며 실제 값과 다를 수 있습니다.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NutrientRow(label: String, value: Double, unit: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        Text("${fmt(value)} $unit", textAlign = TextAlign.End)
    }
}

/** 10 미만은 소수 첫째 자리까지, 그 이상은 정수로 표시 */
private fun fmt(value: Double): String =
    if (value < 10) ((value * 10).roundToInt() / 10.0).toString() else value.roundToInt().toString()
