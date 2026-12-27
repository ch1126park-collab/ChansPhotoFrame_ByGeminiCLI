# 📜 Development Log - PhotoFramebyChan

이 파일은 대화 내용과 개발 진행 상황을 기록하는 로그입니다.

## 📅 2026-12-27
### 🛠️ 44단계: Vosk 오프라인 음성 명령 직접 처리 (Google 앱 불필요)
1. **명령 모드 통합 (`WakeWordManager.kt`, `MainActivity.kt`)**: `"헤이 찬찬"` 호출어 감지 또는 상단 마이크 버튼 클릭 시 Vosk 오프라인 모델이 직접 명령 모드(`isCommandMode`)로 전환되어 `"이전"`, `"다음"`, `"어디"`, `"언제"` 키워드를 인식하고 콜백(`onCommandDetected`)을 실행하도록 확장.
2. **태블릿 실기기 모델 배치**: `vosk-model-small-ko-0.22`를 `/sdcard/Android/data/com.example.photoframe/files/model-ko`에 배치 완료.
3. **빌드 & 실기기 설치 & 푸시**: `.\gradlew.bat assembleDebug --offline` 성공, `HA1W2BQF` 태블릿 설치·실행 및 `origin/master` 푸시 완료.

### 🛠️ 43단계: `vosk-android` 오프라인 호출어("헤이 찬찬") 실제 연동
1. **의존성 추가 (`app/build.gradle`)**: `com.alphacephei:vosk-android:0.3.47` 추가.
2. **`WakeWordManager.kt` 구현**: 외부 저장소(`/sdcard/Android/data/com.example.photoframe/files/model-ko`)의 Vosk 한국어 모델을 로드해 `SpeechService`로 상시 대기하며, `"헤이 찬찬"` / `"찬찬"` 감지 시 콜백 실행. 동영상 소리 ON 및 음성 명령 인식 중 자동 일시 중지(`setPause`) 지원.
3. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug` 성공 및 `HA1W2BQF` 태블릿 설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 42단계: 음성 인식 서비스 미지원 시 Toast 안내 추가
1. **`VoiceAssistant.kt` 개선**: `SpeechRecognizer.isRecognitionAvailable(context)`가 `false`일 때 화면에 `"음성 인식 서비스(Google 앱 등)가 설치되어 있지 않습니다."` Toast 안내를 표시하고 `onListeningChanged(false)`를 보장.
2. **TB371FC 실기기 원인 확인**: `pm query-services -a android.speech.RecognitionService` 결과 `No services found`로 확인(Google 앱 미설치).

### 🛠️ 41단계: 호출어("헤이 찬찬") 상시 대기 설정 토글 및 `WakeWordManager` 골격
1. **`AppSettings.isWakeWordEnabled` 및 설정 UI (`PhotoRepository.kt`, `PhotoFrameComponents.kt`)**: 설정 메뉴에 `호출어 상시 대기 ("헤이 찬찬")` 토글(기본값 `false`) 및 안내 문구 추가.
2. **`WakeWordManager.kt` 신규 생성 및 연동 (`MainActivity.kt`)**: 오프라인 Vosk 모델(`model-ko`) 감지 시 `VoiceAssistant.startListening()`을 호출하는 구조와 동영상 소리 ON / 음성 인식 중 자동 일시 중지(`setPaused`) 연동 완료.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 40단계: 음성 명령 대기 중 슬라이드쇼 일시정지
1. **`effectivePaused`에 `isVoiceListening` 추가 (`MainActivity.kt`)**: 마이크 버튼 클릭 후 음성 명령을 기다리는 동안 슬라이드쇼 타이머가 멈추도록 수정.
2. **에뮬레이터 음성 인식 미동작 원인 확인**: `logcat`에서 `SodaSpeechRecognizer: Failed to get language pack of required locale: error 12` (`ko-KR` 오프라인 언어팩 미설치) 확인.

### 🛠️ 39단계: 음성 제어 1단계 (상단 마이크 버튼 + 한국어 TTS + 음성 명령)
1. **`VoiceAssistant.kt` & `RECORD_AUDIO` 권한 추가**: Android 내장 `TextToSpeech` (`Locale.KOREAN`) 및 `SpeechRecognizer` (`ko-KR`) 기반 음성 입출력 유틸리티 구현.
2. **상단 마이크 버튼 및 피드백 배지 (`MainActivity.kt`)**: 상단 컨트롤 바에 마이크 아이콘 추가, 인식 중일 때 금색 강조 및 `"듣고 있어요..."` 배지 표시. 키워드(`이전`, `다음`, `어디`, `언제`) 매칭으로 사진 전환 및 위치/날짜/나이 TTS 응답 지원.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 38단계: 릴리스 APK(`assembleRelease`) 빌드 및 서명 설정
1. **서명 및 최적화 설정 (`app/build.gradle`, `app/proguard-rules.pro`)**: 로컬 릴리스 키스토어(`app/photoframe-release.jks`, `.gitignore` 제외) 생성, `signingConfigs.release` 및 `minifyEnabled true` / `shrinkResources true` 적용.
2. **릴리스 빌드 검증**: `.\gradlew.bat assembleRelease --offline -x lintVitalAnalyzeRelease -x lintVitalRelease` 성공 (`app/build/outputs/apk/release/app-release.apk`).

## 📅 2026-12-18
### 🛠️ 37단계: `sync_exif_gps.ps1` 로그·체크포인트·초기화·오류 개선
1. **100장 단위 진행 로그 & GPS 주입 로그**: 100장마다 진행 현황(`[진행]`)을 출력하고, GPS 주입 시 대상/원본 경로(`[주입 완료]`)를 출력하도록 개선.
2. **기처리 파일 목록(`sync_exif_gps_done.txt`) & `-ResetState`**: 이미 처리한 파일을 기록해 재실행 시 건너뛰며, `-ResetState` 옵션으로 목록 초기화 가능.
3. **`FromStream(..., $false, $false)` 적용**: GDI+ 픽셀 전체 검증을 생략해 `Invalid SOS parameters for sequential JPEG` 경고를 줄이고 속도를 개선했으며, 예외 발생 시 정확한 파일 경로를 출력.

## 📅 2026-12-17
### 🛠️ 36단계: 리사이즈 사진 GPS EXIF 일괄 주입 스크립트 (`scripts/sync_exif_gps.ps1`)
1. **원본 GPS 동기화 스크립트 작성 (`scripts/sync_exif_gps.ps1`)**: `E:\사진_동영상` 원본 사진과 `C:\디지털액자_다찬재` 리사이즈 사진(`re_*.jpg`)을 파일명으로 매칭해, 리사이즈 시 누락된 GPS EXIF(`0x0000..0x001F`)를 주입하는 PowerShell 스크립트 작성 (`-DryRun`, `-Limit`, `-SourceRoot`, `-TargetRoot` 지원).
2. **Global `AGENTS.md` 토큰 절약 규칙 추가**: 대량 반복 작업은 독립 스크립트로 제공해 토큰 소비를 최소화하도록 규칙 기록.

### 🛠️ 35단계: 다음 사진 전환 버벅임 개선 (캐싱 및 프리패칭 최적화)
1. **`Geocoder` 및 메타데이터 메모리 캐시 (`PhotoRepository.kt`, `MainActivity.kt`)**: 위경도(`%.3f,%.3f`) 기반 `geocodeCache`와 사진별 `metadataCache`를 도입해 동일 장소·재방문 사진의 네트워크/ML Kit 중복 연산 제거.
2. **프리패칭 `memoryCacheKey` 일치 및 분석 해상도 축소 (`MainActivity.kt`)**: 다음 사진 프리패칭 시 본 화면 `AsyncImage`와 동일한 `memoryCacheKey`를 사용해 메모리 캐시 히트율을 높이고, ML Kit/Palette 분석용 비트맵 크기를 `500px → 300px`로 축소해 연산 부하 경감.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 34단계: 센서·충전 상태 주기적 1회성 확인으로 CPU 최적화
1. **실시간 센서 리스너 제거 (`MainActivity.kt`, `AutoStartService.kt`)**: 상시 `registerListener` 대신 15초(`MainActivity`) / 30초(`AutoStartService`) 주기로만 가속도·조도 센서를 1회성으로 읽고 즉시 `unregisterListener`하도록 개선해 CPU 및 배터리 소모 대폭 절감.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

## 📅 2026-12-09
### 🛠️ 33단계: 대기 화면을 작은 안내 배너로 교체 & 핀치 인 폴더 보기 버그 수정
1. **`SleepNoticeBanner` 교체 (`PhotoFrameComponents.kt`, `MainActivity.kt`)**: 화면 켜짐 조건 미충족 시 전체 검은 대기 화면(`StandbyScreen`)으로 덮지 않고 사진 슬라이드쇼를 유지하며, 하단 중앙에 작은 안내 배너(`"... · 잠시 후 화면이 꺼집니다"`)만 표시해 태블릿 기본 Sleep Timeout에 따라 자동 꺼짐.
2. **핀치 인(`scale < 0.8f`) 버그 수정 (`MainActivity.kt`)**: `transformable`의 `enabled`를 `true`로 변경해 일반 재생 중에도 두 손가락 핀치 인으로 폴더 썸네일 그리드가 정상 열리도록 수정.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

## 📅 2026-12-08
### 🛠️ 32단계: 동영상 재생 위치 탐색 시크바 추가
1. **동영상 탐색 시크바 (`MainActivity.kt`)**: 동영상 재생 중 화면을 탭해 `showUI`가 켜졌을 때 하단에 `Slider` 및 현재/총 시간(`mm:ss`)을 표시하고, `activeVideoView?.seekTo(...)`로 즉시 구간 이동이 가능하도록 구현.
2. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 31단계: 스와이프 전환 시 `EnterTransition.None` 보장
1. **전환 효과 완전 제거 (`MainActivity.kt`)**: `AnimatedContent`의 `transitionSpec`에서 `isSwiping || lastTransitionWasSwipe`를 함께 확인해 스와이프 전환 직후 기존 슬라이드/페이드/회전 효과가 개입하지 않고 줌인만 적용되도록 보완.
2. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 30단계: 상단 음소거 빠른 토글 & 스와이프 후 줌인 전용 전환
1. **상단 컨트롤 바 음소거 토글 (`MainActivity.kt`)**: 상단 바에 `VolumeOff` / `VolumeUp` 아이콘 버튼을 추가해 설정 창 없이 즉시 동영상 음소거를 전환할 수 있도록 개선.
2. **스와이프 후 줌인 전용 애니메이션 (`lastTransitionWasSwipe`)**: 드래그로 이전/다음 사진 전환 시 `lastTransitionWasSwipe` 플래그를 통해 회전/이동 없이 나타난 그대로 부드럽게 줌인(`1.0f → 1.15f`)만 적용되도록 수정.
3. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 29단계: 상단 썸네일 스트립과 정보창 겹침 방지
1. **상단 여백 조정 (`PhotoFrameComponents.kt`, `MainActivity.kt`)**: `TopThumbnailStrip`이 표시 중이고 정보창이 상단(`TopStart` / `TopEnd`)에 배치될 때 상단 패딩을 `96.dp`로 적용해 두 UI가 겹치지 않도록 개선.
2. **에뮬레이터 검증 & 태블릿 설치**: `.\gradlew.bat assembleDebug --offline` 성공, `emulator-5554` 확인 후 `HA1W2BQF` 태블릿 설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 28단계: 정보창 왼쪽 아래 고정 버그(`HARDWARE` 비트맵 예외) 수정
1. **`allowHardware(false)` 적용 (`MainActivity.kt`)**: Coil이 기본으로 디코딩하는 `HARDWARE` 비트맵에서 `bmp.getPixel()` 호출 시 예외가 발생해 정보창이 항상 `BottomStart`(왼쪽 아래)로 폴백되던 버그를 수정. 이제 피사체를 피한 가장 어두운 코너로 정상 배치됨.
2. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 27단계: 번인 방지 상단 썸네일 스트립 (이전 1 · 현재 · 다음 1 & 10장 왕복 이동)
1. **컴팩트 스트립 & '현재' 라벨 제거 (`PhotoFrameComponents.kt`, `MainActivity.kt`)**: 상단 썸네일을 이전 1개 · 현재(금색 테두리, 글자 없음) · 다음 1개로 축소.
2. **번인 방지 좌우 왕복 이동**: `stripBiasStep` (`0..10`) 및 `BiasAlignment` + `animateFloatAsState`를 적용해 사진이 바뀔 때마다 상단 스트립이 왼쪽 끝 ↔ 오른쪽 끝 사이를 10장 주기로 부드럽게 왕복 이동.
3. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 26단계: 드래그 중 슬라이드쇼 타이머 일시정지
1. **드래그 중 타이머 정지 (`MainActivity.kt`)**: `effectivePaused = isPaused || isLongPressing || isSwiping`으로 변경해 사용자가 좌우 드래그하는 동안 슬라이드쇼 타이머가 만료되어 강제로 다음 사진으로 넘어가지 않도록 수정.
2. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 25단계: 이전 사진 스와이프 시 현재 사진 재출현 버그 수정
1. **`changePhoto(-1)` 큐 처리 수정 (`MainActivity.kt`)**: 이전 사진으로 이동(`step < 0`)할 때 현재 사진을 `historyPhotos`에 잘못 추가하고 바로 다시 꺼내던 버그를 수정. `step < 0`일 때는 현재 사진을 `upcomingPhotos` 앞쪽으로 옮기고 `historyPhotos`에서 진짜 이전 사진을 꺼내도록 변경.
2. **빌드 & 에뮬레이터 검증**: `.\gradlew.bat assembleDebug --offline` 성공 및 `emulator-5554` 재설치·실행 완료 (로컬 Git 커밋만 수행).

### 🛠️ 24단계: 스와이프 전환 깜빡임 제거 및 TB371FC(2944×1840) 에뮬레이터 검증
1. **스와이프 전환 깜빡임 제거 (`MainActivity.kt`)**: 스와이프 직후 `LaunchedEffect(currentPhotoFile)`의 Ken Burns 애니메이션이 `1.0f`에서 부드럽게 시작하도록 고정(`startPattern = 0`)하고 `crossfade(false)`를 적용해 재로드 깜빡임을 제거.
2. **TB371FC 해상도(`2944×1840`, 280 dpi) 에뮬레이터 선검증 후 태블릿 설치**: `emulator-5554`에서 스와이프 및 `logcat` 오류 0건을 확인한 뒤 `HA1W2BQF` 태블릿에 설치 완료 (로컬 Git 커밋만 수행).

### 🛠️ 23단계: `pointerInput` 터치 먹통 버그 수정 및 에뮬레이터 선검증
1. **`pointerInput` 재시작 버그 수정 (`MainActivity.kt`)**: `pointerInput(scale, effectivePaused)`가 터치 직후 `isLongPressing = true`로 인해 코루틴이 취소·재시작되던 문제를 `pointerInput(Unit)` + `rememberUpdatedState`로 해결.
2. **에뮬레이터(`Tablet_P11`) 선검증 후 태블릿 설치**: `emulator-5554`에서 설치, 탭, 좌우 스와이프 및 `logcat` 오류 0건을 먼저 확인한 뒤 `HA1W2BQF` 태블릿에 설치 완료 (로컬 Git 커밋만 수행).

### 🛠️ 22단계: 통합 제스처 처리(`awaitEachGesture`)로 스와이프 안정화
1. **단일 제스처 루프 통합 (`MainActivity.kt`)**: 분리되어 있던 `detectTapGestures`와 `detectHorizontalDragGestures`를 `awaitEachGesture` 단일 블록으로 통합. `touchSlop` 초과 시 즉시 가로 스와이프 모드로 진입해 터치 가로채기 없이 부드럽게 동작하도록 개선.
2. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug --offline` 성공 및 태블릿(`HA1W2BQF`) 재설치 확인 (로컬 Git 커밋만 수행).

### 🛠️ 21단계: 자연스러운 페이지 넘김 스와이프 애니메이션
1. **1/4 임계값 & 연속 페이지 넘김 (`MainActivity.kt`)**: `swipeOffsetX`를 `Animatable(0f)`로 전환하고, 화면 너비의 1/4 이상 드래그 후 손을 떼면 현재 위치에서부터 `-width`/`+width`까지 부드럽게 애니메이션으로 마저 넘어간 뒤 전환 효과 없이 즉시 다음/이전 사진으로 교체되도록 구현.
2. **제스처 충돌 해결**: `detectHorizontalDragGestures`와 `detectTapGestures`를 계층 분리해 한 손가락 스와이프가 안정적으로 인식되도록 개선.
3. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug --offline` 성공 및 태블릿(`HA1W2BQF`) 재설치 확인 (로컬 Git 커밋만 수행).

### 🛠️ 20단계: 실시간 인터랙티브 스와이프(이전/다음 사진 미리 따라오기)
1. **실시간 드래그 추적 (`MainActivity.kt`)**: `swipeOffsetX`를 도입해 손가락으로 왼쪽/오른쪽 드래그 시 현재 사진이 실시간으로 따라 움직이고, 반대편에서 다음/이전 사진이 화면 너비에 맞춰 자연스럽게 나타나도록 구현.
2. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug --offline` 성공 및 태블릿(`HA1W2BQF`) 재설치 확인 (로컬 Git 커밋만 수행).

### 🛠️ 19단계: 좌우 스와이프 제스처 충돌 해결
1. **스와이프 제스처 개선 (`MainActivity.kt`)**: `transformable`을 `effectivePaused || scale > 1f`일 때만 활성화해 일반 재생 중 한 손가락 가로 스와이프 이벤트를 가로채지 않도록 수정. 임계값 `50f` 기준으로 왼쪽 드래그 시 다음 사진(`changePhoto(1)`), 오른쪽 드래그 시 이전 사진(`changePhoto(-1)`)이 즉시 전환됨.
2. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug --offline` 성공 및 태블릿(`HA1W2BQF`) 재설치 확인 (로컬 Git 커밋만 수행).

### 🛠️ 18단계: 썸네일 스트립 큐 Shift 수정 및 좌우 스와이프 제스처 추가
1. **썸네일 스트립 큐 Shift 수정 (`MainActivity.kt`)**: 상단 썸네일 스트립에서 N번째 이전/다음 사진을 탭했을 때 `historyPhotos`와 `upcomingPhotos`가 선택 위치에 맞춰 함께 Shift되고 `refillUpcoming`으로 다음 3장이 갱신되도록 수정.
2. **좌우 스와이프(드래그) 이전/다음 이동 (`MainActivity.kt`)**: 확대 상태가 아닐 때(`scale == 1f`) `detectHorizontalDragGestures`로 오른쪽 스와이프(`> 80f`) 시 이전 사진, 왼쪽 스와이프(`< -80f`) 시 다음 사진으로 전환되도록 구현.
3. **빌드 & 실기기 설치**: `.\gradlew.bat assembleDebug --offline` 성공 및 태블릿(`HA1W2BQF`) 재설치 확인 (로컬 Git 커밋만 수행).

### 🛠️ 17단계: 상단 이전 3장 · 현재 · 다음 3장 썸네일 스트립 & Global UI 미리보기 규칙
1. **상단 썸네일 스트립 (`TopThumbnailStrip`, `PhotoFrameComponents.kt`, `MainActivity.kt`)**: 최근 재생한 최대 3장(`historyPhotos`), 현재 미디어(금색 테두리 강조), 다음에 나올 최대 3장(`upcomingPhotos`)을 상단에 항상 표시하며 탭 시 즉시 이동. `LazyRow` 기반 반응형으로 가로/세로 모드 모두 지원.
2. **설정 토글 (`PhotoRepository.kt`, `PhotoFrameComponents.kt`)**: `SettingsDialog`에 `상단 이전/다음 썸네일 항상 표시` 체크박스 추가(기본값 `true`).
3. **Global `AGENTS.md` 규칙 추가**: `C:\Users\ifly2\.gemini\AGENTS.md`에 UI 변경 시 `generative_ui` 기반 인터랙티브 HTML 비포/애프터 미리보기를 먼저 제시하도록 기록.
4. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 16단계: 스캔 폴더별 미디어 개수 미리보기
1. **폴더별 미디어 카운트 (`PhotoRepository.kt`, `PhotoFrameComponents.kt`)**: `PhotoRepository.countMediaInFolder`를 추가하고, `SettingsDialog`가 열릴 때 백그라운드에서 `Media/Photoframe`, `DCIM/Camera`, `Pictures`의 미디어 개수를 조회해 칩 라벨에 표시.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 15단계: 스캔 폴더 사용자 지정 기능 추가
1. **폴더 설정 및 재스캔 (`PhotoRepository.kt`, `MainActivity.kt`, `PhotoFrameComponents.kt`)**: `AppSettings.scanFolder`(기본 `Media/Photoframe`)를 추가하고, `SettingsDialog`에서 `Media/Photoframe`, `DCIM/Camera`, `Pictures` 프리셋 칩 또는 직접 입력으로 스캔 경로를 변경해 즉시 재스캔할 수 있도록 구현.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 14단계: 폴더 그리드 자동 스크롤
1. **현재 항목 위치로 자동 스크롤 (`PhotoFrameComponents.kt`)**: `FolderGalleryDialog`에서 `rememberLazyGridState()`와 `LaunchedEffect(currentIndex)`를 사용해 다이얼로그가 열릴 때 현재 재생 중인 사진/동영상 위치로 자동 스크롤되도록 개선.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 13단계: 폴더 그리드 현재 항목 강조 표시
1. **현재 미디어 강조 (`PhotoFrameComponents.kt`, `MainActivity.kt`)**: `FolderGalleryDialog`에 `currentPath`를 전달하여 현재 재생 중인 사진/동영상 썸네일에 금색(`#FFD700`) 3.dp 테두리와 좌측 상단 `현재` 배지를 표시.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 12단계: 핀치 인(두 손가락 축소) 폴더 썸네일 보기
1. **핀치 인 제스처 연동 (`MainActivity.kt`)**: 두 손가락으로 축소(`scale < 0.8f`) 시 슬라이드쇼를 일시정지하고 현재 미디어가 속한 폴더의 전체 사진/동영상을 그리드로 표시.
2. **폴더 썸네일 그리드 (`FolderGalleryDialog`, `PhotoFrameComponents.kt`)**: `LazyVerticalGrid` 기반 썸네일 목록(동영상 재생 아이콘 배지 포함)을 제공하며, 항목 선택 시 즉시 해당 미디어로 전환 후 슬라이드쇼 재개.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 11단계: 동영상 진행 바 연동
1. **동영상 재생 진행률 동기화 (`MainActivity.kt`)**: `activeVideoView`의 `currentPosition / duration`을 200ms 주기로 읽어 `slideProgress`에 반영함으로써 동영상 재생 중에도 진행 바가 부드럽게 채워지도록 개선.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 10단계: 동영상 음소거 설정 및 `ImageLoaderFactory` 마이그레이션
1. **동영상 음소거 설정 (`PhotoRepository.kt`, `PhotoFrameComponents.kt`, `MainActivity.kt`)**: `AppSettings.isVideoMuted`(기본값 `true`) 및 `SettingsDialog` 체크박스(`동영상 음소거`)를 추가해 `VideoView` 재생 시 소리 On/Off 제어 가능.
2. **`ImageLoaderFactory` 적용 (`MainActivity.kt`, `AndroidManifest.xml`)**: `PhotoFrameApplication`을 추가해 싱글톤 `ImageLoader`를 제공하고, deprecated된 `LocalImageLoader` 경고를 제거.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 9단계: 동영상 파일 지원 (`MP4`, `MOV`, `MKV`)
1. **동영상 스캔 및 DB v6 마이그레이션 (`PhotoRepository.kt`, `AndroidManifest.xml`)**: `READ_MEDIA_VIDEO` 권한 및 `MediaStore.Video` 쿼리 추가, `MediaMetadataRetriever`로 동영상 해상도/회전 추출 및 `is_video` 컬럼 저장.
2. **동영상 재생 (`MainActivity.kt`)**: `VideoView`를 통해 무음 자동 재생하며, 재생 완료 시(`setOnCompletionListener`) 자동으로 다음 미디어로 전환. 동영상 재생 중에는 슬라이드쇼 타이머가 강제 전환하지 않도록 처리.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 8단계: 태블릿 현재 위치 기반 날씨 조회
1. **위치 기반 날씨 연동 (`MainActivity.kt`, `PhotoRepository.kt`, `AndroidManifest.xml`)**: `ACCESS_COARSE_LOCATION` 권한 및 `LocationManager.getLastKnownLocation`을 사용해 태블릿의 현재 위치(미확인 시 서울 폴백)로 Open-Meteo 날씨 및 미세먼지를 조회하도록 개선.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 7단계: 정보창 배경 블러(Glassmorphism) 적용
1. **Glassmorphism UI (`PhotoFrameComponents.kt`)**: `PhotoInfoOverlay`의 배경 전용 레이어를 분리하여 Android 12+에서는 `Modifier.blur(12.dp)`를 적용하고, 구버전에서는 반투명 배경(`alpha = 0.55f`) + 얇은 유리 테두리(`BorderStroke`) + 그림자(`shadowElevation`)로 폴백되도록 구현.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 6단계: 이전 사진 버튼 동작 통일
1. **`changePhoto(step: Int)` 통합 (`MainActivity.kt`)**: 좌측 이전 사진 터치 영역(`changePhoto(-1)`)도 우측 다음/타이머(`changePhoto(1)`)와 동일한 `changePhoto` 로직을 공유하도록 개선. 이전 이동 시에도 추억 여행 필터, 다음 사진 프리패칭, 진행 바 위치 회전이 일관되게 적용됨.
2. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 5단계: UI 컴포넌트 분리 (`PhotoFrameComponents.kt`) 및 힙 덤프 정리
1. **UI 컴포넌트 분리 (`PhotoFrameComponents.kt`)**: `StandbyScreen`, `SettingsDialog`, `PhotoInfoOverlay`, `MapDialog`, `MemoryTripDialog`, `MemoryBadge`를 `MainActivity.kt`에서 분리해 가독성과 유지보수성 향상.
2. **프로젝트 용량 최적화**: 루트 폴더의 665MB 힙 덤프 파일(`java_pid7748.hprof`) 삭제 및 `.gitignore`에 `*.hprof` 추가.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 4단계: 모듈 분리 (`PhotoRepository.kt`) 및 `MediaStore` 기반 스캔 전환
1. **데이터/비즈니스 로직 분리 (`PhotoRepository.kt`)**: `PhotoDbHelper`, 데이터 모델(`SimplePhoto`, `PhotoMetadata`, `WeatherInfo`, `AppSettings` 등), `WeatherService`, `PhotoRepository`, `PhotoMetadataExtractor`를 `MainActivity.kt`에서 분리.
2. **`MediaStore` 기반 스캔 전환**: `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` 쿼리를 우선 사용하고, 결과가 없을 때만 기존 `File` 기반 폴더 스캔으로 폴백하도록 개선해 Android 11+ Scoped Storage 호환성 확보.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 3단계: 조건 만족 시 자동 실행 및 락스크린 자동 해제
1. **`AutoStartService` & `BootReceiver` 구현** (`AutoStartService.kt`): Foreground Service(`specialUse`)로 충전 상태, 가속도 센서(`!isFlat`), 취침 시간(`!in 1..5`)을 상시 감시하고, 조건 만족 시 `WakeLock`으로 Sleep 상태를 깨워 `MainActivity`를 자동 실행. 재부팅 시에도 설정이 켜져 있으면 자동 시작.
2. **락스크린 자동 해제 (`MainActivity.kt`)**: `setShowWhenLocked(true)`, `setTurnScreenOn(true)` 및 `KeyguardManager.requestDismissKeyguard()`를 적용해 보안 잠금이 없는 락스크린을 자동 해제하고 진입.
3. **설정 UI 연동**: `SettingsDialog`에 `조건 만족 시 자동 실행 (충전·거치 시)` 옵션 추가 및 `SYSTEM_ALERT_WINDOW` 권한 안내 연동.
4. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 2단계: 어두운 영역 우선 배치 고도화
1. **휘도 기반 스마트 코너 선택 (`selectSmartCorner`, `calculateRegionLuminance`)**: `AUTO` 모드에서 4개 코너(가로 35%, 세로 25% 영역)의 픽셀 평균 휘도를 샘플링(step 6)하여 계산.
2. **피사체 회피 + 가독성 + 번인 방지**: ML Kit 피사체와 겹치지 않는 코너를 우선 후보로 두고, 그중 가장 어두운 코너를 선택하며 동률 시 직전 코너와 다른 위치를 우선 선택하도록 개선.
3. **빌드 검증**: `.\gradlew.bat assembleDebug --offline` 성공 확인 (로컬 Git 커밋만 수행).

### 🛠️ 1단계 버그 수정 및 안정화
1. **정보창 위치 설정(`overlayPos`) 연동**: `SettingsDialog`에서 선택한 위치 옵션(`AUTO`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`, `TOP_LEFT`, `TOP_RIGHT`)이 `PhotoInfoOverlay` 정렬에 실제로 반영되도록 수정.
2. **성장 개월수 계산 조건 수정**: `extractEnhancedMetadata`의 개월수 표기 기준을 `pY >= 2019`에서 `pY >= 2018`로 수정하여 2018년생 사진도 개월수로 표시되도록 보완.
3. **세로 슬라이드 전환 효과 구현**: `TransitionType.SLIDE_VERTICAL`에 `slideInVertically` / `slideOutVertically` 애니메이션 분기 추가.
4. **네트워크 리소스 누수 방지**: `fetchWeather()`에서 `OkHttpClient`를 재사용(`weatherClient`)하고 `Response.use {}`로 스트림을 안전하게 닫도록 개선.
5. **빌드 검증**: Android Studio 내장 JDK 17(`jbr`) 환경에서 `.\gradlew.bat assembleDebug --offline` 성공 확인.

## 📅 2026-05-12 ~ 2026-05-13
### 🛠️ 주요 구현 및 개선 사항
1.  **지능형 UI/UX 혁신**
    *   **정보창 수동 드래그 및 사진별 위치 기억**: 사용자가 직접 옮긴 위치를 DB(v5)에 저장하여 영구 보존.
    *   **인터랙티브 추억 여행**: 사진 길게 누르기 제스처와 2시간 타이머 기반의 스마트 필터링 구현.
    *   **정보창 크게 보기**: 기본 1.5배 확대 모드 적용 및 레이아웃 짤림 현상(IntrinsicSize.Max) 완전 해결.
    *   **날짜/위치 분석 고도화**: EXIF 미지원 대응(파일명 파싱) 및 "위치 확인중/없음" 피드백 강화.

2.  **하드웨어 및 전력 최적화**
    *   **스마트 에너지 절약(Eco-Mode)**: CameraX + ML Kit 얼굴 인식을 통한 자동 화면 제어 구현.
    *   **번인 방지 시스템**: 진행 바 위치 순환(Edge Rotation) 및 미세 픽셀 시프트(Jitter) 적용.
    *   **완전 이머시브 모드**: 네비게이션 바 간섭 해결 및 화면 전체 활용.

3.  **앱 브랜딩 및 시스템 연동**
    *   **정체성 강화**: 커스텀 액자 아이콘 제작 및 'PhotoFramebyChan' 앱 이름 변경 적용.
    *   **지도 연동**: 앱 내 WebView 기반 구글 지도 팝업 기능 추가.
    *   **자동 동기화**: 모든 코드 변경 사항 GitHub(`origin/master`) 자동 푸시 및 로그 기록 자동화.

### ✅ 개발 환경
*   **Build**: Android Studio 내장 JDK 17 (JBR) 사용.
*   **Target**: Lenovo P11 Tablet (Android 11+ 최적화).
*   **Repo**: https://github.com/ch1126park-collab/ChansPhotoFrame_ByGeminiCLI

---
*Next Steps: 동영상 파일 지원 및 정보창 배경 블러(Glassmorphism) 효과 적용.*
