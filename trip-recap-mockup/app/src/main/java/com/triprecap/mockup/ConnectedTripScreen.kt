package com.triprecap.mockup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as ComposeDialog
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.math.cos

@Composable
internal fun BoxScope.ConnectedDriving(trips: ConnectedTrips) {
    Box(Modifier.at(172, 0, 1028, 560).background(C.Base)) {
        T(if (trips.recording) "여행 기록 중" else "주행 중", 24, C.Green, bold = true, modifier = Modifier.at(40, 40))
        T("${trips.distanceKm} km", 88, bold = true, modifier = Modifier.at(40, 130))
        T(trips.locationStatus ?: trips.syncStatus, 18, C.Muted, modifier = Modifier.at(40, 272))
    }
}

@Composable
internal fun BoxScope.ConnectedTripScreen(trips: ConnectedTrips, requestPermissions: () -> Unit) {
    var board by remember { mutableStateOf(false) }
    if (board) {
        ConnectedBoard(trips) { board = false }
        return
    }
    var calendar by remember { mutableStateOf(false) }
    if (calendar) {
        ConnectedCalendar(trips) { calendar = false }
        return
    }
    val map = trips.tripMap
    val trip = map?.getJSONObject("trip")
    var pin by remember(trip?.getString("id")) { mutableStateOf<MapPin?>(null) }
    var showRecap by remember(trip?.getString("id")) { mutableStateOf(false) }
    var showPhotos by remember(trip?.getString("id")) { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<VisitDraft?>(null) }

    Box(Modifier.at(172, 0, 1028, 560).background(C.Base)) {
        T("떠나구리 · 여행 기록", 23, C.Green, bold = true, modifier = Modifier.at(24, 18))
        if (trips.recording) {
            Btn("여행 종료", Modifier.at(874, 14, 130, 36)) { confirmEnd = true }
        } else if (trips.ready && trips.locationReady) {
            Btn("새 여행 시작", Modifier.at(874, 14, 130, 36)) { trips.start() }
        } else if (!trips.locationReady) {
            Btn("위치 연결", Modifier.at(874, 14, 130, 36), BtnKind.SELECTION, onClick = requestPermissions)
        }
        if (BuildConfig.DEBUG && trips.ready && !trips.recording) {
            Btn(if (trips.importingDemo) "불러오는 중…" else "시연 여행 불러오기",
                Modifier.at(300, 14, 186, 36), BtnKind.SELECTION) { trips.importDemo() }
        }
        if (trips.ready) Btn("게시판", Modifier.at(502, 14, 108, 36), BtnKind.SELECTION) { board = true }
        if (trips.ready) Btn("캘린더", Modifier.at(626, 14, 108, 36), BtnKind.SELECTION) { calendar = true }
        Btn("새로고침", Modifier.at(750, 14, 108, 36), BtnKind.SELECTION) { trips.refresh() }
        T(trips.error ?: trips.locationStatus ?: trips.syncStatus, 14, C.Muted, modifier = Modifier.at(24, 56))
        LazyColumn(
            Modifier.at(18, 96, 278, 446).background(C.Card, RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (trips.trips.isEmpty()) item { T("저장된 여행이 없습니다", 15, C.Muted) }
            items(trips.trips, key = { it.getString("id") }) { item ->
                Btn(item.getString("title"), Modifier.fillMaxWidth(), BtnKind.SELECTION) {
                    trips.openTrip(item.getString("id"))
                }
                T("${OffsetDateTime.parse(item.getString("startedAt")).atZoneSameInstant(calendarZone).toLocalDate()} · ${tripStatus(item.getString("status"))}", 12, C.Muted)
            }
        }

        if (map != null && trip != null) {
            val tripId = trip.getString("id")
            val completed = trip.getString("status") == "COMPLETED"
            T(trip.getString("title"), 22, bold = true, modifier = Modifier.at(320, 96, 264, 32), maxLines = 1)
            val distance = trip.getLong("totalDistanceM")
            val duration = trip.getLong("drivingDurationSec")
            T("${distance / 1000.0}km · ${duration / 60}분", 14, C.Muted, modifier = Modifier.at(320, 130))
            TripMapPanel(map, Modifier.at(320, 158, 398, 360)) {
                pin = it
                showPhotos = true
            }
            if (completed) Btn("리캡 보기", Modifier.at(594, 111, 124, 32)) { showRecap = true }
            Btn("사진 관리", Modifier.at(734, 111, 122, 32), BtnKind.SELECTION) { pin = null; showPhotos = true }
            if (completed) Btn("방문 추가", Modifier.at(868, 111, 136, 32), BtnKind.SELECTION) {
                editor = VisitDraft(
                    tripId, UUID.randomUUID().toString(), "새 방문지", trip.getString("startedAt"),
                    trips.currentLocation?.latitude?.toString().orEmpty(),
                    trips.currentLocation?.longitude?.toString().orEmpty(), isNew = true,
                )
            }
            LazyColumn(
                Modifier.at(734, 158, 270, 362).background(C.Card, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (trips.visits.isEmpty()) item { T("확인된 방문지가 없습니다", 14, C.Muted) }
                items(trips.visits, key = { it.getString("id") }) { visit ->
                    val excluded = visit.getString("status") == "EXCLUDED"
                    val name = visit.getString("displayName")
                    if (completed) Btn(if (excluded) "$name · 제외됨" else name, Modifier.fillMaxWidth(), BtnKind.SELECTION) {
                        editor = VisitDraft(
                            tripId, visit.getString("id"), name, visit.getString("arrivedAt"),
                            visit.getDouble("latitude").toString(), visit.getDouble("longitude").toString(),
                            visit.optString("departedAt").takeUnless { visit.isNull("departedAt") }, excluded,
                        )
                    } else T(name, 14)
                }
            }
        }
    }

    if (showRecap && trip?.optString("status") == "COMPLETED") {
        androidx.compose.runtime.key(trip.getString("id")) { RecapPanel(trips, trip.getString("id")) { showRecap = false } }
    }
    if (showPhotos && map != null && trip != null) {
        PhotoPanel(trips, map, trip, pin) { showPhotos = false }
    }
    if (confirmEnd) Modal(140, 245, onDismiss = { confirmEnd = false }) {
        ModalHeader("여행을 마칠까요?", "차량에 저장한 좌표는 서버에 이어서 동기화됩니다.")
        Btn("기록 계속", Modifier.at(24, 170, 204, 48), BtnKind.SELECTION) { confirmEnd = false }
        Btn("여행 종료", Modifier.at(238, 170, 204, 48)) { trips.finish(); confirmEnd = false }
    }
    editor?.let { draft ->
        VisitEditor(draft, trips, dismiss = { editor = null })
    }
}

@Composable
internal fun RoutePlot(map: JSONObject, modifier: Modifier) {
    val lines = remember(map) {
        map.getJSONArray("track").objects().map { track ->
            track.getJSONArray("points").objects().map(::coordinates)
        }
    }
    val pins = remember(map) { map.getJSONArray("visits").objects()
        .filter { it.optString("status") != "EXCLUDED" }.map(::coordinates) }
    val all = remember(lines, pins) { lines.flatten() + pins }
    Box(modifier.background(C.Land, RoundedCornerShape(12.dp))) {
        if (all.isEmpty()) T("표시할 경로가 없습니다", 14, C.Muted, modifier = Modifier.padding(16.dp))
        else Canvas(Modifier.fillMaxSize().padding(24.dp)) {
            val maxLat = all.maxOf { it.first }
            val minLat = all.minOf { it.first }
            val maxLon = all.maxOf { it.second }
            val minLon = all.minOf { it.second }
            val lonScale = cos(Math.toRadians((minLat + maxLat) / 2)).coerceAtLeast(0.01)
            val scale = minOf(size.width / ((maxLon - minLon) * lonScale).coerceAtLeast(0.0001),
                size.height / (maxLat - minLat).coerceAtLeast(0.0001))
            fun project(lat: Double, lon: Double) = Offset(
                (size.width / 2 + (lon - (maxLon + minLon) / 2) * lonScale * scale).toFloat(),
                (size.height / 2 - (lat - (maxLat + minLat) / 2) * scale).toFloat(),
            )
            lines.forEach { line ->
                val points = line.map { project(it.first, it.second) }
                if (points.size == 1) drawCircle(C.Green, radius = 4.dp.toPx(), center = points[0])
                for (i in 1 until points.size) {
                    drawLine(C.Green, points[i - 1], points[i], 4.dp.toPx(), StrokeCap.Round)
                }
            }
            pins.forEach { drawCircle(C.Text, radius = 6.dp.toPx(), center = project(it.first, it.second)) }
        }
    }
}

private fun coordinates(point: JSONObject) = point.getDouble("latitude") to point.getDouble("longitude")

internal fun tripStatus(status: String) = when (status) {
    "RECORDING" -> "기록 중"
    "PAUSED" -> "일시중지"
    "FINALIZING" -> "동기화 중"
    "COMPLETED" -> "완료"
    else -> status
}

private data class VisitDraft(val tripId: String, val id: String, val name: String, val arrival: String,
    val lat: String, val lon: String, val departure: String? = null, val excluded: Boolean = false, val isNew: Boolean = false)

@Composable
private fun VisitEditor(draft: VisitDraft, trips: ConnectedTrips, dismiss: () -> Unit) {
    var name by remember(draft) { mutableStateOf(draft.name) }
    var arrival by remember(draft) { mutableStateOf(draft.arrival) }
    var departure by remember(draft) { mutableStateOf(draft.departure.orEmpty()) }
    var lat by remember(draft) { mutableStateOf(draft.lat) }
    var lon by remember(draft) { mutableStateOf(draft.lon) }
    var inputError by remember(draft) { mutableStateOf(false) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.Text, unfocusedTextColor = C.Text, cursorColor = C.Green,
        focusedLabelColor = C.Green, unfocusedLabelColor = C.Muted,
        focusedBorderColor = C.Green, unfocusedBorderColor = C.Line,
    )
    ComposeDialog(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(12.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            T(if (draft.isNew) "방문지 추가" else "방문지 수정", 20, bold = true)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                    label = { Text("방문지 이름") }, singleLine = true, colors = colors)
                OutlinedTextField(arrival, { arrival = it }, Modifier.fillMaxWidth(),
                    label = { Text("도착 시각 (ISO 8601)") }, singleLine = true, colors = colors)
                OutlinedTextField(departure, { departure = it }, Modifier.fillMaxWidth(),
                    label = { Text("출발 시각 (선택)") }, singleLine = true, colors = colors)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lat, { lat = it }, Modifier.weight(1f), label = { Text("위도") },
                        singleLine = true, colors = colors)
                    OutlinedTextField(lon, { lon = it }, Modifier.weight(1f), label = { Text("경도") },
                        singleLine = true, colors = colors)
                }
            }
            if (inputError) T("이름, 시각과 좌표를 확인해 주세요.", 13, C.Text)
            trips.error?.let { T(it, 13, C.Text) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val id = draft.id
                if (!draft.isNew && !draft.excluded) Btn("제외", Modifier.width(95.dp).height(40.dp), BtnKind.SELECTION) {
                    trips.excludeVisit(draft.tripId, id, dismiss)
                }
                Btn("저장", Modifier.width(95.dp).height(40.dp)) {
                    val latitude = lat.toDoubleOrNull()
                    val longitude = lon.toDoubleOrNull()
                    val arrivedAt = runCatching { OffsetDateTime.parse(arrival) }.getOrNull()
                    val departedAt = runCatching { OffsetDateTime.parse(departure) }.getOrNull()
                    val reversedTimes = arrivedAt?.let { start -> departedAt?.isBefore(start) } ?: false
                    inputError = name.isBlank() || name.length > 160 || arrivedAt == null
                        || (!departure.isBlank() && departedAt == null)
                        || reversedTimes
                        || latitude == null || latitude !in -90.0..90.0 || longitude == null || longitude !in -180.0..180.0
                    if (!inputError) {
                        val body = JSONObject().put("displayName", name).put("arrivedAt", arrivedAt.toString())
                            .put("departedAt", departedAt?.toString()).put("latitude", latitude).put("longitude", longitude)
                        trips.saveVisit(draft.tripId, id, body, dismiss)
                    }
                }
            }
        }
    }
}
