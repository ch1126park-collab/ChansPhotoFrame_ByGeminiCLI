# 📜 Development Log - PhotoFramebyChan

이 파일은 대화 내용과 개발 진행 상황을 기록하는 로그입니다.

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
