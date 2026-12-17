package com.triprecap.mockup

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.format.DateTimeFormatter

private data class UploadQr(val bitmap: Bitmap, val expires: Instant)

private fun makeQr(link: JSONObject): UploadQr {
    val url = link.getString("uploadUrl")
    val uri = URI(url)
    require(uri.scheme in setOf("http", "https") && uri.host != null &&
        uri.host !in setOf("10.0.2.2", "localhost", "127.0.0.1"))
    val side = 640
    val bits = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, side, side)
    val pixels = IntArray(side * side) { if (bits[it % side, it / side]) Color.BLACK else Color.WHITE }
    return UploadQr(Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888),
        Instant.parse(link.getString("expiresAt")))
}

@Composable
internal fun BoxScope.PhotoPanel(trips: ConnectedTrips, map: JSONObject, trip: JSONObject, pin: MapPin?, close: () -> Unit) {
    val id = trip.getString("id")
    val scope = rememberCoroutineScope()
    val all = remember(map) { map.optJSONArray("photos")?.objects().orEmpty() }
    val visits = trips.visits.filter { it.optString("status") == "ACCEPTED" }
    val stop = visits.find { it.getString("id") == pin?.visitId }
    var filter by remember(id) { mutableStateOf(if (stop == null) "전체" else "방문") }
    val photos = when (filter) {
        "방문" -> all.filter { it.optString("visitId") == pin?.visitId }
        "미분류" -> all.filter { it.isNull("visitId") && it.isNull("routeMatch") }
        else -> all
    }
    var selection by remember(id) { mutableStateOf(pin?.photoId) }
    val photo = photos.find { it.getString("photoId") == selection } ?: photos.firstOrNull()
    val photoId = photo?.getString("photoId")
    var qr by remember(id) { mutableStateOf<UploadQr?>(null) }
    var expired by remember(qr) { mutableStateOf(false) }
    var image by remember(photoId) { mutableStateOf<Bitmap?>(null) }
    var imageError by remember(photoId) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }

    fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: TravelApiError) {
                error = if (e.status == 503) "서버의 업로드 주소 설정을 확인하세요." else "요청 실패 (HTTP ${e.status})"
            } catch (_: Exception) {
                error = "서버 연결을 확인하고 다시 시도하세요."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(qr) {
        val link = qr ?: return@LaunchedEffect
        delay((link.expires.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0))
        expired = true
    }
    LaunchedEffect(qr, expired) {
        if (qr != null && !expired) while (true) {
            delay(5000)
            if (!busy) submit { trips.refreshPhotos(id) }
        }
    }
    LaunchedEffect(photoId, retry) {
        if (photoId == null) return@LaunchedEffect
        imageError = false
        try {
            image = trips.photo(id, photoId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            imageError = true
        }
    }

    Modal(18, 524, left = 198, width = 976, onDismiss = close) {
        T("여행 사진 · ${photos.size}장", 22, bold = true, modifier = Modifier.at(24, 20))
        val filters = if (stop == null) listOf("전체", "미분류") else listOf("전체", "미분류", "방문")
        filters.forEachIndexed { i, name ->
            Btn(name, Modifier.at(284 + i * 112, 14, 102, 42),
                if (filter == name) BtnKind.GREEN else BtnKind.SELECTION) { filter = name }
        }
        Btn("새로고침", Modifier.at(690, 14, 132, 42), BtnKind.SELECTION) {
            submit { trips.refreshPhotos(id); retry++ }
        }
        Btn("닫기", Modifier.at(840, 14, 110, 42), BtnKind.SELECTION, onClick = close)
        val link = qr
        if (link != null && !expired) {
            Image(link.bitmap.asImageBitmap(), "사진 업로드 QR", Modifier.at(24, 84, 234, 234))
            val time = link.expires.atZone(calendarZone).format(DateTimeFormatter.ofPattern("HH:mm"))
            T("$time 까지 유효 · 한국 시간", 14, C.Green, modifier = Modifier.at(24, 332))
        } else {
            T(if (expired) "QR이 만료되었습니다" else "휴대폰으로 사진 추가", 18, bold = true,
                modifier = Modifier.at(24, 116))
            T("어디서든 원본을 올리세요.\n사진 속 촬영 위치와 시각으로\n방문지를 찾습니다.\n\nQR 발급 후 자동으로 갱신돼요.",
                15, C.Muted, modifier = Modifier.at(24, 164))
        }
        Btn(if (link == null) "사진 추가 · QR 발급" else "QR 재발급", Modifier.at(24, 380, 234, 48)) {
            submit {
                val response = trips.issueQr(id)
                qr = withContext(Dispatchers.Default) { makeQr(response) }
            }
        }
        if (link != null) T("재발급하면 이전 QR은 만료됩니다.", 12, C.Muted, modifier = Modifier.at(24, 440))

        if (photo != null && photoId != null) {
            image?.let { Image(it.asImageBitmap(), "선택한 여행 사진", Modifier.at(284, 76, 380, 260)) }
                ?: T(if (imageError) "사진을 열 수 없습니다. 새로고침하세요." else "불러오는 중…",
                    15, C.Muted, modifier = Modifier.at(294, 170))
            val visit = visits.find { it.optString("id") == photo.optString("visitId") }
            val gps = !photo.isNull("latitude") && !photo.isNull("longitude")
            val evidence = when {
                gps && !photo.isNull("capturedAt") -> "위치·시각"
                gps -> "촬영 위치"
                !photo.isNull("capturedAt") -> "촬영 시각"
                else -> "촬영 정보 없음"
            }
            val label = when {
                visit != null -> (if (photo.optString("matchMethod") == "AUTO") "자동($evidence)" else "수동") +
                    " · " + visit.getString("displayName")
                photo.optJSONObject("routeMatch") != null -> "경로에 표시됨"
                else -> "미분류 · $evidence"
            }
            T(label, 16, C.Green, modifier = Modifier.at(284, 346, 380, 25), maxLines = 1)
            val captured = if (photo.isNull("capturedAt")) "촬영 시각 미확정" else
                Instant.parse(photo.getString("capturedAt")).atZone(calendarZone)
                    .format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm · 한국 시간"))
            T(captured + if (gps) " · GPS 있음" else " · GPS 없음", 13, C.Muted, modifier = Modifier.at(284, 376))
            val index = photos.indexOf(photo)
            Btn("이전", Modifier.at(284, 408, 112, 42), BtnKind.SELECTION) {
                selection = photos[(index + photos.size - 1) % photos.size].getString("photoId")
            }
            T("${index + 1} / ${photos.size}", 15, modifier = Modifier.at(441, 420))
            Btn("다음", Modifier.at(552, 408, 112, 42), BtnKind.SELECTION) {
                selection = photos[(index + 1) % photos.size].getString("photoId")
            }
            if (trip.optString("status") == "COMPLETED") {
                T("방문지에 연결", 17, bold = true, modifier = Modifier.at(690, 80))
                LazyColumn(Modifier.at(690, 116, 260, 335), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Btn("연결 해제", Modifier.fillMaxWidth().height(44.dp), BtnKind.SELECTION) {
                            submit { trips.changeMatch(id, photoId, null) }
                        }
                    }
                    items(visits, key = { it.getString("id") }) { target ->
                        Btn(target.getString("displayName"), Modifier.fillMaxWidth().height(44.dp),
                            if (target == visit) BtnKind.GREEN else BtnKind.SELECTION) {
                            submit { trips.changeMatch(id, photoId, target.getString("id")) }
                        }
                    }
                }
            } else T("여행 종료 후 자동 분류됩니다.", 14, C.Muted, modifier = Modifier.at(690, 100))
        } else T(if (map.optBoolean("photoError")) "사진 목록을 불러오지 못했습니다. 새로고침하세요."
            else "표시할 사진이 없습니다.", 17, C.Muted, modifier = Modifier.at(320, 214))
        val info = if (filter == "방문" && stop != null) {
            fun time(field: String) = if (stop.isNull(field)) "미정" else Instant.parse(stop.getString(field))
                .atZone(calendarZone).format(DateTimeFormatter.ofPattern("MM.dd HH:mm"))
            "${stop.getString("displayName")} · 도착 ${time("arrivedAt")} · 출발 ${time("departedAt")}"
        } else ""
        T(if (busy) "처리 중…" else error ?: info, 14, C.Yellow, modifier = Modifier.at(24, 476, 920, 32), maxLines = 1)
    }
}
