package com.example.photoframe

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.VideoView
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.palette.graphics.Palette
import androidx.lifecycle.lifecycleScope
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.compose.AsyncImage
import coil.disk.DiskCache
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.math.abs

import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class PhotoFrameApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
            .diskCache { DiskCache.Builder().directory(this.cacheDir.resolve("image_cache")).maxSizeBytes(512L * 1024 * 1024).build() }
            .build()
    }
}

class MainActivity : ComponentActivity(), SensorEventListener {
    private lateinit var prefs: SharedPreferences
    private val JAE_HYUN_BIRTH_CAL = Calendar.getInstance().apply { set(2017, Calendar.DECEMBER, 11) }
    private var sensorManager: SensorManager? = null
    private var isCharging by mutableStateOf(false)
    private var isFlat by mutableStateOf(false)
    private var isSleepTime by mutableStateOf(false)
    private var currentLux by mutableStateOf(100f)
    private var weatherInfo by mutableStateOf<WeatherInfo?>(null)
    private var isPersonPresent by mutableStateOf(true)
    private var cameraExecutor: ExecutorService? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.requestDismissKeyguard(this, null)
        }
        prefs = getSharedPreferences("photo_frame_settings", Context.MODE_PRIVATE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        registerReceiver(powerReceiver, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED) })
        
        lifecycleScope.launch {
            while (true) {
                try {
                    val (lat, lng) = getTabletLocation()
                    weatherInfo = withContext(Dispatchers.IO) { WeatherService.fetchWeather(lat, lng) }
                } catch (e: Exception) { Log.e("PhotoFrame", "Weather error", e) }
                delay(TimeUnit.MINUTES.toMillis(30))
            }
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LaunchedEffect(Unit) { while (true) { refreshDeviceConditions(); delay(15000L) } }
                val initialSettings = remember { AppSettings(
                    prefs.getBoolean("is_shuffle", true),
                    prefs.getInt("duration_seconds", 10),
                    prefs.getBoolean("is_highlight", false),
                    OverlayPosition.valueOf(prefs.getString("overlay_pos", "AUTO") ?: "AUTO"),
                    prefs.getBoolean("is_auto_night", true),
                    prefs.getBoolean("is_large_overlay", true),
                    prefs.getBoolean("is_presence_mode", false),
                    prefs.getBoolean("is_auto_start", false),
                    prefs.getBoolean("is_video_muted", true),
                    prefs.getString("scan_folder", "Media/Photoframe") ?: "Media/Photoframe",
                    prefs.getBoolean("show_thumbnail_strip", true),
                    prefs.getBoolean("is_wake_word", false)
                ) }
                LaunchedEffect(initialSettings.isPresenceDetectionMode) { if (initialSettings.isPresenceDetectionMode) startPresenceDetection(this@MainActivity) }
                LaunchedEffect(initialSettings.isAutoStartEnabled) { if (initialSettings.isAutoStartEnabled) AutoStartService.start(this@MainActivity) }
                PhotoFrameScreen(initialSettings, JAE_HYUN_BIRTH_CAL, ::saveSettings, applicationContext.imageLoader, isSleepTime, isCharging, isFlat, currentLux, weatherInfo, isPersonPresent)
            }
        }
    }

    private fun getTabletLocation(): Pair<Double, Double> {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (loc != null) return Pair(loc.latitude, loc.longitude)
        }
        return Pair(37.5665, 126.9780)
    }

    private fun startPresenceDetection(context: Context) {
        if (cameraExecutor != null) return
        cameraExecutor = Executors.newSingleThreadExecutor()
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val faceDetector = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
            val imageAnalysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            
            var lastDetectionTime = System.currentTimeMillis()
            imageAnalysis.setAnalyzer(cameraExecutor!!) { imageProxy ->
                val now = System.currentTimeMillis()
                if (now - lastDetectionTime > 5000) { // 5초마다 분석
                    val image = InputImage.fromMediaImage(imageProxy.image!!, imageProxy.imageInfo.rotationDegrees)
                    faceDetector.process(image)
                        .addOnSuccessListener { faces -> isPersonPresent = faces.isNotEmpty(); lastDetectionTime = now }
                        .addOnCompleteListener { imageProxy.close() }
                } else {
                    imageProxy.close()
                }
            }
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, imageAnalysis)
            } catch (e: Exception) { Log.e("PhotoFrame", "Camera binding failed", e) }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun stopPresenceDetection(context: Context) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({ cameraProviderFuture.get().unbindAll() }, ContextCompat.getMainExecutor(context))
        cameraExecutor?.shutdown()
        cameraExecutor = null
        isPersonPresent = true
    }

    private fun hideSystemBars() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val s = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            isCharging = s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL; updateSystemKeepScreenOn()
        }
    }
    override fun onResume() {
        super.onResume()
        AutoStartService.isMainActivityForeground = true
        refreshDeviceConditions()
    }
    override fun onPause() { super.onPause(); AutoStartService.isMainActivityForeground = false; sensorManager?.unregisterListener(this) }
    override fun onDestroy() { super.onDestroy(); unregisterReceiver(powerReceiver) }
    override fun onSensorChanged(event: SensorEvent?) {
        when (event?.sensor?.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                isFlat = abs(event.values[2]) > 9.0 && abs(event.values[0]) < 2.0 && abs(event.values[1]) < 2.0
                updateSystemKeepScreenOn()
                sensorManager?.unregisterListener(this, event.sensor)
            }
            Sensor.TYPE_LIGHT -> {
                currentLux = event.values[0]
                sensorManager?.unregisterListener(this, event.sensor)
            }
        }
    }
    fun refreshDeviceConditions() {
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val s = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        isCharging = s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL
        isSleepTime = checkIsSleepTime()
        updateSystemKeepScreenOn()
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.also { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)?.also { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    private fun checkIsSleepTime(): Boolean = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 1..5
    private fun updateSystemKeepScreenOn() { if (!isSleepTime && isCharging && !isFlat) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    private fun saveSettings(s: AppSettings) { 
        prefs.edit().apply { 
            putBoolean("is_shuffle", s.isShuffle)
            putInt("duration_seconds", s.durationSeconds)
            putBoolean("is_highlight", s.isHighlightMode)
            putString("overlay_pos", s.overlayPos.name)
            putBoolean("is_auto_night", s.isAutoNightMode)
            putBoolean("is_large_overlay", s.isLargeOverlay)
            putBoolean("is_presence_mode", s.isPresenceDetectionMode)
            putBoolean("is_auto_start", s.isAutoStartEnabled)
            putBoolean("is_video_muted", s.isVideoMuted)
            putString("scan_folder", s.scanFolder)
            putBoolean("show_thumbnail_strip", s.isShowThumbnailStrip)
            putBoolean("is_wake_word", s.isWakeWordEnabled)
            apply() 
        } 
        if (s.isPresenceDetectionMode) startPresenceDetection(this) else stopPresenceDetection(this)
        if (s.isAutoStartEnabled) AutoStartService.start(this) else AutoStartService.stop(this)
    }
}

@Composable
fun PhotoFrameScreen(initialSettings: AppSettings, birthCal: Calendar, onSaveSettings: (AppSettings) -> Unit, imageLoader: ImageLoader, isSleepTime: Boolean, isCharging: Boolean, isFlat: Boolean, currentLux: Float, weather: WeatherInfo?, isPersonPresent: Boolean) {
    val context = LocalContext.current
    val requiredPermissions = mutableListOf<String>().apply { 
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
        } else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.RECORD_AUDIO)
    }
    var permissionsGranted by remember { mutableStateOf(requiredPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results -> permissionsGranted = results.values.all { it } }
    LaunchedEffect(Unit) { if (!permissionsGranted) launcher.launch(requiredPermissions.toTypedArray()) }
    var settings by remember { mutableStateOf(initialSettings) }
    var isSettingsOpen by remember { mutableStateOf(false) }
    var resetTrigger by remember { mutableStateOf(0) }
    
    val isAutoNightActive = settings.isAutoNightMode && currentLux < 10f
    val isPresenceStandby = settings.isPresenceDetectionMode && !isPersonPresent
    val isStandby = isSleepTime || !isCharging || isFlat || isAutoNightActive || isPresenceStandby

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (permissionsGranted) {
            PhotoSlideshow(settings, birthCal, { isSettingsOpen = true }, {
                val updated = settings.copy(isVideoMuted = !settings.isVideoMuted)
                settings = updated
                onSaveSettings(updated)
            }, resetTrigger, imageLoader, weather)
            if (isStandby) {
                SleepNoticeBanner(isSleepTime, !isCharging, isFlat, isAutoNightActive, isPresenceStandby, modifier = Modifier.align(Alignment.BottomCenter))
            }
            if (isSettingsOpen) SettingsDialog(settings, { settings = it; onSaveSettings(it) }, { isSettingsOpen = false }, { resetTrigger++ })
        } else Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("권한 필요 (저장공간, 카메라)", color = Color.White) }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotoSlideshow(settings: AppSettings, birthCal: Calendar, onOpenSettings: () -> Unit, onToggleMute: () -> Unit, resetTrigger: Int, imageLoader: ImageLoader, weather: WeatherInfo?) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val dbHelper = remember { PhotoDbHelper(context) }
    var photoPool by remember { mutableStateOf<List<SimplePhoto>>(listOf()) }
    var isIndexing by remember { mutableStateOf(false) }
    var currentPhotoFile by remember { mutableStateOf<File?>(null) }
    var transitionType by remember { mutableStateOf(TransitionType.FADE) }
    var metadata by remember { mutableStateOf<PhotoMetadata?>(null) }
    var isPaused by remember { mutableStateOf(false) }
    var currentPoolIndex by remember { mutableStateOf(-1) }
    val historyPhotos = remember { mutableStateListOf<SimplePhoto>() }
    val upcomingPhotos = remember { mutableStateListOf<SimplePhoto>() }
    var stripBiasStep by remember { mutableStateOf(0) }
    var stripBiasDir by remember { mutableStateOf(1) }
    var showUI by remember { mutableStateOf(false) }
    var showMap by remember { mutableStateOf(false) }
    var slideProgress by remember { mutableStateOf(0f) }
    var progressAlignment by remember { mutableStateOf(Alignment.BottomCenter) }
    var progressOffset by remember { mutableStateOf(Offset.Zero) }
    var isProgressVertical by remember { mutableStateOf(false) }
    
    var highlightModeEndTime by remember { mutableStateOf(0L) }
    val isHighlightModeActive = remember(highlightModeEndTime, settings.isHighlightMode) { settings.isHighlightMode || System.currentTimeMillis() < highlightModeEndTime }
    var relatedModeEndTime by remember { mutableStateOf(0L) }
    val isRelatedModeActive = remember(relatedModeEndTime) { System.currentTimeMillis() < relatedModeEndTime }
    var relatedPhotoPaths by remember { mutableStateOf<Set<String>>(setOf()) }

    var showMemoryDialog by remember { mutableStateOf(false) }
    var showFolderGrid by remember { mutableStateOf(false) }
    var isLongPressing by remember { mutableStateOf(false) }
    var isSwiping by remember { mutableStateOf(false) }
    var lastTransitionWasSwipe by remember { mutableStateOf(false) }
    var isVoiceListening by remember { mutableStateOf(false) }
    val effectivePaused = isPaused || isLongPressing || isSwiping || isVoiceListening
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val swipeOffsetX = remember { Animatable(0f) }
    val transformState = rememberTransformableState { z, o, _ ->
        val nextScale = scale * z
        if (nextScale < 0.8f) {
            isPaused = true
            showFolderGrid = true
            scale = 1f
            offset = Offset.Zero
        } else if (effectivePaused) {
            scale = nextScale.coerceIn(0.75f, 5f)
            offset += o
        } else {
            scale = nextScale.coerceIn(0.75f, 1f)
        }
    }
    val relatedEffectScale by animateFloatAsState(targetValue = if (isRelatedModeActive) 1.05f else 1.0f, animationSpec = tween(1000))
    val animScale = remember { Animatable(1f) }; val animTranslationX = remember { Animatable(0f) }; val animTranslationY = remember { Animatable(0f) }; val animRotation = remember { Animatable(0f) }

    val faceDetector = remember { FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build()) }
    val objectDetector = remember { ObjectDetection.getClient(ObjectDetectorOptions.Builder().setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE).enableMultipleObjects().build()) }
    var lastCornerIndex by remember { mutableStateOf(0) }
    val metadataCache = remember { java.util.concurrent.ConcurrentHashMap<String, PhotoMetadata>() }

    val scope = rememberCoroutineScope()
    val currentMeta by rememberUpdatedState(metadata)
    val voiceAssistantRef = remember { mutableStateOf<VoiceAssistant?>(null) }
    val onVoiceAction = remember { mutableStateOf<(String) -> Unit>({}) }
    val voiceAssistant = remember {
        VoiceAssistant(
            context = context,
            onListeningChanged = { isVoiceListening = it },
            onResult = { spoken -> onVoiceAction.value(spoken) }
        ).also { voiceAssistantRef.value = it }
    }
    val wakeWordManager = remember {
        WakeWordManager(
            context = context,
            onWakeWordDetected = {
                isVoiceListening = true
                voiceAssistantRef.value?.speak("네, 말씀하세요.")
            },
            onCommandDetected = { cmd ->
                isVoiceListening = false
                onVoiceAction.value(cmd)
            }
        )
    }
    LaunchedEffect(settings.isWakeWordEnabled) {
        if (settings.isWakeWordEnabled) wakeWordManager.start() else wakeWordManager.stop()
    }
    DisposableEffect(Unit) {
        onDispose {
            wakeWordManager.stop()
            voiceAssistant.release()
        }
    }

    LaunchedEffect(Unit, resetTrigger, settings.scanFolder) {
        isIndexing = true
        withContext(Dispatchers.IO) {
            val cached = PhotoRepository.loadCachedPhotos(dbHelper)
            withContext(Dispatchers.Main) { photoPool = cached }
            val synced = PhotoRepository.syncPhotos(context, dbHelper, resetTrigger > 0, settings.scanFolder)
            withContext(Dispatchers.Main) { photoPool = synced }
        }
        isIndexing = false
    }

    val saveOverlayPosition: (String, Offset) -> Unit = { path, off ->
        scope.launch(Dispatchers.IO) {
            PhotoRepository.updateOverlayPosition(dbHelper, path, off)
            withContext(Dispatchers.Main) {
                photoPool = photoPool.map { if (it.path == path) it.copy(ox = off.x, oy = off.y) else it }
            }
        }
    }

    val getFilteredPool: () -> List<SimplePhoto> = {
        var base = if (isRelatedModeActive) photoPool.filter { it.path in relatedPhotoPaths } else photoPool
        if (isHighlightModeActive && !isRelatedModeActive) {
            val today = Calendar.getInstance()
            base = base.filter { p -> val pCal = Calendar.getInstance().apply { timeInMillis = p.exifDate }; pCal.get(Calendar.MONTH) == today.get(Calendar.MONTH) && pCal.get(Calendar.DAY_OF_MONTH) == today.get(Calendar.DAY_OF_MONTH) }
        }
        base.filter { if (isLandscape) it.width >= it.height else it.height > it.width }.sortedBy { it.path }
    }

    val refillUpcoming: (List<SimplePhoto>, Int) -> Unit = { filtered, curIdx ->
        if (filtered.isNotEmpty()) {
            while (upcomingPhotos.size < 3) {
                val nextIdx = if (settings.isShuffle) filtered.indices.random() else (curIdx + upcomingPhotos.size + 1) % filtered.size
                upcomingPhotos.add(filtered[nextIdx])
            }
        }
    }

    val changePhoto: (Int) -> Unit = { step ->
        val filtered = getFilteredPool()
        if (filtered.isNotEmpty()) {
            val curPhoto = currentPhotoFile?.let { curFile -> filtered.find { it.path == curFile.absolutePath } }
            val nextPhoto = if (step < 0) {
                if (curPhoto != null) {
                    upcomingPhotos.add(0, curPhoto)
                    while (upcomingPhotos.size > 3) upcomingPhotos.removeAt(upcomingPhotos.size - 1)
                }
                if (historyPhotos.isNotEmpty()) historyPhotos.removeAt(historyPhotos.size - 1)
                else {
                    currentPoolIndex = if (currentPoolIndex <= 0) filtered.size - 1 else currentPoolIndex - 1
                    filtered[currentPoolIndex]
                }
            } else {
                if (curPhoto != null && historyPhotos.lastOrNull()?.path != curPhoto.path) {
                    historyPhotos.add(curPhoto)
                    if (historyPhotos.size > 3) historyPhotos.removeAt(0)
                }
                if (upcomingPhotos.isNotEmpty()) upcomingPhotos.removeAt(0)
                else {
                    val idx = if (settings.isShuffle) filtered.indices.random() else (currentPoolIndex + 1) % filtered.size
                    filtered[idx]
                }
            }
            currentPoolIndex = filtered.indexOfFirst { it.path == nextPhoto.path }.takeIf { it >= 0 } ?: 0
            refillUpcoming(filtered, currentPoolIndex)
            currentPhotoFile = File(nextPhoto.path); transitionType = TransitionType.values().random(); slideProgress = 0f
            scale = 1f; offset = Offset.Zero
            upcomingPhotos.firstOrNull()?.let {
                imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(File(it.path))
                        .memoryCacheKey(it.path)
                        .build()
                )
            }
            
            val edges = listOf(Alignment.BottomCenter, Alignment.TopCenter, Alignment.CenterStart, Alignment.CenterEnd)
            progressAlignment = edges.random()
            isProgressVertical = progressAlignment == Alignment.CenterStart || progressAlignment == Alignment.CenterEnd
            progressOffset = Offset((-15..15).random().toFloat(), (-15..15).random().toFloat())

            stripBiasStep += stripBiasDir
            if (stripBiasStep >= 10) { stripBiasStep = 10; stripBiasDir = -1 }
            else if (stripBiasStep <= 0) { stripBiasStep = 0; stripBiasDir = 1 }
        }
    }

    onVoiceAction.value = { spoken ->
        val cmd = spoken.replace(" ", "")
        val m = currentMeta
        when {
            cmd.contains("이전") -> changePhoto(-1)
            cmd.contains("다음") -> changePhoto(1)
            cmd.contains("어디") -> {
                val loc = m?.location?.takeIf { it != "위치정보 없음" && it != "위치 확인중..." }
                val msg = if (loc != null) "${loc}에서 찍은 사진이에요." else "이 사진에는 위치 정보가 없어요."
                voiceAssistantRef.value?.speak(msg)
            }
            cmd.contains("언제") -> {
                val datePart = m?.date ?: "알 수 없는 날짜"
                val agePart = m?.ageInfo?.let { ", $it 때" } ?: ""
                voiceAssistantRef.value?.speak("${datePart}${agePart} 찍은 사진이에요.")
            }
            else -> {
                val datePart = m?.date ?: ""
                val agePart = m?.ageInfo ?: ""
                val locPart = m?.location?.takeIf { it != "위치정보 없음" && it != "위치 확인중..." } ?: ""
                val summary = listOf(datePart, agePart, locPart).filter { it.isNotBlank() }.joinToString(", ")
                voiceAssistantRef.value?.speak(if (summary.isNotBlank()) "${summary} 사진이에요." else "사진 정보가 없어요.")
            }
        }
    }

    LaunchedEffect(currentPhotoFile) { 
        currentPhotoFile?.let { f -> 
            val cached = metadataCache[f.absolutePath]
            val res = cached ?: withContext(Dispatchers.IO) {
                val baseMeta = PhotoMetadataExtractor.extractEnhancedMetadata(context, f, birthCal)
                val photoInPool = photoPool.find { it.path == f.absolutePath }
                val savedOffset = if (photoInPool != null && photoInPool.ox != -1f) Offset(photoInPool.ox, photoInPool.oy) else Offset(-1f, -1f)
                var align = Alignment.BottomStart; var tColor = Color.Black.copy(alpha = 0.6f); var txtColor = Color.White
                try {
                    val req = ImageRequest.Builder(context).data(f).size(300).allowHardware(false).build()
                    val r = imageLoader.execute(req)
                    if (r is SuccessResult) {
                        val bmp = r.drawable.toBitmap()
                        val inputImage = InputImage.fromBitmap(bmp, 0)
                        val faces = faceDetector.process(inputImage).await()
                        val objects = objectDetector.process(inputImage).await()
                        val rects = faces.map { it.boundingBox } + objects.map { it.boundingBox }
                        align = PhotoMetadataExtractor.selectSmartCorner(bmp, rects, lastCornerIndex)
                        lastCornerIndex = (lastCornerIndex + 1) % 4
                        val palette = Palette.from(bmp).generate()
                        val dominant = palette.getVibrantColor(AndroidColor.BLACK)
                        tColor = Color(dominant).copy(alpha = 0.7f)
                        txtColor = if (AndroidColor.red(dominant) * 0.299 + AndroidColor.green(dominant) * 0.587 + AndroidColor.blue(dominant) * 0.114 > 150) Color.Black else Color.White
                    }
                } catch(e:Exception) { }
                baseMeta.copy(detectedAlignment = align, themeColor = tColor, textColor = txtColor, manualOffset = savedOffset).also {
                    metadataCache[f.absolutePath] = it
                }
            }
            metadata = res
            scope.launch {
                animScale.snapTo(1f); animTranslationX.snapTo(0f); animTranslationY.snapTo(0f); animRotation.snapTo(0f)
                if (lastTransitionWasSwipe) {
                    lastTransitionWasSwipe = false
                    launch { animScale.animateTo(1.15f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }
                } else {
                    when ((0..3).random()) {
                        0 -> { launch { animScale.animateTo(1.15f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animTranslationX.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                        1 -> { animScale.snapTo(1.15f); launch { animScale.animateTo(1f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animRotation.animateTo(5f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                        2 -> { animScale.snapTo(1.1f); animTranslationX.snapTo(-50f); launch { animTranslationX.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                        3 -> { animScale.snapTo(1.1f); animTranslationY.snapTo(-50f); launch { animTranslationY.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animRotation.animateTo(-3f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                    }
                }
            }
        } 
    }
    val isCurrentVideo = currentPhotoFile?.let { PhotoMetadataExtractor.isVideoFile(it) } == true
    LaunchedEffect(isCurrentVideo, settings.isVideoMuted) {
        wakeWordManager.setPaused(isCurrentVideo && !settings.isVideoMuted)
    }
    var activeVideoView by remember { mutableStateOf<VideoView?>(null) }
    LaunchedEffect(photoPool, isLandscape, isRelatedModeActive, settings.isHighlightMode) { if (currentPhotoFile == null && photoPool.isNotEmpty()) changePhoto(1) }
    LaunchedEffect(effectivePaused, settings, isLandscape, isCurrentVideo) {
        if (!effectivePaused && !isCurrentVideo) {
            val steps = 100
            val stepD = (settings.durationSeconds * 1000L) / steps
            while (true) {
                if (slideProgress >= 1f) { slideProgress = 0f; changePhoto(1) }
                delay(stepD)
                slideProgress += 1f / steps
            }
        } else if (!effectivePaused && isCurrentVideo) {
            while (true) {
                activeVideoView?.let { vv ->
                    if (vv.duration > 0) {
                        slideProgress = (vv.currentPosition.toFloat() / vv.duration).coerceIn(0f, 1f)
                    }
                }
                delay(200L)
            }
        }
    }
    LaunchedEffect(showUI) { if (showUI) { delay(3000L); showUI = false } }

    val currentScale by rememberUpdatedState(scale)
    val currentEffectivePaused by rememberUpdatedState(effectivePaused)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = System.currentTimeMillis()
                        var totalDx = 0f
                        var dragged = false
                        val touchSlop = viewConfiguration.touchSlop
                        isLongPressing = true
                        try {
                            var pointer = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointer } ?: event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                if (event.changes.count { it.pressed } > 1) {
                                    isLongPressing = false
                                    break
                                }
                                val dx = change.position.x - change.previousPosition.x
                                totalDx += dx
                                if (!dragged && currentScale == 1f && !isPaused && abs(totalDx) > touchSlop) {
                                    dragged = true
                                    isSwiping = true
                                    isLongPressing = false
                                    scope.launch { swipeOffsetX.snapTo(0f) }
                                }
                                if (dragged) {
                                    change.consume()
                                    scope.launch { swipeOffsetX.snapTo(swipeOffsetX.value + dx) }
                                }
                            }
                        } finally {
                            isLongPressing = false
                        }

                        if (dragged) {
                            val threshold = size.width / 4f
                            val current = swipeOffsetX.value
                            val w = size.width.toFloat()
                            scope.launch {
                                if (current < -threshold) {
                                    lastTransitionWasSwipe = true
                                    swipeOffsetX.animateTo(-w, tween(220))
                                    changePhoto(1)
                                    swipeOffsetX.snapTo(0f)
                                } else if (current > threshold) {
                                    lastTransitionWasSwipe = true
                                    swipeOffsetX.animateTo(w, tween(220))
                                    changePhoto(-1)
                                    swipeOffsetX.snapTo(0f)
                                } else {
                                    swipeOffsetX.animateTo(0f, tween(200))
                                }
                                isSwiping = false
                            }
                        } else {
                            val elapsed = System.currentTimeMillis() - startTime
                            if (elapsed > 500 && scale == 1f) {
                                showMemoryDialog = true
                            } else if (elapsed <= 500) {
                                showUI = !showUI
                            }
                        }
                    }
                }
                .transformable(state = transformState, enabled = true)
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            Box(modifier = Modifier.fillMaxSize()) {
                val sx = swipeOffsetX.value
                if (sx < 0f) {
                    upcomingPhotos.firstOrNull()?.let { nextPhoto ->
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(File(nextPhoto.path)).memoryCacheKey(nextPhoto.path).build(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = widthPx + sx },
                            contentScale = ContentScale.Fit
                        )
                    }
                } else if (sx > 0f) {
                    historyPhotos.lastOrNull()?.let { prevPhoto ->
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(File(prevPhoto.path)).memoryCacheKey(prevPhoto.path).build(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = -widthPx + sx },
                            contentScale = ContentScale.Fit
                        )
                    }
                }
                AnimatedContent(
                    targetState = currentPhotoFile,
                    transitionSpec = {
                        if (isSwiping || lastTransitionWasSwipe) EnterTransition.None togetherWith ExitTransition.None
                        else getTransitionSpec(transitionType)
                    },
                    label = "PhotoTransition",
                    modifier = Modifier.scale(relatedEffectScale).graphicsLayer { translationX = sx }
                ) { file ->
                Box(Modifier.fillMaxSize()) {
                    if (file != null) {
                        if (PhotoMetadataExtractor.isVideoFile(file)) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        activeVideoView = this
                                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                        setOnPreparedListener { mp ->
                                            val vol = if (settings.isVideoMuted) 0f else 1f
                                            mp.setVolume(vol, vol)
                                            mp.isLooping = false
                                            start()
                                        }
                                        setOnCompletionListener { changePhoto(1) }
                                        setVideoPath(file.absolutePath)
                                    }
                                },
                                update = { vv ->
                                    activeVideoView = vv
                                    if (effectivePaused && vv.isPlaying) vv.pause()
                                    else if (!effectivePaused && !vv.isPlaying) vv.start()
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(file).memoryCacheKey(file.absolutePath).crossfade(false).build(), contentDescription = null,
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    if (isLongPressing || scale > 1f) { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                                    else { scaleX = animScale.value; scaleY = animScale.value; translationX = animTranslationX.value; translationY = animTranslationY.value; rotationZ = animRotation.value }
                                }, contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
            }
        }
        
        if (showMemoryDialog) {
            MemoryTripDialog(
                isHighlightActive = isHighlightModeActive,
                isRelatedActive = isRelatedModeActive,
                onHighlight = { if (isHighlightModeActive) highlightModeEndTime = 0 else highlightModeEndTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(2); showMemoryDialog = false; changePhoto(1) },
                onRelated = { if (isRelatedModeActive) relatedModeEndTime = 0 else {
                    val f = currentPhotoFile; val m = metadata
                    if (f != null && m != null) { val rel = photoPool.filter { p -> (File(p.path).parent == f.parent) || (m.rawExifDate > 0 && p.exifDate > 0 && abs(p.exifDate - m.rawExifDate) <= TimeUnit.DAYS.toMillis(30)) || (m.city != null && p.lat != 0.0 && PhotoMetadataExtractor.calculateDistance(m.latitude ?: 0.0, m.longitude ?: 0.0, p.lat, p.lng) < 50000) }.map { it.path }.toSet()
                        if (rel.isNotEmpty()) { relatedPhotoPaths = rel; relatedModeEndTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(2) } }
                }; showMemoryDialog = false; changePhoto(1) },
                onClose = { showMemoryDialog = false }
            )
        }

        metadata?.let { meta ->
            PhotoInfoOverlay(
                meta = meta,
                weather = weather,
                isLarge = settings.isLargeOverlay,
                overlayPos = settings.overlayPos,
                isTopStripVisible = settings.isShowThumbnailStrip && !showUI,
                onLocationClick = { showMap = true },
                onDragFinished = { off -> currentPhotoFile?.let { saveOverlayPosition(it.absolutePath, off) } }
            )
        }
        
        if (isHighlightModeActive || isRelatedModeActive) {
            MemoryBadge(isHighlight = isHighlightModeActive, modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(24.dp))
        }

        if (showMap && metadata?.latitude != null && metadata?.longitude != null) {
            MapDialog(metadata!!.latitude!!, metadata!!.longitude!!) { showMap = false }
        }

        if (showFolderGrid && currentPhotoFile != null) {
            val parentDir = currentPhotoFile!!.parent
            val folderPhotos = remember(parentDir, photoPool) {
                photoPool.filter { File(it.path).parent == parentDir }.sortedBy { it.path }
            }
            FolderGalleryDialog(
                folderName = File(parentDir ?: "").name.ifEmpty { "폴더" },
                photos = folderPhotos,
                currentPath = currentPhotoFile?.absolutePath,
                onSelect = { selected ->
                    currentPhotoFile = File(selected.path)
                    slideProgress = 0f
                    scale = 1f
                    offset = Offset.Zero
                    showFolderGrid = false
                    isPaused = false
                },
                onClose = {
                    showFolderGrid = false
                    isPaused = false
                }
            )
        }
        
        val progressModifier = if (isProgressVertical) {
            Modifier.fillMaxHeight().width(4.dp).align(progressAlignment).padding(vertical = 40.dp)
        } else {
            Modifier.fillMaxWidth().height(4.dp).align(progressAlignment).padding(horizontal = 40.dp)
        }
        LinearProgressIndicator(progress = slideProgress, modifier = progressModifier.systemBarsPadding().offset(progressOffset.x.dp, progressOffset.y.dp), color = Color.White.copy(alpha = 0.5f), trackColor = Color.Transparent)

        if (settings.isShowThumbnailStrip && !showUI && currentPhotoFile != null) {
            val currentSimple = photoPool.find { it.path == currentPhotoFile?.absolutePath }
            if (currentSimple != null) {
                val prevOne = historyPhotos.takeLast(1).map { it to "이전" }
                val nextOne = upcomingPhotos.take(1).map { it to "다음" }
                val stripItems = prevOne + listOf(currentSimple to "") + nextOne
                TopThumbnailStrip(
                    items = stripItems,
                    currentIndex = prevOne.size,
                    horizontalBias = stripBiasStep / 10f,
                    onSelect = { selected ->
                        val curIdx = prevOne.size
                        val clickedIdx = stripItems.indexOfFirst { it.first.path == selected.path }
                        if (clickedIdx >= 0 && clickedIdx != curIdx) {
                            changePhoto(if (clickedIdx > curIdx) 1 else -1)
                        }
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }

        if (isVoiceListening) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 72.dp),
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.7f))
            ) {
                Text(
                    text = "듣고 있어요... (\"어디\", \"언제\", \"이전\", \"다음\")",
                    color = Color(0xFFFFD700),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        if (showUI) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxHeight().weight(1f).clickable { changePhoto(-1) })
                Spacer(Modifier.weight(3f)); Box(Modifier.fillMaxHeight().weight(1f).clickable { changePhoto(1) })
            }
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.5f)).clickable {}.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { isPaused = !isPaused }) { Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, tint = Color.White) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        if (wakeWordManager.hasOfflineModel) {
                            isVoiceListening = !isVoiceListening
                            if (isVoiceListening) wakeWordManager.startCommandMode()
                        } else {
                            if (isVoiceListening) voiceAssistant.stopListening() else voiceAssistant.startListening()
                        }
                    }) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = "음성 명령",
                            tint = if (isVoiceListening) Color(0xFFFFD700) else Color.White
                        )
                    }
                    IconButton(onClick = onToggleMute) {
                        Icon(if (settings.isVideoMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, contentDescription = "음소거 토글", tint = Color.White)
                    }
                    if (isIndexing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("${photoPool.size}장", color = Color.White)
                    Spacer(Modifier.width(16.dp))
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, null, tint = Color.White) }
                }
            }
            if (isCurrentVideo) {
                val durMs = (activeVideoView?.duration ?: 0).coerceAtLeast(1)
                val posMs = (slideProgress * durMs).toInt().coerceIn(0, durMs)
                val fmtTime: (Int) -> String = { ms -> val s = ms / 1000; "%d:%02d".format(s / 60, s % 60) }
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp).fillMaxWidth(),
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime(posMs), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = posMs.toFloat(),
                            onValueChange = { newVal ->
                                activeVideoView?.seekTo(newVal.toInt())
                                slideProgress = (newVal / durMs.toFloat()).coerceIn(0f, 1f)
                            },
                            valueRange = 0f..durMs.toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            colors = SliderDefaults.colors(thumbColor = Color(0xFFFFD700), activeTrackColor = Color(0xFFFFD700))
                        )
                        Text(fmtTime(durMs), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun getTransitionSpec(t: TransitionType): ContentTransform {
    val d = 1500
    return when (t) {
        TransitionType.FADE -> fadeIn(tween(d)) togetherWith fadeOut(tween(d))
        TransitionType.SCALE -> scaleIn(tween(d), 0.8f) + fadeIn() togetherWith scaleOut(tween(d), 1.2f) + fadeOut()
        TransitionType.SLIDE_VERTICAL -> slideInVertically(tween(d), { it }) + fadeIn() togetherWith slideOutVertically(tween(d), { -it }) + fadeOut()
        TransitionType.SLIDE_HORIZONTAL -> slideInHorizontally(tween(d), { it }) + fadeIn() togetherWith slideOutHorizontally(tween(d), { -it }) + fadeOut()
    }
}
