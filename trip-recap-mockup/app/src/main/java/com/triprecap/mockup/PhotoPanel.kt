package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import org.json.JSONArray
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.PhotoPanel(trips: ConnectedTrips, map: JSONObject, trip: JSONObject, pin: MapPin?, onClose: (MapPin?) -> Unit) {
    val id = trip.getString("id")
    val scope = rememberCoroutineScope()
    val visits = trips.visits.filter { it.optString("status") == "ACCEPTED" }
    val all = remember(map, visits) {
        orderedPhotos(map.optJSONArray("photos")?.objects().orEmpty(), visits)
    }
    val stop = visits.find { it.getString("id") == pin?.visitId }
    var filter by remember(id) { mutableStateOf(if (stop == null) "전체" else "방문") }
    val photos = when (filter) {
        "방문" -> all.filter { it.optString("visitId") == pin?.visitId }
        "미분류" -> all.filter { it.isNull("visitId") && it.isNull("routeMatch") }
        else -> all
    }
    val ids = photos.map { it.getString("photoId") }
    var selection by remember(id) { mutableStateOf(pin?.photoId) }
    val pager = key(ids) {
        rememberPagerState(initialPage = ids.indexOf(selection).coerceAtLeast(0)) { ids.size }
    }
    val photo = photos.getOrNull(pager.currentPage)
    val photoId = photo?.getString("photoId")
    var expanded by remember(photoId, filter) { mutableStateOf(false) }
    fun close() {
        val last = photos.getOrNull(pager.currentPage) ?: all.find { it.getString("photoId") == selection }
        onClose(last?.let { MapPin(if (it.isNull("visitId")) null else it.getString("visitId"), it.getString("photoId")) })
    }
    BackHandler { if (expanded) expanded = false else close() }
    var qr by remember(id) { mutableStateOf<UploadQr?>(null) }
    var expired by remember(qr) { mutableStateOf(false) }
    LaunchedEffect(photoId) { if (photoId != null) selection = photoId }
    val failed = remember(id) { mutableStateMapOf<String, Boolean>() }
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
    Modal(18, 524, left = 198, width = 976, onDismiss = { close() }) {
        T("여행 사진 (${photos.size}장)", 22, bold = true, modifier = Modifier.at(24, 20))
        val filters = if (stop == null) listOf("전체", "미분류") else listOf("전체", "미분류", "방문")
        filters.forEachIndexed { i, name ->
            Btn(name, Modifier.at(284 + i * 112, 14, 102, 42),
                if (filter == name) BtnKind.GREEN else BtnKind.SELECTION) { filter = name }
        }
        if (failed[photoId] == true || map.optBoolean("photoError")) Btn("다시 시도", Modifier.at(690, 14, 132, 42), BtnKind.SELECTION) {
            submit { trips.refreshPhotos(id); retry++ }
        }
        Btn("닫기", Modifier.at(840, 14, 110, 42), BtnKind.SELECTION, onClick = { close() })
        val link = qr
        if (link != null && !expired) {
            Image(link.bitmap.asImageBitmap(), "사진 업로드 QR", Modifier.at(24, 84, 234, 234))
            val time = link.expires.atZone(calendarZone).format(DateTimeFormatter.ofPattern("HH:mm"))
            T("$time 까지 유효", 14, C.Green, modifier = Modifier.at(24, 332))
        } else {
            T(if (expired) "QR이 만료되었습니다" else "휴대폰으로 사진 추가", 18, bold = true,
                modifier = Modifier.at(24, 116))
        }
        Btn(if (link == null) "사진 추가용 QR 발급" else "QR 재발급", Modifier.at(24, 380, 234, 48)) {
            submit {
                val response = trips.issueQr(id)
                qr = withContext(Dispatchers.Default) { makeQr(response) }
            }
        }
        if (link != null) T("재발급하면 이전 QR은 만료됩니다.", 12, C.Muted, modifier = Modifier.at(24, 440))

        if (photo != null && photoId != null) {
            key(ids) {
                HorizontalPager(state = pager, modifier = Modifier.at(284, 76, 380, 260), pageSpacing = 8.dp) { page ->
                    val current = ids.getOrNull(page) ?: return@HorizontalPager
                    val image by produceState<Bitmap?>(null, current, retry) {
                        failed.remove(current)
                        try {
                            value = trips.photo(id, current)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed[current] = true
                        }
                    }
                    image?.let { Image(it.asImageBitmap(), "선택한 여행 사진", Modifier.fillMaxSize()) }
                        ?: T(if (failed[current] == true) "사진을 열 수 없습니다. 다시 시도해 주세요." else "불러오는 중…",
                            15, C.Muted, modifier = Modifier.padding(10.dp))
                }
            }
            val visit = visits.find { it.optString("id") == photo.optString("visitId") }
            val label = when {
                visit != null -> visit.getString("displayName")
                photo.optJSONObject("routeMatch") != null -> "경로에 표시됨"
                else -> "미분류"
            }
            T(label, 16, C.Green, modifier = Modifier.at(284, 346, 380, 25), maxLines = 1)
            val captured = if (photo.isNull("capturedAt")) "촬영 시각 미확정" else
                Instant.parse(photo.getString("capturedAt")).atZone(calendarZone)
                    .format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
            T(captured, 13, C.Muted, modifier = Modifier.at(284, 376))
            val index = pager.currentPage
            Row(Modifier.at(284, 408, 380, 42), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                VisitArrow(false, "이전 사진", photos.size > 1) {
                    scope.launch { pager.animateScrollToPage((index + photos.size - 1) % photos.size) }
                }
                Box(Modifier.width(100.dp), contentAlignment = Alignment.Center) {
                    T("${index + 1} / ${photos.size}", 15)
                }
                VisitArrow(true, "다음 사진", photos.size > 1) {
                    scope.launch { pager.animateScrollToPage((index + 1) % photos.size) }
                }
            }
            val point = visit ?: photo.optJSONObject("routeMatch") ?: photo
            val lat = point.optDouble("latitude")
            val lon = point.optDouble("longitude")
            val mapArea = Modifier.at(690, 76, 260, 260)
            if (lat in -90.0..90.0 && lon in -180.0..180.0) {
                val order = visit?.optInt("visitOrder")?.takeIf { it > 0 } ?: (visits.indexOf(visit) + 1)
                val location = remember(lat, lon, order) {
                    val marker = JSONObject().put("id", "photo").put("visitOrder", order).put("latitude", lat).put("longitude", lon)
                    JSONObject().put("track", JSONArray()).put("visits", JSONArray().put(marker))
                }
                TripMapPanel(location, mapArea, showZoomControls = false, photoPreview = true)
            } else {
                Box(mapArea.background(C.Base, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    T("위치 정보 없음", 15, C.Muted)
                }
            }
            if (trip.optString("status") == "COMPLETED") {
                fun connect(target: String?) {
                    expanded = false
                    if (target == visit?.getString("id")) return
                    submit {
                        trips.changeMatch(id, photoId, target)
                        selection = photoId
                        filter = "전체"
                    }
                }
                T("연결된 방문지", 14, C.Muted, modifier = Modifier.at(690, 366))
                Btn((visit?.getString("displayName") ?: "방문지 선택") + if (expanded) "   ▴" else "   ▾",
                    Modifier.at(690, 406, 260, 44), BtnKind.SELECTION) {
                    if (!busy) expanded = !expanded
                }
                if (expanded) {
                    val rows = (visits.size + 1).coerceAtMost(5)
                    val height = 16 + rows * 38 + (rows - 1) * 6
                    LazyColumn(Modifier.at(690, 396 - height, 260, height)
                        .background(C.Base, RoundedCornerShape(12.dp)).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            Btn("연결 해제", Modifier.fillMaxWidth().height(38.dp), BtnKind.CARD) { connect(null) }
                        }
                        items(visits, key = { it.getString("id") }) { target ->
                            Btn(target.getString("displayName"), Modifier.fillMaxWidth().height(38.dp),
                                if (target == visit) BtnKind.GREEN else BtnKind.SELECTION) {
                                connect(target.getString("id"))
                            }
                        }
                    }
                }
            }
        } else T(if (map.optBoolean("photoError")) "사진 목록을 불러오지 못했습니다. 다시 시도해 주세요."
            else "표시할 사진이 없습니다.", 17, C.Muted, modifier = Modifier.at(320, 214))
        val info = if (filter == "방문" && stop != null) {
            fun time(field: String) = if (stop.isNull(field)) "미정" else Instant.parse(stop.getString(field))
                .atZone(calendarZone).format(DateTimeFormatter.ofPattern("MM.dd HH:mm"))
            "${stop.getString("displayName")}   도착 ${time("arrivedAt")}   출발 ${time("departedAt")}"
        } else ""
        T(if (busy) "처리 중…" else error ?: info, 14, C.Yellow, modifier = Modifier.at(24, 476, 920, 32), maxLines = 1)
    }
}

internal fun orderedPhotos(photos: List<JSONObject>, visits: List<JSONObject>): List<JSONObject> {
    val order = visits.mapIndexed { index, visit -> visit.getString("id") to index }.toMap()
    return photos.sortedWith(compareBy(
        { order[it.optString("visitId")] ?: Int.MAX_VALUE },
        { if (it.isNull("capturedAt")) Instant.MAX else Instant.parse(it.getString("capturedAt")) }
    ))
}
