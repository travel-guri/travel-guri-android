package com.triprecap.mockup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Alignment
import androidx.activity.compose.BackHandler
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
import com.kakao.vectormap.LatLng
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.math.cos

@Composable
internal fun BoxScope.ConnectedDriving(trips: ConnectedTrips) {
    Box(Modifier.at(172, 0, 1028, 560).background(C.Base)) {
        T(if (trips.recording) "여행 기록 중" else "주행 중", 24, C.Green, bold = true, modifier = Modifier.at(40, 40))
        val active = trips.trips.firstOrNull { it.optString("status") == "RECORDING" }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }
        val start = active?.let { java.time.Instant.parse(it.getString("startedAt")).toEpochMilli() } ?: trips.startedAt
        if (trips.recording && start > 0) {
            T(active?.displayTitle() ?: "이번 여행", 28, bold=true, modifier=Modifier.at(40,88))
            T("경과 시간    ${durationText(((now-start)/1000).coerceAtLeast(0))}",22,modifier=Modifier.at(40,334))
        }
        T("${trips.distanceKm} km", 88, bold = true, modifier = Modifier.at(40, 130))
        T(trips.locationStatus ?: trips.syncStatus, 18, C.Muted, modifier = Modifier.at(40, 272))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.ConnectedTripScreen(trips: ConnectedTrips, requestPermissions: () -> Unit, phoneDemo: Boolean = false) {
    var tab by remember { mutableStateOf(Tab.MAP) }
    var initialPost by remember { mutableStateOf<String?>(null) }
    var confirmStart by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(trips.askEnd) }
    var menu by remember { mutableStateOf(false) }
    var calendarDate by remember { mutableStateOf(java.time.LocalDate.now(calendarZone)) }
    var returnTab by remember { mutableStateOf(Tab.MAP) }
    val map = trips.tripMap
    val trip = map?.getJSONObject("trip")
    val id = trip?.getString("id")
    val completed = trip?.optString("status") == "COMPLETED"
    var pin by remember(id) { mutableStateOf<MapPin?>(null) }
    var lastViewed by remember(id) { mutableStateOf<MapPin?>(null) }
    var showPhotos by remember(id) { mutableStateOf(false) }
    var editor by remember { mutableStateOf<VisitDraft?>(null) }
    var selected by remember(id) { mutableStateOf<JSONObject?>(null) }
    fun navigate(next: Tab) {
        initialPost = null
        selected = null
        returnTab = Tab.MAP
        tab = next
    }
    LaunchedEffect(trips.askEnd) {
        if (trips.askEnd) { confirmEnd = true; trips.askEnd = false }
    }
    LaunchedEffect(trips.finishedId, id, completed) {
        if (completed && id != null && trips.finishedId == id) {
            navigate(Tab.RECAP)
            trips.finishedId = null
        }
    }
    BackHandler(tab != Tab.MAP || selected != null || returnTab != Tab.MAP) {
        if (selected != null) selected = null else navigate(returnTab)
    }
    Box(Modifier.at(172, 0, 1028, 65).background(C.Base)) {
        GuriFace(Modifier.at(18, 17, 30, 29))
        T("떠나구리", 16, C.Green, true, Modifier.at(54, 22))
        TravelTabs(tab, ::navigate)
        val status = trips.error ?: when {
            !trips.ready || trips.syncFailed -> trips.syncStatus
            !phoneDemo && !trips.locationReady -> trips.locationStatus
            else -> null
        }
        if (status != null) T(status, 12, C.Muted, modifier = Modifier.at(574, 14, 204, 40), maxLines = 2)
        val hasAction = !phoneDemo || trips.recording || (trips.ready && trips.locationReady)
        Btn("목록", Modifier.at(if (hasAction) 788 else 954, 13, 50, 38), BtnKind.CARD) { menu = true }
        if (trips.recording) Btn("여행 종료", Modifier.at(850, 13, 154, 38)) { confirmEnd = true }
        else if (trips.ready && trips.locationReady) Btn("새 여행 시작", Modifier.at(850, 13, 154, 38)) { confirmStart = true }
        else if (!phoneDemo) Btn("위치 연결", Modifier.at(850, 13, 154, 38), onClick = requestPermissions)
    }
    when (tab) {
        Tab.BOARD -> ConnectedBoard(trips, initialPost) { navigate(Tab.MAP) }
        Tab.CALENDAR -> ConnectedCalendar(trips, calendarDate, { calendarDate = it }) { target ->
            navigate(target)
            returnTab = Tab.CALENDAR
        }
        Tab.CHARACTER -> Box(Modifier.at(172,65,1028,495)) { LiveCharacter(trips) { navigate(Tab.BOARD) } }
        Tab.RECAP -> if (id != null && completed) {
            key(id) {
                RecapPanel(trips, id, { pin = it; showPhotos = true }, {
                    navigate(Tab.BOARD); initialPost = it
                }) { navigate(returnTab) }
            }
        } else T("여행을 마치면 리캡을 볼 수 있어요.", 20, C.Muted, modifier = Modifier.at(470,260))
        Tab.MAP -> Box(Modifier.at(172,65,1028,495)) {
            if (map == null || trip == null || id == null) {
                T(if (trips.ready) "아직 여행이 없어요" else trips.syncStatus, 23, bold=true, modifier=Modifier.at(40,120))
                Btn("여행 목록 열기", Modifier.at(40,178,190,48)) { menu = true }
            } else {
                T(trip.displayTitle(), 26, bold=true, modifier=Modifier.at(24,6,476,36), maxLines=1)
                T("${distanceText(trip.getLong("totalDistanceM"))}   ${durationText(trip.getLong("drivingDurationSec"))}   ${tripStatus(trip.getString("status"))}",
                    14, C.Muted, modifier=Modifier.at(24,44))
                Btn("여행 변경", Modifier.at(510,12,114,40), BtnKind.CARD) { menu = true }
                if (completed) Btn("리캡 보기", Modifier.at(632,12,120,40)) { tab = Tab.RECAP }
                Btn("사진 추가", Modifier.at(760,12,116,40), BtnKind.SELECTION) { pin = null; showPhotos = true }
                if (completed) Btn("방문 추가", Modifier.at(884,12,120,40), BtnKind.SELECTION) {
                    editor = VisitDraft(id, UUID.randomUUID().toString(), "", trip.getString("startedAt"), "", "", isNew = true)
                }
                val stops = trips.visits.ifEmpty { map.getJSONArray("visits").objects() }
                val photos = map.optJSONArray("photos")?.objects().orEmpty()
                fun selectVisit(stop: JSONObject) {
                    selected = stop
                    pin = MapPin(stop.getString("id"))
                }
                val index = stops.indexOfFirst { it.getString("id") == selected?.getString("id") }
                val visit = stops.getOrNull(index)
                TripMapPanel(map, Modifier.at(24,74,642,400), focus = visit, preferredPhoto = lastViewed?.photoId, loadPhoto = { trips.photo(id, it) }) { tapped ->
                    selected = stops.find { it.getString("id") == tapped.visitId }
                    pin = tapped
                    if (selected == null) showPhotos = true
                }
                Column(Modifier.at(682,74,322,400).background(C.Card,RoundedCornerShape(16.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (visit == null) {
                        T("목록", 19, bold=true)
                        if (stops.isEmpty()) T("등록된 방문지가 없어요.", 14, C.Muted)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(stops) { v ->
                                val count = photos.count { it.optString("visitId") == v.getString("id") }
                                Row(Modifier.fillMaxWidth().background(C.Base,RoundedCornerShape(12.dp)).tap {
                                    selectVisit(v)
                                }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val cover = photos.firstOrNull { it.optString("visitId")==v.getString("id") }?.getString("photoId")
                                    if (cover != null) TravelImage(Modifier.padding(end=8.dp).size(48.dp,40.dp),cover) { trips.photo(id,cover) }
                                    T("${v.optInt("visitOrder")}   ", 17, C.Green, true)
                                    T(v.getString("displayName"), 15, bold=true, modifier=Modifier.weight(1f), maxLines=2)
                                    T(if (v.optString("status") == "EXCLUDED") "제외됨" else "사진 ${count}장", 13, C.Muted)
                                }
                            }
                        }
                    } else {
                        val visitId = visit.getString("id")
                        val attached = remember(map, visitId) {
                            orderedPhotos(photos.filter { it.optString("visitId") == visitId }, listOf(visit))
                                .map { it.getString("photoId") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Btn("목록", Modifier.size(70.dp, 36.dp), BtnKind.SELECTION) { selected = null }
                            Spacer(Modifier.weight(1f))
                            VisitArrow(false, "이전 방문지", index > 0) { selectVisit(stops[index - 1]) }
                            T("${index + 1} / ${stops.size}", 14, C.Muted, true)
                            VisitArrow(true, "다음 방문지", index < stops.lastIndex) { selectVisit(stops[index + 1]) }
                        }
                        T(visit.getString("displayName"), 20, bold=true, maxLines=1)
                        T("도착 ${localTime(visit.optString("arrivedAt"))}   출발 ${localTime(visit.optString("departedAt"))}", 13, C.Muted)
                        key(visitId, attached) {
                            val pager = rememberPagerState(initialPage = attached.indexOf(pin?.photoId).coerceAtLeast(0)) { attached.size }
                            LaunchedEffect(showPhotos, pin) {
                                val page = attached.indexOf(pin?.photoId)
                                if (!showPhotos && page >= 0) pager.scrollToPage(page)
                            }
                            fun openPhoto(page: Int) {
                                pin = MapPin(visitId, attached.getOrNull(page))
                                showPhotos = true
                            }
                            if (attached.isNotEmpty()) {
                                Box(Modifier.fillMaxWidth().height(134.dp)) {
                                    HorizontalPager(state = pager, pageSpacing = 6.dp, modifier = Modifier.fillMaxSize()) { page ->
                                        val photoId = attached[page]
                                        TravelImage(Modifier.fillMaxSize().tap { openPhoto(page) }, photoId) {
                                            trips.photo(id, photoId)
                                        }
                                    }
                                    if (attached.size > 1) {
                                        T("${pager.currentPage + 1} / ${attached.size}", 12, C.Text, true,
                                            Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                                .background(C.Cluster.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                                                .padding(horizontal = 9.dp, vertical = 4.dp))
                                    }
                                }
                            }
                            Btn(if (attached.isEmpty()) "사진 추가" else "사진 ${attached.size}장 보기",
                                Modifier.fillMaxWidth().height(40.dp)) { openPhoto(pager.currentPage) }
                        }
                        if (completed) Btn("방문지 수정", Modifier.fillMaxWidth().height(38.dp), BtnKind.SELECTION) {
                            editor = VisitDraft(id,visit.getString("id"),visit.getString("displayName"),visit.getString("arrivedAt"),
                                visit.getDouble("latitude").toString(),visit.getDouble("longitude").toString(),
                                visit.optString("departedAt").takeUnless { visit.isNull("departedAt") },visit.optString("status")=="EXCLUDED")
                            selected = null
                        }
                    }
                }
            }
        }
    }
    BackHandler(menu || confirmEnd || confirmStart) {
        when {
            menu -> menu = false
            confirmEnd -> confirmEnd = false
            else -> confirmStart = false
        }
    }
    if (menu) Modal(42,470,left=368,width=620,onDismiss={menu=false}) {
        T("여행 기록",24,bold=true,modifier=Modifier.at(24,20))
        LazyColumn(Modifier.at(24,74,570,310),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(trips.trips) { item ->
                Row(
                    Modifier.fillMaxWidth().height(48.dp).tap {
                        trips.openTrip(item.getString("id")) { navigate(Tab.MAP); menu = false }
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    T(localTime(item.getString("startedAt")), 14, C.Muted, modifier = Modifier.width(112.dp))
                    T(item.displayTitle(), 15, bold = true, maxLines = 1)
                }
            }
        }
        Btn("닫기",Modifier.at(456,400,138,44)) { menu=false }
    }
    if (showPhotos && map != null && trip != null) {
        PhotoPanel(trips, map, trip, pin) { viewed ->
            showPhotos = false
            if (viewed != null && tab == Tab.MAP) {
                lastViewed = viewed
                val target = trips.visits.ifEmpty { map.getJSONArray("visits").objects() }
                    .find { it.getString("id") == viewed.visitId }
                if (target != null) {
                    selected = target
                    pin = viewed
                }
            }
        }
    }
    if (confirmStart) Modal(140,245,onDismiss={confirmStart=false}) {
        ModalHeader("새 여행을 시작할까요?", "이동 경로와 주행 거리를 기록해요.", "주행 중에는 기록 화면으로 전환돼요.")
        Btn("취소",Modifier.at(24,170,204,48),BtnKind.CARD) { confirmStart=false }
        Btn("기록 시작",Modifier.at(238,170,204,48)) { confirmStart=false; trips.start() }
    }
    if (confirmEnd) Modal(140, 245, onDismiss = { confirmEnd = false }) {
        ModalHeader("여행을 마칠까요?")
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
    var picking by remember(draft) { mutableStateOf(draft.isNew) }
    val map = trips.tripMap
    if (picking && map != null) {
        val point = remember(lat, lon) {
            if (lat.isNotBlank() && lon.isNotBlank()) LatLng.from(lat.toDouble(), lon.toDouble())
            else if (map.getJSONArray("track").length() == 0 && map.getJSONArray("visits").length() == 0)
                trips.currentLocation?.let { LatLng.from(it.latitude, it.longitude) }
            else null
        }
        val cancel = { if (lat.isBlank()) dismiss() else picking = false }
        ComposeDialog(onDismissRequest = cancel) {
            Column(Modifier.fillMaxWidth().background(C.Card).padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    T("지도를 움직여 핀을 맞춰 주세요", 15, bold = true)
                    Btn("취소", Modifier.width(64.dp).height(32.dp), BtnKind.SELECTION, onClick = cancel)
                }
                TripMapPanel(map, Modifier.fillMaxWidth().weight(1f), initialPoint = point, onPick = {
                    lat = it.latitude.toString()
                    lon = it.longitude.toString()
                    picking = false
                })
            }
        }
        return
    }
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
                TimeChoice("도착",arrival, draft.arrival) { arrival = it }
                TimeChoice("출발",departure, arrival) { departure = it }
                Btn(if (lat.isBlank()) "지도에서 위치 지정" else "지도에서 위치 변경",
                    Modifier.fillMaxWidth().height(42.dp), BtnKind.SELECTION) { picking = true }
            }
            if (inputError) T("이름, 시각과 방문 위치를 확인해 주세요.", 13, C.Text)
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
                        || arrivedAt?.isBefore(OffsetDateTime.parse(map?.getJSONObject("trip")?.getString("startedAt") ?: draft.arrival)) == true
                        || (departedAt ?: arrivedAt)?.isAfter(OffsetDateTime.parse(map?.getJSONObject("trip")?.getString("endedAt") ?: draft.arrival)) == true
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

internal fun localTime(value: String) = runCatching {
    OffsetDateTime.parse(value).atZoneSameInstant(calendarZone).format(java.time.format.DateTimeFormatter.ofPattern("MM.dd HH:mm"))
}.getOrDefault("미정")

@Composable
private fun TimeChoice(label: String, value: String, fallback: String, set: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Btn("$label   ${localTime(value)}",Modifier.weight(1f).height(44.dp),BtnKind.SELECTION) {
            val t = OffsetDateTime.parse(value.ifBlank { fallback }).atZoneSameInstant(calendarZone)
            android.app.DatePickerDialog(context, { _, year, month, day ->
                android.app.TimePickerDialog(context, { _, hour, minute ->
                    set(java.time.LocalDateTime.of(year,month+1,day,hour,minute).atZone(calendarZone).toOffsetDateTime().toString())
                }, t.hour,t.minute,true).show()
            },t.year,t.monthValue-1,t.dayOfMonth).show()
        }
        if (label=="출발" && value.isNotBlank()) Btn("지우기",Modifier.size(72.dp,44.dp),BtnKind.CARD) { set("") }
    }
}

@Composable
internal fun VisitArrow(forward: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp, 40.dp)
            .background(if (enabled) C.Selection else C.Base, RoundedCornerShape(12.dp))
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(20.dp)) {
            val color = if (enabled) C.Text else C.Muted.copy(alpha = 0.4f)
            val dx = if (forward) 3.dp.toPx() else -3.dp.toPx()
            val dy = 6.dp.toPx()
            val tip = center + Offset(dx, 0f)
            for (y in listOf(-dy, dy)) {
                drawLine(color, center + Offset(-dx, y), tip, 2.6.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}
