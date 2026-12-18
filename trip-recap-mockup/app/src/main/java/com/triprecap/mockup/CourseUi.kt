package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
            Column(Modifier.weight(if (photos == null && label == "주행") 1.6f else 1f).background(C.Base, RoundedCornerShape(10.dp)).padding(9.dp)) {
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
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T(post.displayTitle(), 21, bold = true, maxLines = 1)
            T(post.stats(), 14, C.Muted, maxLines = 1)
            Row(Modifier.height(36.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (course != null) {
                    val id = post.getString("postId")
                    CourseReaction(trips, id, false, course.getJSONObject("likes"), true)
                    CourseReaction(trips, id, true, course.getJSONObject("saves"), true)
                } else T("반응 불러오는 중", 13, C.Muted)
            }
            Btn("리캡 보기    ›", Modifier.fillMaxWidth().height(42.dp), BtnKind.SELECTION, onClick = open)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CourseMedia(trips: ConnectedTrips, post: JSONObject, course: JSONObject?, modifier: Modifier, card: Boolean = false,
                         selectedStop: Int? = null) {
    val sample = samplePost(post)
    if (sample != null && card) {
        Img(sample.photo, modifier.clip(RoundedCornerShape(16.dp)), crop = true)
        return
    }
    val stops = course?.optJSONArray("stops")?.objects().orEmpty()
    val focus = selectedStop?.let(stops::getOrNull)
    val images = if (focus == null) course?.optJSONArray("images") else focus.optJSONArray("images")
    val count = images?.length() ?: 0
    val track = course?.optJSONArray("track")
    val hasTrack = track != null && track.length() > 0
    val hasMap = !card && (stops.isNotEmpty() || hasTrack)
    val pages = count + if (hasMap) 1 else 0
    val id = post.getString("postId")
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(C.Selection)) {
        val body = Modifier.fillMaxWidth().weight(1f)
        if (pages == 0) {
            Column(body.padding(22.dp), verticalArrangement = Arrangement.Center) {
                GuriFace(Modifier.size(66.dp))
                T(if (card) post.getString("summary") else "공개된 지도와 사진이 없어요", 16, bold = true, maxLines = 2)
                if (!card && post.optBoolean("mine")) T("공개한 장소와 사진만 다른 사람에게 표시돼요.",14,C.Muted)
            }
        } else if (card) {
            val image = images!!.getString(0)
            TravelImage(body, image) { trips.publicPhoto(id, image) }
        } else key(id, course, selectedStop) {
            val pager = rememberPagerState { pages }
            val scope = rememberCoroutineScope()
            val index = pager.currentPage
            val firstPhoto = if (hasMap) 1 else 0
            HorizontalPager(
                state = pager, modifier = body, pageSpacing = 6.dp,
                userScrollEnabled = !hasMap || pager.settledPage != 0
            ) { page ->
                if (hasMap && page == 0) {
                    if (sample != null) {
                        ExampleMapViewport(sample, selectedStop)
                    } else {
                        val map = remember(course) {
                            val pins = JSONArray()
                            stops.forEachIndexed { i, point ->
                                pins.put(JSONObject(point.toString()).put("id", i.toString()))
                            }
                            JSONObject().put("visits", pins).put("track", track ?: JSONArray())
                        }
                        TripMapPanel(map, Modifier.fillMaxSize(), focus = focus)
                    }
                } else {
                    val image = images!!.getString(page - firstPhoto)
                    if (sample != null) Img(sample.photo, Modifier.fillMaxSize(), crop = true)
                    else TravelImage(Modifier.fillMaxSize(), image) { trips.publicPhoto(id, image) }
                }
            }
            if (focus != null && index == 0) {
                if (count == 0) {
                    T("이 방문지에 공개된 사진이 없어요", 14, C.Muted,
                        modifier = Modifier.fillMaxWidth().background(C.Card).padding(14.dp))
                } else {
                    LazyRow(Modifier.fillMaxWidth().background(C.Card).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(count) { i ->
                            val image = images!!.getString(i)
                            val tile = Modifier.size(84.dp, 52.dp).clip(RoundedCornerShape(10.dp))
                                .tap { scope.launch { pager.scrollToPage(i + firstPhoto) } }
                            if (sample != null) Img(sample.photo, tile, crop = true)
                            else TravelImage(tile, image) { trips.publicPhoto(id, image) }
                        }
                    }
                }
            }
            if (pages > 1) {
                fun move(delta: Int) {
                    if (pager.isScrollInProgress) return
                    val target = (index + delta + pages) % pages
                    scope.launch {
                        if (kotlin.math.abs(target - index) == 1) pager.animateScrollToPage(target)
                        else pager.scrollToPage(target)
                    }
                }
                Row(Modifier.fillMaxWidth().background(C.Card).padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    VisitArrow(false, "이전 지도 또는 사진", true) { move(-1) }
                    T(if (hasMap && index == 0) (focus?.getString("name") ?: if (hasTrack || sample != null) "주행 경로" else "공개 방문지")
                        else "사진 ${index - firstPhoto + 1} / $count", 14)
                    VisitArrow(true, "다음 지도 또는 사진", true) { move(1) }
                }
            }
        }
    }
}

@Composable
private fun CourseReaction(trips: ConnectedTrips, id: String, save: Boolean, initial: JSONObject, compact: Boolean = false) {
    var state by remember(initial) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val active = state.getBoolean("active")
    val label = if (save) "저장" else "떠나고싶구리"
    val width = if (save) 94 else 144
    Row(
        Modifier.size(width.dp, if (compact) 34.dp else 38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) C.Selection else C.Base)
            .tap {
                if (!busy) {
                    busy = true
                    scope.launch {
                        try { state = trips.react(id, save, !active); failed = false }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed = true }
                        finally { busy = false }
                    }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(if (save) BOOKMARK else THUMB, if (!save || active) C.Green else C.Text, if (compact) 15 else 16)
        T(if (failed) "다시 시도" else "$label ${state.getLong("total")}",
            if (compact) 12 else 13, if (active) C.Green else C.Text, true, maxLines = 1)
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
        if (stops.isNotEmpty() && stops.all { it.has("latitude") && it.has("longitude") }) Btn("이 코스로 출발", Modifier.size(156.dp, 38.dp)) { confirm = true }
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

@Composable
private fun ExampleMapViewport(sample: BoardPost, selected: Int?) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(C.Base)) {
        val pin = selected?.let(sample.pins::getOrNull)
        val zoom = if (pin == null) minOf(maxWidth.value / 330, maxHeight.value / 430) else 1.65f
        val dx = if (pin == null) (maxWidth.value - 330 * zoom) / 2
            else (maxWidth.value / 2 - (pin.first + 11) * zoom).coerceIn(maxWidth.value - 330 * zoom, 0f)
        val dy = if (pin == null) (maxHeight.value - 430 * zoom) / 2
            else (maxHeight.value / 2 - (pin.second + 11) * zoom).coerceIn(maxHeight.value - 430 * zoom, 0f)
        ExampleMap(sample, Modifier.at(dx, dy, 330, 430).graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            scaleX = zoom
            scaleY = zoom
        }, showOverlay = false)
        T("© OpenStreetMap contributors", 10, modifier = Modifier.align(Alignment.BottomStart).background(C.Base))
    }
}
