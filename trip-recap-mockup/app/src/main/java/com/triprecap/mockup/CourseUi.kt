package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun TravelImage(modifier: Modifier, key: String, load: suspend () -> Bitmap) {
    var bitmap by remember(key) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        try { bitmap = load() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(C.Selection), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it.asImageBitmap(), "여행 사진", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: T(if (failed) "사진이 없어요" else "불러오는 중…", 13)
    }
}

internal fun distanceText(meters: Long): String =
    String.format(java.util.Locale.ROOT, "%.1f km", meters / 1000.0)

internal fun durationText(seconds: Long) = listOfNotNull(
    (seconds / 3600).takeIf { it > 0 }?.let { "${it}시간" },
    "${seconds / 60 % 60}분"
).joinToString(" ")

@Composable
internal fun TripStats(meters: Long, seconds: Long, stops: Int?, photos: Int? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val stats = listOfNotNull("거리" to distanceText(meters), "주행" to durationText(seconds),
            stops?.takeIf { it > 0 || photos != null }?.let { "방문" to "${it}곳" }, photos?.let { "사진" to "${it}장" })
        stats.forEach { (label, value) ->
            Column(Modifier.weight(if (label == "주행") 1.6f else 1f).background(C.Base, RoundedCornerShape(10.dp)).padding(9.dp)) {
                T(label, 12, C.Muted)
                T(value, 16, C.Green, true)
            }
        }
    }
}

@Composable
internal fun rememberCourse(trips: ConnectedTrips, post: JSONObject, includeTrack: Boolean = true): JSONObject? {
    var result by remember(post) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(post) {
        try { result = trips.course(post.getString("postId"), includeTrack) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { result = JSONObject().put("error", true) }
    }
    return result?.takeUnless { it.has("error") }
}

@Composable
internal fun CourseCard(trips: ConnectedTrips, post: JSONObject, open: () -> Unit) {
    val course = rememberCourse(trips, post, includeTrack = false)
    Column(Modifier.size(316.dp, 378.dp).clip(RoundedCornerShape(18.dp)).background(C.Card).tap(open)) {
        CourseMedia(trips, post, course, Modifier.fillMaxWidth().height(192.dp), true)
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            T(post.getString("title"), 21, bold = true, maxLines = 1)
            T("${if (post.getBoolean("mine")) "내 글" else course?.optString("author") ?: "여행자"}   ·   ${post.timestamp()}", 13, C.Muted)
            T(post.stats(), 15)
            Btn("리캡 보기    ›", Modifier.fillMaxWidth().height(42.dp), BtnKind.SELECTION, onClick = open)
        }
    }
}

@Composable
internal fun CourseMedia(trips: ConnectedTrips, post: JSONObject, course: JSONObject?, modifier: Modifier, card: Boolean = false) {
    val stops = course?.optJSONArray("stops")?.objects().orEmpty()
    val images = course?.optJSONArray("images")
    val count = images?.length() ?: 0
    var index by remember(course) { mutableIntStateOf(0) }
    val track = course?.optJSONArray("track")
    val hasTrack = track != null && track.length() > 0
    val hasMap = !card && (stops.isNotEmpty() || hasTrack)
    val pages = count + if (hasMap) 1 else 0
    val id = post.getString("postId")
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(C.Selection)) {
        val body = Modifier.fillMaxWidth().weight(1f)
        when {
            hasMap && index == 0 -> {
                val map = remember(course) {
                    val pins = JSONArray()
                    stops.forEachIndexed { i, point -> pins.put(JSONObject(point.toString()).put("id", i.toString())) }
                    JSONObject().put("visits", pins).put("track", track ?: JSONArray())
                }
                TripMapPanel(map, body)
            }
            count > 0 -> {
                val image = images!!.getString(index - if (hasMap) 1 else 0)
                TravelImage(body, image) { trips.publicPhoto(id, image) }
            }
            else -> Column(body.padding(22.dp), verticalArrangement = Arrangement.Center) {
                GuriFace(Modifier.size(66.dp))
                T(if (card) post.getString("summary") else "공개된 지도와 사진이 없어요", 16, bold = true, maxLines = 2)
                if (!card && post.optBoolean("mine")) T("공개한 장소와 사진만 다른 사람에게 표시돼요.",14,C.Muted)
            }
        }
        if (!card && pages > 1) Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Btn("‹", Modifier.size(56.dp, 36.dp)) { index = (index + pages - 1) % pages }
            T(if (hasMap && index == 0) (if (hasTrack) "주행 경로" else "공개 방문지") else "사진 ${index + if (hasMap) 0 else 1} / $count", 14)
            Btn("›", Modifier.size(56.dp, 36.dp)) { index = (index + 1) % pages }
        }
    }
}

@Composable
private fun CourseReaction(trips: ConnectedTrips, id: String, save: Boolean, initial: JSONObject) {
    var state by remember(initial) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val active = state.getBoolean("active")
    val label = if (save) "저장" else "가보고 싶구리"
    Btn(if (failed) "다시 시도" else "$label ${state.getLong("total")}", Modifier.size(if (save) 104.dp else 150.dp, 44.dp),
        if (active) BtnKind.GREEN else BtnKind.SELECTION) {
        if (!busy) {
            busy = true
            scope.launch {
                try { state = trips.react(id, save, !active); failed = false }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }
    }
}

@Composable
internal fun CourseActions(trips: ConnectedTrips, id: String, course: JSONObject) {
    val stops = course.getJSONArray("stops").objects()
    var confirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CourseReaction(trips, id, false, course.getJSONObject("likes"))
        CourseReaction(trips, id, true, course.getJSONObject("saves"))
        if (stops.isNotEmpty()) Btn("이 코스로 출발", Modifier.size(164.dp, 44.dp)) { confirm = true }
    }
    if (confirm) androidx.compose.ui.window.Dialog(onDismissRequest = { confirm = false }) {
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var selected by remember { mutableStateOf((0 until stops.lastIndex).take(2).toSet()) }
        Column(Modifier.background(C.Card, RoundedCornerShape(18.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("차량 내비로 코스 가져오기", 21, bold = true)
            T("현재 위치에서 출발해요. 경유지는 최대 2곳까지 선택할 수 있어요.", 14, C.Muted)
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                stops.dropLast(1).forEachIndexed { i, stop ->
                    val checked = i in selected
                    Btn("${if (checked) "✓" else "○"}   ${stop.getString("name")}", Modifier.fillMaxWidth().height(40.dp),
                        if (checked) BtnKind.SELECTION else BtnKind.DARK) {
                        if (!busy) {
                            error = null
                            when {
                                checked -> selected = selected - i
                                selected.size < 2 -> selected = selected + i
                                else -> error = "선택한 경유지 한 곳을 먼저 해제해 주세요."
                            }
                        }
                    }
                }
            }
            T("목적지   ${stops.last().getString("name")}", 16, C.Green, bold=true)
            error?.let { T(it,14,C.Yellow) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("닫기", Modifier.size(90.dp, 44.dp), BtnKind.SELECTION) { confirm = false }
                Btn(if (busy) "요청 중…" else "차량 내비로 보내기", Modifier.size(164.dp,44.dp)) {
                    if (!busy) {
                        busy = true
                        error = null
                        val route = stops.filterIndexed { i, _ -> i in selected || i == stops.lastIndex }
                        scope.launch {
                            try {
                                error = sendPleosCourse(context,route)
                                if (error == null) confirm = false
                            } finally { busy = false }
                        }
                    }
                }
            }
        }
    }
}
