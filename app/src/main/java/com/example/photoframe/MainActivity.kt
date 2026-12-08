package com.example.photoframe

import android.Manifest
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
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import coil.compose.AsyncImage
import coil.disk.DiskCache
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

class PhotoDbHelper(context: Context) : SQLiteOpenHelper(context, "photos.db", null, 5) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE photos (path TEXT PRIMARY KEY, width INTEGER, height INTEGER, last_modified INTEGER, exif_date INTEGER, lat REAL, lng REAL, overlay_x REAL DEFAULT -1, overlay_y REAL DEFAULT -1)")
        createIndexes(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) db.execSQL("ALTER TABLE photos ADD COLUMN exif_date INTEGER DEFAULT 0")
        if (oldV < 3) { db.execSQL("ALTER TABLE photos ADD COLUMN lat REAL DEFAULT 0.0"); db.execSQL("ALTER TABLE photos ADD COLUMN lng REAL DEFAULT 0.0") }
        if (oldV < 4) createIndexes(db)
        if (oldV < 5) { db.execSQL("ALTER TABLE photos ADD COLUMN overlay_x REAL DEFAULT -1"); db.execSQL("ALTER TABLE photos ADD COLUMN overlay_y REAL DEFAULT -1") }
    }
    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_date ON photos(exif_date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_location ON photos(lat, lng)")
    }
}

data class WeatherInfo(val temp: Double = 0.0, val condition: String = "", val pm10: Int = 0, val pm25: Int = 0)

data class SimplePhoto(val path: String, val width: Int, val height: Int, val exifDate: Long, val lat: Double, val lng: Double, val ox: Float, val oy: Float)
enum class TransitionType { FADE, SLIDE_HORIZONTAL, SLIDE_VERTICAL, SCALE }
enum class OverlayPosition { AUTO, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT }

data class PhotoMetadata(
    val fileName: String, val date: String? = null, val time: String? = null,
    val location: String? = null, val ageInfo: String? = null,
    val isFetchingLocation: Boolean = false, val latitude: Double? = null, val longitude: Double? = null,
    val rawExifDate: Long = 0L, val city: String? = null,
    val detectedAlignment: Alignment = Alignment.BottomStart,
    val themeColor: Color = Color.Black.copy(alpha = 0.6f),
    val textColor: Color = Color.White,
    val manualOffset: Offset = Offset(-1f, -1f)
)

data class AppSettings(val isShuffle: Boolean = true, val durationSeconds: Int = 10, val isHighlightMode: Boolean = false, val overlayPos: OverlayPosition = OverlayPosition.AUTO, val isAutoNightMode: Boolean = true, val isLargeOverlay: Boolean = true, val isPresenceDetectionMode: Boolean = false, val isAutoStartEnabled: Boolean = false)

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

    val customImageLoader by lazy {
        ImageLoader.Builder(this).memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
            .diskCache { DiskCache.Builder().directory(this.cacheDir.resolve("image_cache")).maxSizeBytes(512L * 1024 * 1024).build() }.build()
    }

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
                try { weatherInfo = fetchWeather() } catch (e: Exception) { Log.e("PhotoFrame", "Weather error", e) }
                delay(TimeUnit.MINUTES.toMillis(30))
            }
        }

        setContent {
            CompositionLocalProvider(coil.compose.LocalImageLoader provides customImageLoader) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    LaunchedEffect(Unit) { while (true) { isSleepTime = checkIsSleepTime(); updateSystemKeepScreenOn(); delay(60000L) } }
                    val initialSettings = remember { AppSettings(
                        prefs.getBoolean("is_shuffle", true),
                        prefs.getInt("duration_seconds", 10),
                        prefs.getBoolean("is_highlight", false),
                        OverlayPosition.valueOf(prefs.getString("overlay_pos", "AUTO") ?: "AUTO"),
                        prefs.getBoolean("is_auto_night", true),
                        prefs.getBoolean("is_large_overlay", true),
                        prefs.getBoolean("is_presence_mode", false),
                        prefs.getBoolean("is_auto_start", false)
                    ) }
                    LaunchedEffect(initialSettings.isPresenceDetectionMode) { if (initialSettings.isPresenceDetectionMode) startPresenceDetection(this@MainActivity) }
                    LaunchedEffect(initialSettings.isAutoStartEnabled) { if (initialSettings.isAutoStartEnabled) AutoStartService.start(this@MainActivity) }
                    PhotoFrameScreen(initialSettings, JAE_HYUN_BIRTH_CAL, ::saveSettings, customImageLoader, isSleepTime, isCharging, isFlat, currentLux, weatherInfo, isPersonPresent)
                }
            }
        }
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

    private val weatherClient by lazy { OkHttpClient() }

    private suspend fun fetchWeather(): WeatherInfo = withContext(Dispatchers.IO) {
        val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=37.5665&longitude=126.9780&current_weather=true"
        val airUrl = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=37.5665&longitude=126.9780&current=pm10,pm2_5"
        
        val wRes = weatherClient.newCall(Request.Builder().url(weatherUrl).build()).execute().use { it.body?.string() }
        val aRes = weatherClient.newCall(Request.Builder().url(airUrl).build()).execute().use { it.body?.string() }
        
        val wJson = JSONObject(wRes ?: "{}")
        val aJson = JSONObject(aRes ?: "{}")
        val current = wJson.optJSONObject("current_weather")
        val air = aJson.optJSONObject("current")
        
        WeatherInfo(
            temp = current?.optDouble("temperature") ?: 0.0,
            condition = getWeatherCondition(current?.optInt("weathercode") ?: 0),
            pm10 = air?.optInt("pm10") ?: 0,
            pm25 = air?.optInt("pm2_5") ?: 0
        )
    }

    private fun getWeatherCondition(code: Int): String = when(code) {
        0 -> "맑음"; in 1..3 -> "구름조금"; in 45..48 -> "안개"; in 51..67 -> "비"; in 71..77 -> "눈"; in 80..82 -> "소나기"; else -> "흐림"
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
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.also { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)?.also { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    override fun onPause() { super.onPause(); AutoStartService.isMainActivityForeground = false; sensorManager?.unregisterListener(this) }
    override fun onDestroy() { super.onDestroy(); unregisterReceiver(powerReceiver) }
    override fun onSensorChanged(event: SensorEvent?) { 
        when (event?.sensor?.type) {
            Sensor.TYPE_ACCELEROMETER -> { isFlat = abs(event.values[2]) > 9.0 && abs(event.values[0]) < 2.0 && abs(event.values[1]) < 2.0; updateSystemKeepScreenOn() }
            Sensor.TYPE_LIGHT -> { currentLux = event.values[0] }
        }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.READ_MEDIA_IMAGES) else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        add(Manifest.permission.CAMERA)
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
            if (isStandby) StandbyScreen(isSleepTime, !isCharging, isFlat, isAutoNightActive, isPresenceStandby)
            else {
                PhotoSlideshow(settings, birthCal, { isSettingsOpen = true }, resetTrigger, imageLoader, weather)
                if (isSettingsOpen) SettingsDialog(settings, { settings = it; onSaveSettings(it) }, { isSettingsOpen = false }, { resetTrigger++ })
            }
        } else Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("권한 필요 (저장공간, 카메라)", color = Color.White) }
    }
}

@Composable
fun StandbyScreen(isSleep: Boolean, isNotCharging: Boolean, isFlat: Boolean, isDark: Boolean, isNoPerson: Boolean) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val icon = when {
                isSleep -> Icons.Default.NightsStay
                isDark -> Icons.Default.Brightness4
                isNoPerson -> Icons.Default.PersonOff
                isNotCharging -> Icons.Default.BatteryAlert
                else -> Icons.Default.StayCurrentPortrait
            }
            Icon(icon, null, tint = Color.Gray.copy(alpha = 0.5f), modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            val statusText = when {
                isSleep -> "취침 모드"
                isDark -> "야간 모드 (주변 어두움)"
                isNoPerson -> "에너지 절약 모드 (사람 없음)"
                isNotCharging -> "충전기 연결 필요"
                else -> "보관 모드 (바닥)"
            }
            Text(statusText, color = Color.Gray.copy(alpha = 0.5f), fontSize = 20.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotoSlideshow(settings: AppSettings, birthCal: Calendar, onOpenSettings: () -> Unit, resetTrigger: Int, imageLoader: ImageLoader, weather: WeatherInfo?) {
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
    var isLongPressing by remember { mutableStateOf(false) }
    val effectivePaused = isPaused || isLongPressing
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { z, o, _ -> if (effectivePaused) { scale *= z; offset += o } }
    val relatedEffectScale by animateFloatAsState(targetValue = if (isRelatedModeActive) 1.05f else 1.0f, animationSpec = tween(1000))
    val animScale = remember { Animatable(1f) }; val animTranslationX = remember { Animatable(0f) }; val animTranslationY = remember { Animatable(0f) }; val animRotation = remember { Animatable(0f) }

    val faceDetector = remember { FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build()) }
    val objectDetector = remember { ObjectDetection.getClient(ObjectDetectorOptions.Builder().setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE).enableMultipleObjects().build()) }
    var lastCornerIndex by remember { mutableStateOf(0) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit, resetTrigger) {
        isIndexing = true
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            if (resetTrigger > 0) db.delete("photos", null, null)
            val initialList = mutableListOf<SimplePhoto>()
            db.rawQuery("SELECT path, width, height, exif_date, lat, lng, overlay_x, overlay_y FROM photos", null).use { c -> while (c.moveToNext()) initialList.add(SimplePhoto(c.getString(0), c.getInt(1), c.getInt(2), c.getLong(3), c.getDouble(4), c.getDouble(5), c.getFloat(6), c.getFloat(7))) }
            withContext(Dispatchers.Main) { photoPool = initialList }
            val photoDir = File(Environment.getExternalStorageDirectory(), "Media/Photoframe")
            if (!photoDir.exists()) photoDir.mkdirs()
            if (photoDir.exists()) {
                val files = mutableListOf<File>()
                fun scanRecursive(dir: File) {
                    dir.listFiles()?.forEach { f ->
                        if (f.isDirectory) scanRecursive(f)
                        else if (f.isFile && f.extension.lowercase() in listOf("jpg", "jpeg", "png")) files.add(f)
                    }
                }
                scanRecursive(photoDir)
                files.forEach { file ->
                    val c = db.rawQuery("SELECT last_modified FROM photos WHERE path = ?", arrayOf(file.absolutePath))
                    if (!c.moveToFirst() || c.getLong(0) != file.lastModified()) {
                        val exif = ExifInterface(file.absolutePath); val (w, h) = getImageDimensions(file); val exifD = getExifDate(file); val ll = FloatArray(2); exif.getLatLong(ll)
                        db.insertWithOnConflict("photos", null, ContentValues().apply { put("path", file.absolutePath); put("width", w); put("height", h); put("last_modified", file.lastModified()); put("exif_date", exifD); put("lat", ll[0].toDouble()); put("lng", ll[1].toDouble()) }, SQLiteDatabase.CONFLICT_REPLACE)
                    }
                    c.close()
                }
                val finalList = mutableListOf<SimplePhoto>()
                db.rawQuery("SELECT path, width, height, exif_date, lat, lng, overlay_x, overlay_y FROM photos", null).use { c -> while (c.moveToNext()) finalList.add(SimplePhoto(c.getString(0), c.getInt(1), c.getInt(2), c.getLong(3), c.getDouble(4), c.getDouble(5), c.getFloat(6), c.getFloat(7))) }
                withContext(Dispatchers.Main) { photoPool = finalList }
            }
        }
        isIndexing = false
    }

    val saveOverlayPosition: (String, Offset) -> Unit = { path, off ->
        scope.launch(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.execSQL("UPDATE photos SET overlay_x = ?, overlay_y = ? WHERE path = ?", arrayOf(off.x, off.y, path))
            withContext(Dispatchers.Main) {
                photoPool = photoPool.map { if (it.path == path) it.copy(ox = off.x, oy = off.y) else it }
            }
        }
    }

    val changePhoto = {
        var base = if (isRelatedModeActive) photoPool.filter { it.path in relatedPhotoPaths } else photoPool
        if (isHighlightModeActive && !isRelatedModeActive) {
            val today = Calendar.getInstance()
            base = base.filter { p -> val pCal = Calendar.getInstance().apply { timeInMillis = p.exifDate }; pCal.get(Calendar.MONTH) == today.get(Calendar.MONTH) && pCal.get(Calendar.DAY_OF_MONTH) == today.get(Calendar.DAY_OF_MONTH) }
        }
        val filtered = base.filter { if (isLandscape) it.width >= it.height else it.height > it.width }.sortedBy { it.path }
        if (filtered.isNotEmpty()) {
            currentPoolIndex = if (settings.isShuffle) filtered.indices.random() else (currentPoolIndex + 1) % filtered.size
            currentPhotoFile = File(filtered[currentPoolIndex].path); transitionType = TransitionType.values().random(); slideProgress = 0f
            scale = 1f; offset = Offset.Zero
            if (filtered.size > 1) { val nIdx = (currentPoolIndex + 1) % filtered.size; imageLoader.enqueue(ImageRequest.Builder(context).data(File(filtered[nIdx].path)).size(2000).build()) }
            
            val edges = listOf(Alignment.BottomCenter, Alignment.TopCenter, Alignment.CenterStart, Alignment.CenterEnd)
            progressAlignment = edges.random()
            isProgressVertical = progressAlignment == Alignment.CenterStart || progressAlignment == Alignment.CenterEnd
            progressOffset = Offset((-15..15).random().toFloat(), (-15..15).random().toFloat())
        }
    }

    LaunchedEffect(currentPhotoFile) { 
        currentPhotoFile?.let { f -> 
            val res = withContext(Dispatchers.IO) {
                val baseMeta = extractEnhancedMetadata(context, f, birthCal)
                val photoInPool = photoPool.find { it.path == f.absolutePath }
                val savedOffset = if (photoInPool != null && photoInPool.ox != -1f) Offset(photoInPool.ox, photoInPool.oy) else Offset(-1f, -1f)
                var align = Alignment.BottomStart; var tColor = Color.Black.copy(alpha = 0.6f); var txtColor = Color.White
                try {
                    val req = ImageRequest.Builder(context).data(f).size(500).build()
                    val r = imageLoader.execute(req)
                    if (r is SuccessResult) {
                        val bmp = r.drawable.toBitmap()
                        val inputImage = InputImage.fromBitmap(bmp, 0)
                        val faces = faceDetector.process(inputImage).await()
                        val objects = objectDetector.process(inputImage).await()
                        val rects = faces.map { it.boundingBox } + objects.map { it.boundingBox }
                        align = selectSmartCorner(bmp, rects, lastCornerIndex)
                        lastCornerIndex = (lastCornerIndex + 1) % 4
                        val palette = Palette.from(bmp).generate()
                        val dominant = palette.getVibrantColor(AndroidColor.BLACK)
                        tColor = Color(dominant).copy(alpha = 0.7f)
                        txtColor = if (AndroidColor.red(dominant) * 0.299 + AndroidColor.green(dominant) * 0.587 + AndroidColor.blue(dominant) * 0.114 > 150) Color.Black else Color.White
                    }
                } catch(e:Exception) { }
                baseMeta.copy(detectedAlignment = align, themeColor = tColor, textColor = txtColor, manualOffset = savedOffset)
            }
            metadata = res
            scope.launch {
                animScale.snapTo(1f); animTranslationX.snapTo(0f); animTranslationY.snapTo(0f); animRotation.snapTo(0f)
                when ((0..3).random()) {
                    0 -> { launch { animScale.animateTo(1.15f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animTranslationX.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                    1 -> { animScale.snapTo(1.15f); launch { animScale.animateTo(1f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animRotation.animateTo(5f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                    2 -> { animScale.snapTo(1.1f); animTranslationX.snapTo(-50f); launch { animTranslationX.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                    3 -> { animScale.snapTo(1.1f); animTranslationY.snapTo(-50f); launch { animTranslationY.animateTo(50f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) }; launch { animRotation.animateTo(-3f, tween(settings.durationSeconds * 1000, easing = LinearEasing)) } }
                }
            }
        } 
    }
    LaunchedEffect(photoPool, isLandscape, isRelatedModeActive, settings.isHighlightMode) { if (currentPhotoFile == null && photoPool.isNotEmpty()) changePhoto() }
    LaunchedEffect(effectivePaused, settings, isLandscape) { if (!effectivePaused) { val steps = 100; val stepD = (settings.durationSeconds * 1000L) / steps; while (true) { if (slideProgress >= 1f) { slideProgress = 0f; changePhoto() }; delay(stepD); slideProgress += 1f / steps } } }
    LaunchedEffect(showUI) { if (showUI) { delay(3000L); showUI = false } }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onPress = { val pTime = System.currentTimeMillis(); isLongPressing = true; try { awaitRelease() } finally { isLongPressing = false
                        if (System.currentTimeMillis() - pTime > 500 && scale == 1f) { showMemoryDialog = true } } },
                onTap = { showUI = !showUI }
            )
        }.transformable(state = transformState)) {
            AnimatedContent(targetState = currentPhotoFile, transitionSpec = { getTransitionSpec(transitionType) }, label = "PhotoTransition", modifier = Modifier.scale(relatedEffectScale)) { file ->
                Box(Modifier.fillMaxSize()) {
                    if (file != null) {
                        AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(file).memoryCacheKey(file.absolutePath).build(), contentDescription = null,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                if (isLongPressing || scale > 1f) { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                                else { scaleX = animScale.value; scaleY = animScale.value; translationX = animTranslationX.value; translationY = animTranslationY.value; rotationZ = animRotation.value }
                            }, contentScale = ContentScale.Fit)
                    }
                }
            }
        }
        
        if (showMemoryDialog) {
            MemoryTripDialog(
                isHighlightActive = isHighlightModeActive,
                isRelatedActive = isRelatedModeActive,
                onHighlight = { if (isHighlightModeActive) highlightModeEndTime = 0 else highlightModeEndTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(2); showMemoryDialog = false; changePhoto() },
                onRelated = { if (isRelatedModeActive) relatedModeEndTime = 0 else {
                    val f = currentPhotoFile; val m = metadata
                    if (f != null && m != null) { val rel = photoPool.filter { p -> (File(p.path).parent == f.parent) || (m.rawExifDate > 0 && p.exifDate > 0 && abs(p.exifDate - m.rawExifDate) <= TimeUnit.DAYS.toMillis(30)) || (m.city != null && p.lat != 0.0 && calculateDistance(m.latitude ?: 0.0, m.longitude ?: 0.0, p.lat, p.lng) < 50000) }.map { it.path }.toSet()
                        if (rel.isNotEmpty()) { relatedPhotoPaths = rel; relatedModeEndTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(2) } }
                }; showMemoryDialog = false; changePhoto() },
                onClose = { showMemoryDialog = false }
            )
        }

        metadata?.let { meta ->
            PhotoInfoOverlay(
                meta = meta,
                weather = weather,
                isLarge = settings.isLargeOverlay,
                overlayPos = settings.overlayPos,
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
        
        val progressModifier = if (isProgressVertical) {
            Modifier.fillMaxHeight().width(4.dp).align(progressAlignment).padding(vertical = 40.dp)
        } else {
            Modifier.fillMaxWidth().height(4.dp).align(progressAlignment).padding(horizontal = 40.dp)
        }
        LinearProgressIndicator(progress = slideProgress, modifier = progressModifier.systemBarsPadding().offset(progressOffset.x.dp, progressOffset.y.dp), color = Color.White.copy(alpha = 0.5f), trackColor = Color.Transparent)

        if (showUI) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxHeight().weight(1f).clickable { val f = photoPool.filter { if (isLandscape) it.width >= it.height else it.height > it.width }.sortedBy { it.path }; if (f.isNotEmpty()) { currentPoolIndex = if (currentPoolIndex <= 0) f.size - 1 else currentPoolIndex - 1; currentPhotoFile = File(f[currentPoolIndex].path); transitionType = TransitionType.FADE; slideProgress = 0f } })
                Spacer(Modifier.weight(3f)); Box(Modifier.fillMaxHeight().weight(1f).clickable { changePhoto() })
            }
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.5f)).clickable {}.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { isPaused = !isPaused }) { Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, tint = Color.White) }
                Row(verticalAlignment = Alignment.CenterVertically) { if (isIndexing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White); Spacer(Modifier.width(8.dp)); Text("${photoPool.size}장", color = Color.White); Spacer(Modifier.width(16.dp)); IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, null, tint = Color.White) } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(s: AppSettings, onC: (AppSettings) -> Unit, onClose: () -> Unit, onR: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Surface(Modifier.width(450.dp).clickable(enabled = false) {}, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("액자 설정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isShuffle, { onC(s.copy(isShuffle = it)) }); Text("랜덤 재생") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isHighlightMode, { onC(s.copy(isHighlightMode = it)) }); Text("과거 오늘 사진만 보기") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isAutoNightMode, { onC(s.copy(isAutoNightMode = it)) }); Text("지능형 야간 모드 (조도 센서)") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isLargeOverlay, { onC(s.copy(isLargeOverlay = it)) }); Text("정보창 크게 보기 (크게 보기 모드)") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isPresenceDetectionMode, { onC(s.copy(isPresenceDetectionMode = it)) }); Text("스마트 에너지 절약 (사람 감지 시에만 켬)") }
                val context = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(s.isAutoStartEnabled, { enabled ->
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                        }
                        onC(s.copy(isAutoStartEnabled = enabled))
                    })
                    Text("조건 만족 시 자동 실행 (충전·거치 시)")
                }
                Spacer(Modifier.height(16.dp)); Text("정보창 위치 (Smart Placement)")
                Row(Modifier.selectableGroup()) {
                    listOf(OverlayPosition.AUTO, OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_RIGHT).forEach { pos ->
                        Row(Modifier.weight(1f).selectable(selected = s.overlayPos == pos, onClick = { onC(s.copy(overlayPos = pos)) }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = s.overlayPos == pos, onClick = null); Text(pos.name.replace("_", " ").lowercase(), fontSize = 12.sp) }
                    }
                }
                Spacer(Modifier.height(16.dp)); Text("노출 시간")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(3, 10, 20).forEach { t -> FilterChip(selected = s.durationSeconds == t, onClick = { onC(s.copy(durationSeconds = t)) }, label = { Text("${t}초") }) } }
                Spacer(Modifier.height(24.dp)); Button(onClick = { onR(); onClose() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("DB 초기화") }
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("닫기") }
            }
        }
    }
}

@Composable
fun PhotoInfoOverlay(meta: PhotoMetadata, weather: WeatherInfo?, isLarge: Boolean, overlayPos: OverlayPosition, onLocationClick: () -> Unit, onDragFinished: (Offset) -> Unit) {
    val scale = if (isLarge) 1.5f else 1.0f
    var dragOffset by remember(meta.fileName) { mutableStateOf(if (meta.manualOffset.x != -1f) meta.manualOffset else Offset.Zero) }
    val resolvedAlignment = when {
        meta.manualOffset.x != -1f -> Alignment.TopStart
        overlayPos == OverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
        overlayPos == OverlayPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        overlayPos == OverlayPosition.TOP_LEFT -> Alignment.TopStart
        overlayPos == OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
        else -> meta.detectedAlignment
    }
    Box(Modifier.fillMaxSize().systemBarsPadding().padding((32 * scale).toInt().dp)) {
        Surface(
            modifier = Modifier
                .align(resolvedAlignment)
                .offset { IntOffset(dragOffset.x.toInt(), dragOffset.y.toInt()) }
                .pointerInput(meta.fileName) {
                    detectDragGestures(onDragEnd = { onDragFinished(dragOffset) }, onDrag = { change, dragAmount -> change.consume(); dragOffset += dragAmount })
                }
                .animateContentSize()
                .clickable { if (meta.latitude != null) onLocationClick() },
            color = meta.themeColor, shape = RoundedCornerShape((12 * scale).toInt().dp)
        ) {
            Column(Modifier.padding((16 * scale).toInt().dp).width(IntrinsicSize.Max)) {
                meta.ageInfo?.let { Text(it, color = Color(0xFFFFEB3B), fontSize = (24 * scale).sp, fontWeight = FontWeight.Bold, softWrap = false) }
                Text(meta.fileName, color = meta.textColor.copy(alpha = 0.6f), fontSize = (12 * scale).sp, softWrap = false)
                Text("${meta.date} ${meta.time}", color = meta.textColor, fontSize = (16 * scale).sp, softWrap = false)
                meta.location?.let { Text(it, color = meta.textColor.copy(alpha = 0.9f), fontSize = (14 * scale).sp, maxLines = 1) }
                weather?.let {
                    Divider(Modifier.padding(vertical = (8 * scale).toInt().dp), color = meta.textColor.copy(alpha = 0.2f))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.WbSunny, null, tint = Color(0xFFFFEB3B), modifier = Modifier.size((16 * scale).toInt().dp))
                        Spacer(Modifier.width((4 * scale).toInt().dp))
                        Text("${it.temp}°C ${it.condition}", color = meta.textColor, fontSize = (14 * scale).sp, maxLines = 1, softWrap = false)
                        Spacer(Modifier.width((12 * scale).toInt().dp))
                        val dustColor = when { it.pm10 > 80 -> Color.Red; it.pm10 > 30 -> Color(0xFFFFC107); else -> Color.Green }
                        Text("미세 ${it.pm10}", color = dustColor, fontSize = (12 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun MapDialog(lat: Double, lng: Double, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.fillMaxSize(0.9f), shape = RoundedCornerShape(16.dp), color = Color.White) {
                AndroidView(factory = { context ->
                    WebView(context).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        loadUrl("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
                    }
                }, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

private fun selectSmartCorner(bmp: Bitmap, subjectRects: List<Rect>, lastIdx: Int): Alignment {
    val w = bmp.width
    val h = bmp.height
    val cw = (w * 0.35f).toInt().coerceAtLeast(1)
    val ch = (h * 0.25f).toInt().coerceAtLeast(1)
    val corners = listOf(Alignment.BottomStart, Alignment.BottomEnd, Alignment.TopStart, Alignment.TopEnd)
    val cornerRects = listOf(
        Rect(0, h - ch, cw, h),
        Rect(w - cw, h - ch, w, h),
        Rect(0, 0, cw, ch),
        Rect(w - cw, 0, w, ch)
    )
    val candidates = (0..3).map { idx ->
        val rect = cornerRects[idx]
        val hasSubject = subjectRects.any { Rect.intersects(it, rect) }
        val luminance = calculateRegionLuminance(bmp, rect)
        Triple(idx, hasSubject, luminance)
    }
    val nonOverlapping = candidates.filter { !it.second }
    val pool = nonOverlapping.ifEmpty { candidates }
    val best = pool.minWithOrNull(compareBy<Triple<Int, Boolean, Double>> { it.third }.thenBy { it.first == lastIdx })
    return corners[best?.first ?: ((lastIdx + 1) % 4)]
}

private fun calculateRegionLuminance(bmp: Bitmap, rect: Rect): Double {
    val startX = rect.left.coerceIn(0, bmp.width - 1)
    val endX = rect.right.coerceIn(startX + 1, bmp.width)
    val startY = rect.top.coerceIn(0, bmp.height - 1)
    val endY = rect.bottom.coerceIn(startY + 1, bmp.height)
    val step = 6
    var totalLum = 0.0
    var count = 0
    for (y in startY until endY step step) {
        for (x in startX until endX step step) {
            val pixel = bmp.getPixel(x, y)
            totalLum += 0.299 * AndroidColor.red(pixel) + 0.587 * AndroidColor.green(pixel) + 0.114 * AndroidColor.blue(pixel)
            count++
        }
    }
    return if (count > 0) totalLum / count else 255.0
}

private fun getLatLong(file: File): Pair<Double, Double> {
    val exif = ExifInterface(file.absolutePath); val ll = FloatArray(2); return if (exif.getLatLong(ll)) Pair(ll[0].toDouble(), ll[1].toDouble()) else Pair(0.0, 0.0)
}
private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371e3; val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2); val da = Math.sin(Math.toRadians(lat2 - lat1) / 2).let { it * it } + Math.cos(p1) * Math.cos(p2) * Math.sin(Math.toRadians(lon2 - lon1) / 2).let { it * it }; return r * 2 * Math.atan2(Math.sqrt(da), Math.sqrt(1 - da))
}
private fun resolveBestDate(f: File): Long {
    try {
        val exif = ExifInterface(f.absolutePath); val dStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        if (dStr != null) return SimpleDateFormat("yyyy:MM:dd HH:mm:ss").parse(dStr)?.time ?: f.lastModified()
        val name = f.name
        val patterns = listOf(Regex("(\\d{4})(\\d{2})(\\d{2})"), Regex("(\\d{4})-(\\d{2})-(\\d{2})"), Regex("(\\d{4})\\.(\\d{2})\\.(\\d{2})"))
        for (p in patterns) { p.find(name)?.let { val y = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt() - 1; val d = it.groupValues[3].toInt(); return Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }.timeInMillis } }
    } catch(e:Exception) {}
    return f.lastModified()
}
private fun getExifDate(file: File): Long = resolveBestDate(file)
private fun getImageDimensions(f: File): Pair<Int, Int> {
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.absolutePath, o); return if (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).let { it == 6 || it == 8 }) Pair(o.outHeight, o.outWidth) else Pair(o.outWidth, o.outHeight)
}
private fun extractEnhancedMetadata(context: Context, f: File, b: Calendar): PhotoMetadata {
    val rD = resolveBestDate(f); val d = Date(rD); val fD = SimpleDateFormat("yyyy/MM/dd").format(d); val fT = SimpleDateFormat("HH:mm").format(d)
    val pC = Calendar.getInstance().apply { time = d }; val pY = pC.get(Calendar.YEAR)
    val age = when { pC.before(b) -> null; pY >= 2021 -> "재현 ${pY - 2017 + 1}살"; pY >= 2018 -> "재현 ${((pY - 2017) * 12) + (pC.get(Calendar.MONTH) - b.get(Calendar.MONTH))}개월"; else -> "재현 D+${TimeUnit.MILLISECONDS.toDays(pC.timeInMillis - b.timeInMillis) + 1}" }
    var city: String? = null; var lat: Double? = null; var lng: Double? = null; var loc: String? = "위치정보 없음"
    val exif = ExifInterface(f.absolutePath); val ll = FloatArray(2); if (exif.getLatLong(ll)) { lat = ll[0].toDouble(); lng = ll[1].toDouble(); loc = "위치 확인중..."
        if (Geocoder.isPresent()) { try { val addr = Geocoder(context, Locale.KOREA).getFromLocation(lat, lng, 1); if (!addr.isNullOrEmpty()) { val a = addr[0]; city = a.locality ?: a.adminArea; loc = listOfNotNull(a.countryName, city, a.subLocality, a.thoroughfare).joinToString("/") } } catch(e:Exception) {} } }
    return PhotoMetadata(f.name, fD, fT, loc, age, false, lat, lng, rD, city)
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

@Composable
fun MemoryTripDialog(isHighlightActive: Boolean, isRelatedActive: Boolean, onHighlight: () -> Unit, onRelated: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(320.dp)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFFFFD700), modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(16.dp)); Text("추억 여행을 떠날까요?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp)); Text("원하는 모드를 선택해 주세요.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray); Spacer(Modifier.height(24.dp))
                Button(onClick = onHighlight, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = if (isHighlightActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)) { Text(if (isHighlightActive) "오늘의 추억 모드 끄기" else "오늘의 추억 보기 (매년 오늘)") }
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRelated, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = if (isRelatedActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)) { Text(if (isRelatedActive) "관련된 추억 모드 끄기" else "관련된 추억 보기 (비슷한 시기/장소)") }
                Spacer(Modifier.height(12.dp)); TextButton(onClick = onClose) { Text("취소") }
            }
        }
    }
}

@Composable
fun MemoryBadge(isHighlight: Boolean, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = Color(0xFFFFD700).copy(alpha = 0.8f), shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = if (isHighlight) Icons.Default.EventNote else Icons.Default.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp)); Text(text = if (isHighlight) "오늘의 추억 여행 중" else "관련된 추억 여행 중", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}
