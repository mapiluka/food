package com.example.foodlens

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** 분석 실패(키 오류, 무료 한도 초과, 차단된 응답 등). message 는 화면에 그대로 표시됩니다. */
class AnalysisException(message: String) : Exception(message)

/**
 * 음식 사진(JPEG)을 Gemini API(무료 등급)에 보내 열량·영양 성분 추정치를 받아옵니다.
 * 별도 라이브러리 없이 REST 로 직접 호출합니다.
 * 네트워크 호출이 블로킹이므로 반드시 백그라운드 스레드(Dispatchers.IO)에서 호출하세요.
 */
class FoodAnalyzer(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    /** 서버가 붐빌 때 다시 시도하기 전 기다리는 시간 (시도할 때마다 2배) */
    private val retryDelayMs: Long = 2_000,
    /** 기본 모델 응답을 기다리는 최대 시간. 넘으면 가벼운 모델로 넘어갑니다. */
    private val primaryTimeoutMs: Int = 40_000,
    /** 가벼운 모델 응답을 기다리는 최대 시간 */
    private val fallbackTimeoutMs: Int = 60_000,
) {

    /**
     * 사진을 분석합니다.
     * Gemini 서버가 붐비면(HTTP 500/503) 잠시 기다렸다 다시 시도하고,
     * 그래도 안 되거나 응답이 너무 늦으면 더 가벼운 [FALLBACK_MODEL] 로 시도합니다.
     */
    fun analyze(jpegBytes: ByteArray): NutritionResult {
        var first: Pair<Int, String>? = null
        for (currentModel in listOf(model, FALLBACK_MODEL).distinct()) {
            var delay = retryDelayMs
            val timeoutMs = if (currentModel == model) primaryTimeoutMs else fallbackTimeoutMs
            for (attempt in 1..MAX_ATTEMPTS) {
                val (status, text) = requestOnce(currentModel, jpegBytes, timeoutMs)
                if (status in 200..299) return parseResult(extractText(text))
                if (first == null) first = status to text
                // 응답이 너무 늦으면 같은 모델로 또 기다리지 않고 다음(가벼운) 모델로 넘어감
                if (status == TIMEOUT) break
                if (status !in RETRYABLE_STATUS) {
                    // 원래 모델의 오류(키 오류, 한도 초과 등)는 바로 알림.
                    // 대체 모델이 없는(404) 등의 오류면 원래 오류를 보여줌.
                    if (currentModel == model) throw AnalysisException(describeHttpError(status, text))
                    break
                }
                if (attempt < MAX_ATTEMPTS) {
                    Thread.sleep(delay)
                    delay *= 2
                }
            }
        }
        val (status, text) = first!!
        throw AnalysisException(describeHttpError(status, text))
    }

    /**
     * 한 모델로 한 번 요청합니다. 모델의 "생각" 단계를 꺼서 빠르게 응답받되,
     * 생각을 끌 수 없는 모델은 400 을 돌려주므로 그때는 설정 없이 한 번 더 보냅니다.
     */
    private fun requestOnce(model: String, jpegBytes: ByteArray, timeoutMs: Int): Pair<Int, String> {
        val result = post(model, buildBody(jpegBytes, disableThinking = true), timeoutMs)
        if (result.first == 400) return post(model, buildBody(jpegBytes, disableThinking = false), timeoutMs)
        return result
    }

    private fun buildBody(jpegBytes: ByteArray, disableThinking: Boolean): JSONObject {
        val generationConfig = JSONObject()
            // 응답을 아래 JSON 스키마로 강제 → 파싱 실패 걱정 없이 바로 화면에 표시
            .put("responseMimeType", "application/json")
            .put("responseJsonSchema", JSONObject(RESULT_SCHEMA))
        if (disableThinking) {
            generationConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }

        return JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray()
                                .put(
                                    JSONObject().put(
                                        "inlineData",
                                        JSONObject()
                                            .put("mimeType", "image/jpeg")
                                            .put("data", Base64.getEncoder().encodeToString(jpegBytes)),
                                    )
                                )
                                .put(JSONObject().put("text", "이 사진의 음식을 분석해 주세요.")),
                        )
                ),
            )
            .put("generationConfig", generationConfig)
    }

    /** 요청을 보내고 (HTTP 상태 코드, 응답 본문) 을 돌려줍니다. 시간 초과면 상태 코드는 [TIMEOUT]. */
    private fun post(model: String, body: JSONObject, timeoutMs: Int): Pair<Int, String> {
        val payload = body.toString().toByteArray(Charsets.UTF_8)
        val connection = (URL("$baseUrl/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = timeoutMs
            doOutput = true
            setFixedLengthStreamingMode(payload.size)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            connection.outputStream.use { it.write(payload) }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            return status to text
        } catch (e: SocketTimeoutException) {
            return TIMEOUT to ""
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** 항상 최신 Flash 모델을 가리키는 별칭. local.properties 의 GEMINI_MODEL 로 바꿀 수 있습니다. */
        const val DEFAULT_MODEL = "gemini-flash-latest"

        /** 기본 모델이 붐빌 때 대신 쓰는 더 가벼운 모델 */
        const val FALLBACK_MODEL = "gemini-flash-lite-latest"

        /** 모델마다 최대 시도 횟수 */
        private const val MAX_ATTEMPTS = 3

        /** 잠시 후 다시 시도하면 될 수 있는 서버 오류 */
        private val RETRYABLE_STATUS = setOf(500, 502, 503, 504)

        /** 응답 시간 초과를 나타내는 내부용 상태 코드 */
        private const val TIMEOUT = -1

        private val SYSTEM_PROMPT = """
            당신은 음식 사진을 보고 열량과 영양 성분을 추정하는 영양 분석가입니다.

            사진에 보이는 음식을 식별하고, 접시·그릇·수저 등 크기를 가늠할 수 있는 단서를 이용해
            사진에 담긴 분량 전체의 무게와 영양 성분을 추정하세요. 여러 음식이 함께 있으면
            (예: 밥, 국, 반찬) items 에 각각 나누어 적고, total 은 그 합계로 채웁니다.
            한식 등 지역 음식은 그 음식의 일반적인 조리법(기름, 양념, 육수)을 기준으로 계산하세요.

            사용자는 한국어 화면에서 결과를 보므로 dish_name, serving_description, 각 item 의 name,
            notes 는 한국어로 작성합니다. notes 에는 추정의 근거가 된 가정이나 수치가 크게 달라질 수 있는
            요인(예: 숨겨진 재료, 소스 양)을 한두 문장으로 적으세요. 분량이나 재료가 불확실하면
            confidence 를 낮추세요.

            사진에 음식이 없으면 is_food 를 false 로, 수치는 모두 0 으로, items 는 빈 배열로 두고
            notes 에 무엇이 보이는지 간단히 적으세요.
        """.trimIndent()

        private fun num(description: String) = mapOf("type" to "number", "description" to description)
        private fun str(description: String) = mapOf("type" to "string", "description" to description)

        private fun obj(properties: Map<String, Any>) = mapOf(
            "type" to "object",
            "properties" to properties,
            "required" to properties.keys.toList(),
            "additionalProperties" to false,
        )

        private val RESULT_SCHEMA: Map<String, Any> = obj(
            mapOf(
                "is_food" to mapOf("type" to "boolean"),
                "dish_name" to str("음식 이름 (여러 음식이면 대표 이름, 예: '김치찌개 백반')"),
                "serving_description" to str("사진 속 분량 설명, 예: '1인분 (약 450g)'"),
                "total" to obj(
                    mapOf(
                        "calories_kcal" to num("총 열량 (kcal)"),
                        "carbs_g" to num("탄수화물 (g)"),
                        "protein_g" to num("단백질 (g)"),
                        "fat_g" to num("지방 (g)"),
                        "sugar_g" to num("당류 (g)"),
                        "fiber_g" to num("식이섬유 (g)"),
                        "sodium_mg" to num("나트륨 (mg)"),
                    )
                ),
                "items" to mapOf(
                    "type" to "array",
                    "items" to obj(
                        mapOf(
                            "name" to str("개별 음식 이름"),
                            "estimated_weight_g" to num("추정 무게 (g)"),
                            "calories_kcal" to num("열량 (kcal)"),
                            "carbs_g" to num("탄수화물 (g)"),
                            "protein_g" to num("단백질 (g)"),
                            "fat_g" to num("지방 (g)"),
                        )
                    ),
                ),
                "confidence" to mapOf("type" to "string", "enum" to listOf("low", "medium", "high")),
                "notes" to str("추정의 가정과 주의점"),
            )
        )

        private fun describeHttpError(status: Int, body: String): String {
            val detail = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull()
            return when (status) {
                TIMEOUT -> "Gemini 서버 응답이 너무 늦습니다. 1~2분 뒤 다시 시도해 주세요."
                429 -> "무료 사용 한도를 초과했습니다. 잠시 후(또는 내일) 다시 시도해 주세요."
                500, 502, 503, 504 -> "Gemini 서버에 요청이 몰려 있습니다. 1~2분 뒤 다시 시도해 주세요."
                400, 401, 403 -> "요청이 거부되었습니다. API 키를 확인하세요. (${detail ?: "HTTP $status"})"
                404 -> "모델을 찾을 수 없습니다. local.properties 의 GEMINI_MODEL 을 확인하세요. (${detail ?: "HTTP $status"})"
                else -> "서버 오류가 발생했습니다. 잠시 후 다시 시도해 주세요. (${detail ?: "HTTP $status"})"
            }
        }

        /** generateContent 응답에서 모델이 쓴 JSON 문자열만 꺼냅니다. */
        internal fun extractText(responseBody: String): String {
            val root = try {
                JSONObject(responseBody)
            } catch (e: Exception) {
                throw IOException("서버 응답을 해석할 수 없습니다.", e)
            }
            val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw AnalysisException("이 사진은 분석할 수 없습니다. 다른 사진으로 시도해 주세요.")
            if (candidate.optString("finishReason") == "MAX_TOKENS") {
                throw AnalysisException("응답이 중간에 잘렸습니다. 다시 시도해 주세요.")
            }
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            val text = buildString {
                for (i in 0 until (parts?.length() ?: 0)) {
                    val part = parts!!.getJSONObject(i)
                    // 모델의 사고 과정(thought)은 건너뛰고 최종 답만 사용
                    if (!part.optBoolean("thought", false)) append(part.optString("text"))
                }
            }
            if (text.isBlank()) throw AnalysisException("이 사진은 분석할 수 없습니다. 다른 사진으로 시도해 주세요.")
            return text
        }

        internal fun parseResult(json: String): NutritionResult {
            val root = JSONObject(json)
            val total = root.getJSONObject("total")
            val itemsJson = root.getJSONArray("items")
            return NutritionResult(
                isFood = root.getBoolean("is_food"),
                dishName = root.getString("dish_name"),
                servingDescription = root.getString("serving_description"),
                total = Nutrients(
                    caloriesKcal = total.getDouble("calories_kcal"),
                    carbsG = total.getDouble("carbs_g"),
                    proteinG = total.getDouble("protein_g"),
                    fatG = total.getDouble("fat_g"),
                    sugarG = total.getDouble("sugar_g"),
                    fiberG = total.getDouble("fiber_g"),
                    sodiumMg = total.getDouble("sodium_mg"),
                ),
                items = (0 until itemsJson.length()).map { i ->
                    val item = itemsJson.getJSONObject(i)
                    FoodItem(
                        name = item.getString("name"),
                        estimatedWeightG = item.getDouble("estimated_weight_g"),
                        caloriesKcal = item.getDouble("calories_kcal"),
                        carbsG = item.getDouble("carbs_g"),
                        proteinG = item.getDouble("protein_g"),
                        fatG = item.getDouble("fat_g"),
                    )
                },
                confidence = when (root.getString("confidence")) {
                    "high" -> Confidence.HIGH
                    "medium" -> Confidence.MEDIUM
                    else -> Confidence.LOW
                },
                notes = root.getString("notes"),
            )
        }
    }
}
