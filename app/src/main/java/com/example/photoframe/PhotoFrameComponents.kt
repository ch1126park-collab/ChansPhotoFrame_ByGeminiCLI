package com.example.photoframe

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SleepNoticeBanner(isSleep: Boolean, isNotCharging: Boolean, isFlat: Boolean, isDark: Boolean, isNoPerson: Boolean, modifier: Modifier = Modifier) {
    val (icon, reason) = when {
        isSleep -> Icons.Default.NightsStay to "취침 시간"
        isDark -> Icons.Default.Brightness4 to "주변 어두움"
        isNoPerson -> Icons.Default.PersonOff to "사람 없음"
        isNotCharging -> Icons.Default.BatteryAlert to "충전기 미연결"
        isFlat -> Icons.Default.StayCurrentPortrait to "바닥에 놓임"
        else -> return
    }
    Surface(
        modifier = modifier.systemBarsPadding().padding(bottom = 16.dp),
        color = Color.Black.copy(alpha = 0.7f),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("$reason · 잠시 후 화면이 꺼집니다", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(s: AppSettings, onC: (AppSettings) -> Unit, onClose: () -> Unit, onR: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Surface(Modifier.width(450.dp).clickable(enabled = false) {}, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Text("액자 설정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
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
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isVideoMuted, { onC(s.copy(isVideoMuted = it)) }); Text("동영상 음소거") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isShowThumbnailStrip, { onC(s.copy(isShowThumbnailStrip = it)) }); Text("상단 이전/다음 썸네일 항상 표시") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(s.isWakeWordEnabled, { onC(s.copy(isWakeWordEnabled = it)) }); Text("호출어 상시 대기 (\"헤이 찬찬\")") }
                if (s.isWakeWordEnabled) {
                    Text(
                        text = "동영상 재생(소리 ON) 시 오인식 방지를 위해 자동 일시 중지됩니다.",
                        fontSize = 11.sp,
                        color = Color.Gray,
                        modifier = Modifier.padding(start = 36.dp, bottom = 4.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("정보창 위치 (Smart Placement)")
                Row(Modifier.selectableGroup()) {
                    listOf(OverlayPosition.AUTO, OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_RIGHT).forEach { pos ->
                        Row(
                            Modifier.weight(1f).selectable(selected = s.overlayPos == pos, onClick = { onC(s.copy(overlayPos = pos)) }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = s.overlayPos == pos, onClick = null)
                            Text(pos.name.replace("_", " ").lowercase(), fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("노출 시간")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 10, 20).forEach { t ->
                        FilterChip(selected = s.durationSeconds == t, onClick = { onC(s.copy(durationSeconds = t)) }, label = { Text("${t}초") })
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("스캔 폴더")
                val dialogContext = LocalContext.current
                var folderInput by remember(s.scanFolder) { mutableStateOf(s.scanFolder) }
                var folderCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
                val presets = remember { listOf("Media/Photoframe", "DCIM/Camera", "Pictures") }
                LaunchedEffect(Unit) {
                    val counts = withContext(Dispatchers.IO) {
                        presets.associateWith { PhotoRepository.countMediaInFolder(dialogContext, it) }
                    }
                    folderCounts = counts
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        val countLabel = folderCounts[preset]?.let { " ($it)" } ?: ""
                        FilterChip(
                            selected = s.scanFolder == preset,
                            onClick = {
                                folderInput = preset
                                onC(s.copy(scanFolder = preset))
                                onR()
                            },
                            label = { Text("${preset.substringAfterLast('/')}$countLabel", fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = folderInput,
                        onValueChange = { folderInput = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                    )
                    Button(onClick = {
                        val cleaned = folderInput.trim().trim('/').ifEmpty { "Media/Photoframe" }
                        folderInput = cleaned
                        onC(s.copy(scanFolder = cleaned))
                        onR()
                    }) { Text("적용") }
                }
                Spacer(Modifier.height(24.dp))
                Button(onClick = { onR(); onClose() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("DB 초기화") }
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("닫기") }
            }
        }
    }
}

@Composable
fun PhotoInfoOverlay(meta: PhotoMetadata, weather: WeatherInfo?, isLarge: Boolean, overlayPos: OverlayPosition, isTopStripVisible: Boolean = false, onLocationClick: () -> Unit, onDragFinished: (Offset) -> Unit) {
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
    val glassModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(12.dp)
    } else {
        Modifier
    }
    val isTopAligned = (resolvedAlignment == Alignment.TopStart || resolvedAlignment == Alignment.TopEnd) && meta.manualOffset.x == -1f
    val basePad = (32 * scale).toInt().dp
    val topPad = if (isTopStripVisible && isTopAligned) 96.dp else basePad
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(start = basePad, end = basePad, bottom = basePad, top = topPad)) {
        Surface(
            modifier = Modifier
                .align(resolvedAlignment)
                .offset { IntOffset(dragOffset.x.toInt(), dragOffset.y.toInt()) }
                .pointerInput(meta.fileName) {
                    detectDragGestures(onDragEnd = { onDragFinished(dragOffset) }, onDrag = { change, dragAmount -> change.consume(); dragOffset += dragAmount })
                }
                .animateContentSize()
                .clickable { if (meta.latitude != null) onLocationClick() },
            color = Color.Transparent,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            shadowElevation = 8.dp,
            shape = RoundedCornerShape((12 * scale).toInt().dp)
        ) {
            Box(modifier = Modifier.width(IntrinsicSize.Max)) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(glassModifier)
                        .background(meta.themeColor.copy(alpha = 0.55f))
                )
                Column(Modifier.padding((16 * scale).toInt().dp)) {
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

@Composable
fun TopThumbnailStrip(
    items: List<Pair<SimplePhoto, String>>,
    currentIndex: Int,
    horizontalBias: Float = 0.5f,
    onSelect: (SimplePhoto) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    if (items.isEmpty()) return
    val animatedBias by animateFloatAsState(targetValue = horizontalBias, animationSpec = tween(400), label = "StripBias")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .systemBarsPadding()
            .padding(top = 8.dp, start = 12.dp, end = 12.dp),
        contentAlignment = androidx.compose.ui.BiasAlignment(animatedBias * 2f - 1f, 0f)
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(items, key = { idx, pair -> "${idx}_${pair.first.path}" }) { idx, (photo, label) ->
                    val isCurrent = idx == currentIndex
                    Box(
                        modifier = Modifier
                            .size(if (isCurrent) 54.dp else 46.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (isCurrent) Modifier.border(2.dp, Color(0xFFFFD700), RoundedCornerShape(8.dp))
                                else Modifier
                            )
                            .background(Color.DarkGray)
                            .clickable { onSelect(photo) }
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(File(photo.path)).size(160).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (photo.isVideo) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(14.dp)
                            )
                        }
                        if (label.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .padding(vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (isCurrent) Color(0xFFFFD700) else Color.White.copy(alpha = 0.85f),
                                    fontSize = 9.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FolderGalleryDialog(
    folderName: String,
    photos: List<SimplePhoto>,
    currentPath: String?,
    onSelect: (SimplePhoto) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize(0.92f),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF121212)
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, tint = Color(0xFFFFD700))
                        Spacer(Modifier.width(8.dp))
                        Text("$folderName (${photos.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "닫기", tint = Color.White)
                    }
                }
                val gridState = rememberLazyGridState()
                val currentIndex = remember(photos, currentPath) { photos.indexOfFirst { it.path == currentPath } }
                LaunchedEffect(currentIndex) {
                    if (currentIndex >= 0) gridState.scrollToItem(currentIndex)
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(140.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(photos, key = { it.path }) { photo ->
                        val isCurrent = photo.path == currentPath
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (isCurrent) Modifier.border(3.dp, Color(0xFFFFD700), RoundedCornerShape(8.dp))
                                    else Modifier
                                )
                                .background(Color.DarkGray)
                                .clickable { onSelect(photo) }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(File(photo.path)).size(300).build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isCurrent) {
                                Surface(
                                    color = Color(0xFFFFD700),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                ) {
                                    Text(
                                        text = "현재",
                                        color = Color.Black,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (photo.isVideo) {
                                Icon(
                                    imageVector = Icons.Default.PlayCircleOutline,
                                    contentDescription = "동영상",
                                    tint = Color.White,
                                    modifier = Modifier.align(Alignment.Center).size(40.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
