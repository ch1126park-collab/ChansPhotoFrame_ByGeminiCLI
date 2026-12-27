package com.example.photoframe

import android.content.Context
import android.util.Log
import java.io.File

/**
 * 오프라인 호출어("헤이 찬찬") 상시 대기 매니저 골격.
 * `app/src/main/assets/model-ko` 또는 외부 저장소의 `model-ko` 디렉터리에
 * Vosk 한국어 경량 모델이 배치되면 실제 인식 엔진을 초기화하도록 확장합니다.
 */
class WakeWordManager(
    private val context: Context,
    private val onWakeWordDetected: () -> Unit
) {
    private var isRunning = false
    private var isPaused = false

    val hasOfflineModel: Boolean
        get() {
            val externalModel = File(context.getExternalFilesDir(null), "model-ko")
            return externalModel.exists() && externalModel.isDirectory
        }

    fun start() {
        if (isRunning) return
        isRunning = true
        if (!hasOfflineModel) {
            Log.i("PhotoFrame", "WakeWordManager: model-ko not found; standby skeleton active")
        } else {
            Log.i("PhotoFrame", "WakeWordManager: ready for Vosk integration")
        }
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
    }

    fun triggerForDebug() {
        if (isRunning && !isPaused) onWakeWordDetected()
    }

    fun stop() {
        isRunning = false
    }
}
