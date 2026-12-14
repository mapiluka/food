# FoodLens: 사진 한 장으로 하는 식단 관리

음식 사진을 찍으면 AI가 **열량과 영양 성분**을 추정하고, 아침·점심·저녁으로 기록하면서
**이 음식을 먹어도 하루 목표 열량을 넘지 않는지** 바로 알려주는 안드로이드 앱입니다.

- 📑 **발표 자료**: [PowerPoint (FoodLens_presentation.pptx)](docs/FoodLens_presentation.pptx) · [PDF로 바로 보기](docs/FoodLens_presentation.pdf)
  - 8번 슬라이드의 실행 영상(약 35초)은 PowerPoint 파일에서 재생됩니다. PDF에는 영상 첫 화면만 보입니다.
- 💻 **소스 코드**: [app/src/main/java/com/example/foodlens](app/src/main/java/com/example/foodlens)

## 만든 이유

다이어트나 건강 관리를 할 때 가장 귀찮은 일이 열량 계산입니다.

- 음식마다 이름을 검색해 열량표를 찾아야 합니다.
- 한 그릇이 몇 g인지 모르면 숫자가 크게 달라집니다.
- 하루에 얼마나 먹었는지 직접 더해야 해서 금방 포기하게 됩니다.

FoodLens는 **사진 찍기 → AI 분석 → 먹어도 되는지 판정 → 끼니별 기록** 네 단계로 이 과정을 줄입니다.

## 주요 기능

### 1. AI 음식 분석

사진 속 음식의 이름, 분량, 총 열량, 탄수화물·당류·식이섬유·단백질·지방·나트륨, 재료별 열량을 추정합니다. 추정 신뢰도도 함께 보여줍니다.

<p>
<img src="docs/images/analyze.jpg" width="320" alt="차슈 마요 덮밥 분석 결과. 작은 공기 1그릇(약 300g), 620 kcal, 신뢰도 높음">
<img src="docs/images/nutrients.jpg" width="320" alt="영양 성분과 재료별 열량. 탄수화물 68g, 단백질 20g, 지방 29g, 나트륨 920mg">
</p>

### 2. 아침·점심·저녁 기록

- 분석한 음식을 끼니별로 기록합니다. 끼니는 현재 시각으로 자동 선택되고 바꿀 수 있습니다.
- 하루 목표 열량은 기본 2000 kcal이며 800~5000 kcal 사이에서 바꿀 수 있습니다.
- 목표를 **아침 30% · 점심 35% · 저녁 35%**로 나눠 끼니별 권장량을 보여줍니다.
- 기록은 휴대폰 안에 저장되어 앱을 다시 켜도 남아 있습니다(최근 30일). 잘못 기록한 항목은 삭제할 수 있습니다.

<p>
<img src="docs/images/today.jpg" width="320" alt="오늘 요약 카드. 2090/2500 kcal, 아침 620, 점심 1470, 저녁 0">
<img src="docs/images/log.jpg" width="320" alt="오늘의 식사 기록. 아침 차슈 마요 덮밥 620kcal, 점심 팬케이크 650kcal와 자루우동 820kcal">
</p>

### 3. 먹어도 될까? 판정

오늘 이미 먹은 열량에 이 음식을 더했을 때를 기준으로 판정합니다. 색과 함께 글자로도 표시합니다.

| 판정 | 조건 |
|---|---|
| 🟢 **먹어도 괜찮아요** | 먹은 뒤에도 하루 목표의 90% 미만이고, 이번 끼니 합계가 권장량의 1.2배 이하 |
| 🟠 **주의가 필요해요** | 먹은 뒤 하루 목표의 90% 이상이 되거나, 이번 끼니 합계가 권장량의 1.2배를 넘음 |
| 🔴 **하루 열량을 넘어요** | 먹은 뒤 하루 합계가 목표 열량을 초과 |

## 실제 사용 예 (목표 2500 kcal인 하루)

| 상황 | 화면 | 결과 |
|---|---|---|
| 아침 620 kcal 기록 후, 점심 팬케이크 650 kcal | <img src="docs/images/verdict_safe.jpg" width="280" alt="먹어도 괜찮아요. 2050/2500 kcal, 450 kcal 남음"> | 🟢 괜찮음: 먹어도 450 kcal 남음 |
| 점심에 자루우동 정식 820 kcal 추가 | <img src="docs/images/verdict_caution.jpg" width="280" alt="주의가 필요해요. 점심 합계 1470 kcal로 점심 권장량 875 kcal 초과"> | 🟠 주의: 점심만 1470 kcal로 권장량 875 kcal 초과 |
| 저녁 규나베 1150 kcal | <img src="docs/images/verdict_danger.jpg" width="280" alt="하루 열량을 넘어요. 3240/2500 kcal, 740 kcal 초과"> | 🔴 위험: 먹으면 3240 kcal로 740 kcal 초과 |

## 동작 방식

1. 사진을 긴 변 1024픽셀로 줄여 JPEG로 변환합니다.
2. Gemini API에 사진과 지시문을 보내고, 정해진 JSON 형식(음식 이름, 분량, 열량, 영양 성분, 음식별 내역, 신뢰도)으로만 답을 받습니다.
3. 응답을 파싱해 화면에 표시합니다.
4. 끼니를 고르면 오늘 기록·하루 목표와 비교해 판정을 보여줍니다.
5. "기록하기"를 누르면 휴대폰에 저장되고 오늘 합계에 반영됩니다.

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 언어·UI | Kotlin, Jetpack Compose (Material 3) |
| AI | Google Gemini API 무료 등급 (`gemini-flash-latest`, 실패 시 `gemini-flash-lite-latest`) |
| 저장 | SharedPreferences (JSON) |
| 구조 | ViewModel + Repository |
| 빌드 | Android Gradle Plugin 8.13, minSdk 26, compileSdk 36 |

## 프로젝트 구조

| 파일 | 역할 |
|---|---|
| `MainActivity.kt` | 화면: 사진 찍기, 갤러리 선택, 결과 표시 |
| `FoodViewModel.kt` | 화면 상태 관리, 오류 메시지 변환 |
| `FoodAnalyzer.kt` | Gemini API 호출(REST), 재시도·모델 전환, 응답 JSON 파싱 |
| `ImageUtils.kt` | 사진 회전 보정, 크기 축소, JPEG 변환 |
| `NutritionResult.kt` | 분석 결과 데이터 구조 |
| `MealLog.kt` | 끼니 구분, 하루 합계, 판정 규칙, 기록 저장 형식 |
| `MealRepository.kt` | 식사 기록과 목표 열량을 휴대폰에 저장 |
| `MealUi.kt` | 오늘 요약 카드, 판정 카드, 기록 목록, 목표 변경 창 |

## 개발하며 해결한 문제

| 문제 | 해결 |
|---|---|
| API 비용 | 유료 API 대신 Gemini 무료 등급 사용 |
| 분석이 1분 넘게 걸림 | AI의 생각 단계를 끄고, 사진 크기를 줄이고, 40초 안에 답이 없으면 가벼운 모델로 전환 |
| 503 서버 혼잡 오류 | 2초·4초 간격으로 자동 재시도, 그래도 실패하면 다른 모델 사용 |
| 빌드 오류 | OneDrive 폴더의 파일 잠금 문제 → 프로젝트를 OneDrive 밖(`C:\dev5`)으로 옮겨 해결 |

## 한계와 개선 방향

- 열량은 사진만 보고 낸 **추정치**라 양에 따라 오차가 있고, 판정은 열량만 비교한 참고용입니다. 의학적 조언이 아닙니다.
- 인터넷이 필요하고, 무료 등급은 분당·하루 요청 횟수 제한이 있습니다.
- 앞으로 넣고 싶은 기능: 나트륨 경고(예: 자루우동 정식 2100mg), 주간 열량 통계, 키·몸무게·활동량으로 목표 자동 계산.

## 실행 방법

1. 저장소를 OneDrive 밖, 한글이 없는 경로(예: `C:\dev\food`)에 받습니다.
   ```
   git clone https://github.com/mapiluka/food.git
   ```
2. Android Studio에서 **File → Open**으로 폴더를 엽니다.
   - "Trust Project"가 뜨면 **Trust Project**를 누릅니다.
   - "Please Select Gradle JVM"이 뜨면 **Use JVM 21**을 누릅니다.
3. https://aistudio.google.com/apikey 에서 API 키를 무료로 발급받습니다.
4. 프로젝트 폴더의 `local.properties`에 한 줄을 추가합니다(`local.properties.example` 참고).
   ```
   GEMINI_API_KEY=발급받은_키
   ```
5. 실행 버튼을 누릅니다.

> `local.properties`에는 API 키가 들어 있어 `.gitignore`로 GitHub에 올라가지 않게 했습니다.
