package com.example.photoframe

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.location.Geocoder
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.exifinterface.media.ExifInterface
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class PhotoDbHelper(context: Context) : SQLiteOpenHelper(context, "photos.db", null, 6) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE photos (path TEXT PRIMARY KEY, width INTEGER, height INTEGER, last_modified INTEGER, exif_date INTEGER, lat REAL, lng REAL, overlay_x REAL DEFAULT -1, overlay_y REAL DEFAULT -1, is_video INTEGER DEFAULT 0)")
        createIndexes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) db.execSQL("ALTER TABLE photos ADD COLUMN exif_date INTEGER DEFAULT 0")
        if (oldV < 3) {
            db.execSQL("ALTER TABLE photos ADD COLUMN lat REAL DEFAULT 0.0")
            db.execSQL("ALTER TABLE photos ADD COLUMN lng REAL DEFAULT 0.0")
        }
        if (oldV < 4) createIndexes(db)
        if (oldV < 5) {
            db.execSQL("ALTER TABLE photos ADD COLUMN overlay_x REAL DEFAULT -1")
            db.execSQL("ALTER TABLE photos ADD COLUMN overlay_y REAL DEFAULT -1")
        }
        if (oldV < 6) {
            db.execSQL("ALTER TABLE photos ADD COLUMN is_video INTEGER DEFAULT 0")
        }
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_date ON photos(exif_date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_location ON photos(lat, lng)")
    }
}

data class WeatherInfo(val temp: Double = 0.0, val condition: String = "", val pm10: Int = 0, val pm25: Int = 0)

data class SimplePhoto(
    val path: String,
    val width: Int,
    val height: Int,
    val exifDate: Long,
    val lat: Double,
    val lng: Double,
    val ox: Float,
    val oy: Float,
    val isVideo: Boolean = false
)

enum class TransitionType { FADE, SLIDE_HORIZONTAL, SLIDE_VERTICAL, SCALE }
enum class OverlayPosition { AUTO, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT }

data class PhotoMetadata(
    val fileName: String,
    val date: String? = null,
    val time: String? = null,
    val location: String? = null,
    val ageInfo: String? = null,
    val isFetchingLocation: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val rawExifDate: Long = 0L,
    val city: String? = null,
    val detectedAlignment: Alignment = Alignment.BottomStart,
    val themeColor: Color = Color.Black.copy(alpha = 0.6f),
    val textColor: Color = Color.White,
    val manualOffset: Offset = Offset(-1f, -1f)
)

data class AppSettings(
    val isShuffle: Boolean = true,
    val durationSeconds: Int = 10,
    val isHighlightMode: Boolean = false,
    val overlayPos: OverlayPosition = OverlayPosition.AUTO,
    val isAutoNightMode: Boolean = true,
    val isLargeOverlay: Boolean = true,
    val isPresenceDetectionMode: Boolean = false,
    val isAutoStartEnabled: Boolean = false,
    val isVideoMuted: Boolean = true,
    val scanFolder: String = "Media/Photoframe",
    val isShowThumbnailStrip: Boolean = true,
    val isWakeWordEnabled: Boolean = false
)

object WeatherService {
    private val client by lazy { OkHttpClient() }

    fun fetchWeather(lat: Double = 37.5665, lng: Double = 126.9780): WeatherInfo {
        val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng&current_weather=true"
        val airUrl = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lng&current=pm10,pm2_5"

        val wRes = client.newCall(Request.Builder().url(weatherUrl).build()).execute().use { it.body?.string() }
        val aRes = client.newCall(Request.Builder().url(airUrl).build()).execute().use { it.body?.string() }

        val wJson = JSONObject(wRes ?: "{}")
        val aJson = JSONObject(aRes ?: "{}")
        val current = wJson.optJSONObject("current_weather")
        val air = aJson.optJSONObject("current")

        return WeatherInfo(
            temp = current?.optDouble("temperature") ?: 0.0,
            condition = getWeatherCondition(current?.optInt("weathercode") ?: 0),
            pm10 = air?.optInt("pm10") ?: 0,
            pm25 = air?.optInt("pm2_5") ?: 0
        )
    }

    private fun getWeatherCondition(code: Int): String = when (code) {
        0 -> "맑음"
        in 1..3 -> "구름조금"
        in 45..48 -> "안개"
        in 51..67 -> "비"
        in 71..77 -> "눈"
        in 80..82 -> "소나기"
        else -> "흐림"
    }
}

object PhotoRepository {
    fun loadCachedPhotos(dbHelper: PhotoDbHelper): List<SimplePhoto> {
        val list = mutableListOf<SimplePhoto>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT path, width, height, exif_date, lat, lng, overlay_x, overlay_y, is_video FROM photos",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SimplePhoto(
                        c.getString(0), c.getInt(1), c.getInt(2),
                        c.getLong(3), c.getDouble(4), c.getDouble(5),
                        c.getFloat(6), c.getFloat(7), c.getInt(8) == 1
                    )
                )
            }
        }
        return list
    }

    fun syncPhotos(context: Context, dbHelper: PhotoDbHelper, resetDb: Boolean, scanFolder: String = "Media/Photoframe"): List<SimplePhoto> {
        val db = dbHelper.writableDatabase
        if (resetDb) db.delete("photos", null, null)

        val cleanFolder = scanFolder.trim().trim('/')
        val scannedFiles = queryMediaStorePhotos(context, cleanFolder).ifEmpty { scanLegacyPhotoDir(cleanFolder) }
        scannedFiles.forEach { file ->
            val c = db.rawQuery("SELECT last_modified FROM photos WHERE path = ?", arrayOf(file.absolutePath))
            val needsUpdate = !c.moveToFirst() || c.getLong(0) != file.lastModified()
            c.close()
            if (needsUpdate) {
                try {
                    val isVideo = PhotoMetadataExtractor.isVideoFile(file)
                    val (w, h) = if (isVideo) PhotoMetadataExtractor.getVideoDimensions(file) else PhotoMetadataExtractor.getImageDimensions(file)
                    val exifD = PhotoMetadataExtractor.resolveBestDate(file)
                    val ll = FloatArray(2)
                    if (!isVideo) {
                        val exif = ExifInterface(file.absolutePath)
                        @Suppress("DEPRECATION")
                        exif.getLatLong(ll)
                    }
                    db.insertWithOnConflict(
                        "photos",
                        null,
                        ContentValues().apply {
                            put("path", file.absolutePath)
                            put("width", w)
                            put("height", h)
                            put("last_modified", file.lastModified())
                            put("exif_date", exifD)
                            put("lat", ll[0].toDouble())
                            put("lng", ll[1].toDouble())
                            put("is_video", if (isVideo) 1 else 0)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                } catch (_: Exception) {
                }
            }
        }
        return loadCachedPhotos(dbHelper)
    }

    fun countMediaInFolder(context: Context, scanFolder: String): Int {
        val cleanFolder = scanFolder.trim().trim('/')
        return queryMediaStorePhotos(context, cleanFolder).ifEmpty { scanLegacyPhotoDir(cleanFolder) }.size
    }

    fun updateOverlayPosition(dbHelper: PhotoDbHelper, path: String, offset: Offset) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE photos SET overlay_x = ?, overlay_y = ? WHERE path = ?",
            arrayOf(offset.x, offset.y, path)
        )
    }

    private fun queryMediaStorePhotos(context: Context, scanFolder: String): List<File> {
        val files = mutableListOf<File>()
        val uris = listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.MediaColumns.DATA} LIKE ?"
        }
        val selectionArgs = arrayOf("%$scanFolder%")
        uris.forEach { uri ->
            try {
                context.contentResolver.query(
                    uri,
                    projection,
                    selection,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    val dataCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(dataCol) ?: continue
                        val file = File(path)
                        if (file.exists() && PhotoMetadataExtractor.isSupportedMedia(file)) {
                            files.add(file)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return files
    }

    private fun scanLegacyPhotoDir(scanFolder: String): List<File> {
        val photoDir = File(Environment.getExternalStorageDirectory(), scanFolder)
        if (!photoDir.exists()) photoDir.mkdirs()
        val files = mutableListOf<File>()
        fun scanRecursive(dir: File) {
            dir.listFiles()?.forEach { f ->
                if (f.isDirectory) scanRecursive(f)
                else if (f.isFile && PhotoMetadataExtractor.isSupportedMedia(f)) files.add(f)
            }
        }
        if (photoDir.exists()) scanRecursive(photoDir)
        return files
    }
}

object PhotoMetadataExtractor {
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png")
    private val VIDEO_EXTS = setOf("mp4", "mov", "mkv")
    private val geocodeCache = ConcurrentHashMap<String, Pair<String?, String>>()

    fun isVideoFile(file: File): Boolean = file.extension.lowercase() in VIDEO_EXTS
    fun isSupportedMedia(file: File): Boolean = file.extension.lowercase() in IMAGE_EXTS || isVideoFile(file)

    fun getVideoDimensions(f: File): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(f.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1920
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1080
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) Pair(h, w) else Pair(w, h)
        } catch (_: Exception) {
            Pair(1920, 1080)
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
    fun selectSmartCorner(bmp: Bitmap, subjectRects: List<Rect>, lastIdx: Int): Alignment {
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

    fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371e3
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val da = Math.sin(Math.toRadians(lat2 - lat1) / 2).let { it * it } +
            Math.cos(p1) * Math.cos(p2) * Math.sin(Math.toRadians(lon2 - lon1) / 2).let { it * it }
        return r * 2 * Math.atan2(Math.sqrt(da), Math.sqrt(1 - da))
    }

    fun resolveBestDate(f: File): Long {
        try {
            val exif = ExifInterface(f.absolutePath)
            val dStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            if (dStr != null) {
                return SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.getDefault()).parse(dStr)?.time ?: f.lastModified()
            }
            val name = f.name
            val patterns = listOf(
                Regex("(\\d{4})(\\d{2})(\\d{2})"),
                Regex("(\\d{4})-(\\d{2})-(\\d{2})"),
                Regex("(\\d{4})\\.(\\d{2})\\.(\\d{2})")
            )
            for (p in patterns) {
                p.find(name)?.let {
                    val y = it.groupValues[1].toInt()
                    val m = it.groupValues[2].toInt() - 1
                    val d = it.groupValues[3].toInt()
                    return Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }.timeInMillis
                }
            }
        } catch (_: Exception) {
        }
        return f.lastModified()
    }

    fun getImageDimensions(f: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        return if (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).let { it == 6 || it == 8 }) {
            Pair(o.outHeight, o.outWidth)
        } else {
            Pair(o.outWidth, o.outHeight)
        }
    }

    fun extractEnhancedMetadata(context: Context, f: File, b: Calendar): PhotoMetadata {
        val rD = resolveBestDate(f)
        val d = Date(rD)
        val fD = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(d)
        val fT = SimpleDateFormat("HH:mm", Locale.getDefault()).format(d)
        val pC = Calendar.getInstance().apply { time = d }
        val pY = pC.get(Calendar.YEAR)
        val age = when {
            pC.before(b) -> null
            pY >= 2021 -> "재현 ${pY - 2017 + 1}살"
            pY >= 2018 -> "재현 ${((pY - 2017) * 12) + (pC.get(Calendar.MONTH) - b.get(Calendar.MONTH))}개월"
            else -> "재현 D+${TimeUnit.MILLISECONDS.toDays(pC.timeInMillis - b.timeInMillis) + 1}"
        }
        var city: String? = null
        var lat: Double? = null
        var lng: Double? = null
        var loc: String? = "위치정보 없음"
        val exif = ExifInterface(f.absolutePath)
        val ll = FloatArray(2)
        @Suppress("DEPRECATION")
        if (exif.getLatLong(ll)) {
            lat = ll[0].toDouble()
            lng = ll[1].toDouble()
            val geoKey = "%.3f,%.3f".format(Locale.US, lat, lng)
            val cachedGeo = geocodeCache[geoKey]
            if (cachedGeo != null) {
                city = cachedGeo.first
                loc = cachedGeo.second
            } else {
                loc = "위치 확인중..."
                if (Geocoder.isPresent()) {
                    try {
                        @Suppress("DEPRECATION")
                        val addr = Geocoder(context, Locale.KOREA).getFromLocation(lat, lng, 1)
                        if (!addr.isNullOrEmpty()) {
                            val a = addr[0]
                            city = a.locality ?: a.adminArea
                            loc = listOfNotNull(a.countryName, city, a.subLocality, a.thoroughfare).joinToString("/")
                            geocodeCache[geoKey] = Pair(city, loc)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return PhotoMetadata(f.name, fD, fT, loc, age, false, lat, lng, rD, city)
    }
}
