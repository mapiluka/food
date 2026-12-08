package com.example.foodlens

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState {
    data object Idle : UiState
    data class Loading(val photo: Bitmap) : UiState
    /** [savedAs] 는 이 결과를 이미 기록했을 때 기록한 끼니 (중복 기록 방지용) */
    data class Success(val photo: Bitmap, val result: NutritionResult, val savedAs: MealType? = null) : UiState
    data class Error(val photo: Bitmap?, val message: String) : UiState
}

class FoodViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val repository = MealRepository(app)

    private val _today = MutableStateFlow(loadToday())

    /** 오늘 먹은 기록과 하루 목표 열량 */
    val today: StateFlow<DailySummary> = _today.asStateFlow()

    /** 사진을 찍은 시각으로 추측한 끼니 (화면에서 바꿀 수 있음) */
    fun suggestedMeal(): MealType = MealType.forHour(LocalTime.now().hour)

    private fun loadToday() = DailySummary(
        goalKcal = repository.dailyGoalKcal,
        entries = repository.entriesOn(LocalDate.now()),
    )

    /** 날짜가 바뀌었을 수 있으니 화면이 다시 보일 때마다 호출합니다. */
    fun refreshToday() {
        _today.value = loadToday()
    }

    /** 현재 분석 결과를 [meal] 끼니로 기록합니다. */
    fun recordMeal(meal: MealType) {
        val current = _state.value as? UiState.Success ?: return
        if (current.savedAs != null || !current.result.isFood) return
        val r = current.result
        repository.add(
            MealEntry(
                date = LocalDate.now(),
                mealType = meal,
                dishName = r.dishName,
                caloriesKcal = r.total.caloriesKcal,
                carbsG = r.total.carbsG,
                proteinG = r.total.proteinG,
                fatG = r.total.fatG,
                sodiumMg = r.total.sodiumMg,
            )
        )
        _state.value = current.copy(savedAs = meal)
        refreshToday()
    }

    fun removeMeal(id: String) {
        repository.remove(id)
        refreshToday()
    }

    /** 하루 목표 열량을 바꿉니다. 범위를 벗어나면 false. */
    fun setDailyGoal(kcal: Int): Boolean {
        if (kcal !in MealRepository.MIN_GOAL_KCAL..MealRepository.MAX_GOAL_KCAL) return false
        repository.dailyGoalKcal = kcal
        refreshToday()
        return true
    }

    private val analyzer: FoodAnalyzer? =
        BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() }?.let { FoodAnalyzer(it, BuildConfig.GEMINI_MODEL) }

    fun analyze(photoUri: Uri) {
        if (_state.value is UiState.Loading) return
        val analyzer = analyzer ?: run {
            _state.value = UiState.Error(
                null,
                "API 키가 없습니다. local.properties 에 GEMINI_API_KEY 를 추가한 뒤 다시 빌드하세요.",
            )
            return
        }

        viewModelScope.launch {
            var photo: Bitmap? = null
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    ImageUtils.loadScaledBitmap(getApplication<Application>().contentResolver, photoUri)
                }
                photo = bitmap
                _state.value = UiState.Loading(bitmap)

                val result = withContext(Dispatchers.IO) {
                    analyzer.analyze(ImageUtils.toJpegBytes(bitmap))
                }
                _state.value = UiState.Success(bitmap, result)
            } catch (e: Exception) {
                _state.value = UiState.Error(photo, describe(e))
            }
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is AnalysisException -> e.message ?: "분석에 실패했습니다."
        is SocketTimeoutException -> "응답이 너무 오래 걸립니다. 잠시 후 다시 시도해 주세요."
        is UnknownHostException, is ConnectException -> "네트워크에 연결할 수 없습니다. 인터넷 연결을 확인하세요."
        is IOException -> "네트워크 오류가 발생했습니다: ${e.message ?: e.javaClass.simpleName}"
        else -> "분석에 실패했습니다: ${e.message ?: e.javaClass.simpleName}"
    }
}
