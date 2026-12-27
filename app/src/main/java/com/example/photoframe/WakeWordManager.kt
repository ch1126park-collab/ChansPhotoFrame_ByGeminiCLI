package com.example.photoframe

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

class WakeWordManager(
    private val context: Context,
    private val onWakeWordDetected: () -> Unit
) : RecognitionListener {

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var isRunning = false
    private var isPaused = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val modelDir: File
        get() = File(context.getExternalFilesDir(null), "model-ko")

    val hasOfflineModel: Boolean
        get() = modelDir.exists() && modelDir.isDirectory

    fun start() {
        if (isRunning) return
        if (!hasOfflineModel) {
            Log.i("PhotoFrame", "WakeWordManager: model-ko not found at ${modelDir.absolutePath}")
            return
        }
        isRunning = true
        Thread {
            try {
                val loadedModel = Model(modelDir.absolutePath)
                val recognizer = Recognizer(loadedModel, 16000.0f)
                val service = SpeechService(recognizer, 16000.0f)
                model = loadedModel
                speechService = service
                service.startListening(this)
                service.setPause(isPaused)
                Log.i("PhotoFrame", "WakeWordManager: Vosk listening started")
            } catch (e: Exception) {
                Log.e("PhotoFrame", "WakeWordManager: failed to start Vosk", e)
                isRunning = false
            }
        }.start()
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        speechService?.setPause(paused)
    }

    fun stop() {
        isRunning = false
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
        model?.close()
        model = null
    }

    override fun onPartialResult(hypothesis: String?) = checkWakeWord(hypothesis)
    override fun onResult(hypothesis: String?) = checkWakeWord(hypothesis)
    override fun onFinalResult(hypothesis: String?) = checkWakeWord(hypothesis)

    override fun onError(e: Exception?) {
        Log.e("PhotoFrame", "WakeWordManager error", e)
    }

    override fun onTimeout() {}

    private fun checkWakeWord(jsonStr: String?) {
        if (isPaused || jsonStr.isNullOrBlank()) return
        try {
            val obj = JSONObject(jsonStr)
            val text = (obj.optString("text") + " " + obj.optString("partial")).replace(" ", "")
            if (text.contains("헤이찬찬") || text.contains("찬찬")) {
                Log.i("PhotoFrame", "WakeWordManager: wake word detected ($text)")
                mainHandler.post { onWakeWordDetected() }
            }
        } catch (_: Exception) {
        }
    }
}
