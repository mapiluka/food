package com.example.foodlens

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState {
    data object Idle : UiState
    data class Loading(val photo: Bitmap) : UiState
    data class Success(val photo: Bitmap, val result: NutritionResult) : UiState
    data class Error(val photo: Bitmap?, val message: String) : UiState
}

class FoodViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state.asStateFlow()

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
        is IOException -> "네트워크 오류: ${e.javaClass.simpleName} - ${e.message}"
        else -> "분석에 실패했습니다: ${e.message ?: e.javaClass.simpleName}"
    }
}
