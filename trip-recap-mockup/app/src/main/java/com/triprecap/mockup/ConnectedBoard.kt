package com.triprecap.mockup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val PAGE_SIZE = 3
internal fun JSONObject.stats(): String {
    val seconds = getLong("drivingDurationSec")
    return "${distanceText(getLong("distanceM"))}   주행 ${durationText(seconds)}"
}

@Composable
internal fun BoxScope.ShareRecap(trips: ConnectedTrips, id: String, revision: Long, opened: (String) -> Unit) {
    var confirm by remember(revision) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember(revision) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        try { trips.progress(); available = true }
        catch (e: CancellationException) { throw e }
        catch (e: TravelApiError) { if (e.status == 404) available = false }
        catch (_: Exception) { message = "서버 연결을 확인해 주세요." }
    }
    var places by remember(revision) { mutableStateOf(setOf<String>()) }
    var pictures by remember(revision) { mutableStateOf(setOf<String>()) }
    Box(Modifier.at(400, 14, 422, 50)) {
        if (message.isNotEmpty()) T(message, 13, C.Muted, modifier = Modifier.width(236.dp), maxLines = 3)
        if (!confirm) Btn(if (busy) "공유 중…" else "게시판에 공유", Modifier.at(252, 0, 170, 42)) {
            if (!busy && available != null) confirm = true else message = "공개 범위를 확인할 수 없어요. 새로고침해 주세요."
        }
        if (confirm) androidx.compose.ui.window.Dialog(
            onDismissRequest = { confirm = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val visits = trips.visits.filter { it.optString("status") == "ACCEPTED" }
            val photos = trips.tripMap?.optJSONArray("photos")?.objects().orEmpty()
            val allVisits = visits.map { it.getString("id") }.toSet()
            val allPhotos = photos.map { it.getString("photoId") }.toSet()
            val hasTrack = trips.tripMap?.optJSONArray("track")?.objects().orEmpty().any {
                it.getJSONArray("points").length() > 0
            }
            var shareTrack by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth(0.86f).fillMaxHeight(0.94f)
                .background(C.Card, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    T("리캡을 공유할까요?", 20, bold = true)
                    if (available == true) {
                        val both = places == allVisits && pictures == allPhotos
                        Btn(if (both) "방문지와 사진 전체 해제" else "방문지와 사진 전체 선택",
                            Modifier.size(184.dp, 36.dp), BtnKind.SELECTION) {
                            places = if (both) emptySet() else allVisits
                            pictures = if (both) emptySet() else allPhotos
                        }
                    }
                }
                T("제목, 요약, 거리, 주행 시간, 게시 시각과 선택한 방문지 이름과 좌표 및 사진을 모든 등록 기기에 공개해요. 기존 글은 교체됩니다.", 13, C.Muted)
                if (available == true) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SelectionButton("방문지", allVisits, places) { places = it }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                items(visits) { visit ->
                                    val key = visit.getString("id")
                                    Btn((if (key in places) "✓  " else "") + visit.getString("displayName"),
                                        Modifier.fillMaxWidth().height(38.dp),
                                        if (key in places) BtnKind.GREEN else BtnKind.SELECTION) {
                                        places = if (key in places) places - key else places + key
                                    }
                                }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SelectionButton("사진", allPhotos, pictures) { pictures = it }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                items(photos) { photo ->
                                    val key = photo.getString("photoId")
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        TravelImage(Modifier.size(80.dp, 48.dp), key) { trips.photo(id, key) }
                                        Btn(if (key in pictures) "선택됨 ✓" else "사진 선택",
                                            Modifier.padding(start=8.dp).weight(1f).height(38.dp),
                                            if (key in pictures) BtnKind.GREEN else BtnKind.SELECTION) {
                                            pictures = if (key in pictures) pictures - key else pictures + key
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (hasTrack) Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Btn(if (shareTrack) "✓ 주행 경로 공개" else "○ 주행 경로 비공개",
                            Modifier.size(158.dp,38.dp), if (shareTrack) BtnKind.GREEN else BtnKind.DARK) {
                            shareTrack = !shareTrack
                        }
                        T("별도 동의 시 출발지와 도착지와 선택하지 않은 장소를 지나는 구간까지 전체 GPS 경로가 공개돼요.",
                            12, C.Muted, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Btn("취소", Modifier.weight(1f).height(42.dp), BtnKind.SELECTION) { confirm = false }
                Btn(if (shareTrack) "경로 포함 공개 확인" else "공개 확인", Modifier.weight(1f).height(42.dp)) {
                    if (busy) return@Btn
                    busy = true
                    confirm = false
                    scope.launch {
                        message = try {
                            val selection = if (!shareTrack && places.isEmpty() && pictures.isEmpty()) null else JSONObject()
                                .put("visits", org.json.JSONArray(places)).put("photos", org.json.JSONArray(pictures))
                                .put("shareTrack", shareTrack)
                            opened(trips.share(id, revision, selection).getString("postId"))
                            "공유했습니다. 게시글 상세 화면에서 해제할 수 있어요."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if ((e as? TravelApiError)?.status in listOf(404,405)) "장소와 사진 공유에는 서버 업데이트가 필요해요." else if ((e as? TravelApiError)?.status == 409) "기록이 변경됐어요. 새로고침 후 다시 확인해 주세요."
                            else "공유 결과를 확인하지 못했어요. 게시판을 확인해 주세요."
                        } finally {
                            busy = false
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun BoxScope.ConnectedBoard(trips: ConnectedTrips, initial: String?, close: () -> Unit) {
    var saved by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(initial) }
    androidx.activity.compose.BackHandler { if (selected != null) selected = null else close() }
    var refresh by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("") }
    Box(Modifier.at(172, 65, 1028, 495).background(C.Base)) {
        T(if (selected == null) "여행 리캡 게시판" else "공유된 여행", 23, C.Green, true, Modifier.at(24, 20))
        Btn("새로고침", Modifier.at(716, 14, 132, 42), BtnKind.SELECTION) { notice = ""; refresh++ }
        Btn(if (selected == null) "여행 기록" else "목록", Modifier.at(860, 14, 144, 42), BtnKind.SELECTION) {
            if (selected == null) close() else { selected = null; notice = "" }
        }
        if (selected == null) Btn(if (saved) "전체 보기" else "저장한 코스", Modifier.at(564,14,140,42), BtnKind.CARD) {
            saved = !saved
            page = 0
        }
        key(page, selected, refresh, saved) {
            val id = selected
            var loading by remember { mutableStateOf(true) }
            var posts by remember { mutableStateOf(emptyList<JSONObject>()) }
            var detail by remember { mutableStateOf<JSONObject?>(null) }
            var error by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                try {
                    if (id == null) {
                        if (saved) trips.progress()
                        posts = trips.posts(PAGE_SIZE + 1, page * PAGE_SIZE, saved)
                        if (posts.isEmpty() && page > 0) page--
                    } else detail = trips.post(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = if (saved && id == null) "저장한 코스 조회에는 업데이트된 서버가 필요해요." else if ((e as? TravelApiError)?.status == 404) "더 이상 공개되지 않는 글입니다."
                        else "불러오지 못했어요. 새로고침을 눌러 주세요."
                } finally {
                    loading = false
                }
            }
            when {
                loading -> T("불러오는 중…", 18, C.Muted, modifier = Modifier.at(24, 100))
                error.isNotEmpty() -> T(error, 18, modifier = Modifier.at(24, 100))
                id != null -> detail?.let { post ->
                    BoardDetail(trips, post) {
                        notice = "공유를 해제했습니다."
                        selected = null
                        page = 0
                    }
                }
                else -> {
                    T(notice, 15, C.Green, modifier = Modifier.at(24, 58))
                    if (posts.isEmpty()) T(if (saved) "저장한 코스가 없어요." else "아직 공유된 여행이 없어요.", 18, C.Muted, modifier = Modifier.at(24, 112))
                    Row(Modifier.at(24, 66, 980, 378), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        posts.take(PAGE_SIZE).forEach { post ->
                            CourseCard(trips, post) { selected = post.getString("postId"); notice = "" }
                        }
                    }
                    if (page > 0) Btn("이전", Modifier.at(324, 448, 116, 40), BtnKind.SELECTION) { notice = ""; page-- }
                    T("${page + 1} 페이지", 16, modifier = Modifier.at(478, 458))
                    if (posts.size > PAGE_SIZE) Btn("다음", Modifier.at(584, 448, 116, 40)) { notice = ""; page++ }
                }
            }
        }
    }
}

@Composable
private fun BoardDetail(trips: ConnectedTrips, post: JSONObject, removed: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val course = rememberCourse(trips, post)
    var selectedStop by remember(post) { mutableStateOf<Int?>(null) }
    val candidate = if (post.getBoolean("mine")) trips.trips.singleOrNull {
        it.optString("title") == post.optString("title") && it.optLong("totalDistanceM") == post.optLong("distanceM") &&
            it.optLong("drivingDurationSec") == post.optLong("drivingDurationSec")
    } else null
    var personal by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf(false) }
    val privateMap = personal
    if (privateMap != null && candidate != null) {
        TripMapPanel(privateMap, Modifier.at(24,68,452,404),loadPhoto={ trips.photo(candidate.getString("id"),it) })
    } else CourseMedia(trips, post, course, Modifier.at(24, 68, 452, 404), selectedStop = selectedStop)
    LazyColumn(Modifier.at(476, 68, 528, 404).background(C.Card, RoundedCornerShape(16.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                T(post.displayTitle(), 22, bold = true, modifier = Modifier.weight(1f), maxLines = 1)
                if (selectedStop != null && personal == null) Btn("전체 보기", Modifier.size(94.dp, 34.dp),
                    BtnKind.SELECTION) { selectedStop = null }
            }
        }
        item { TripStats(post.getLong("distanceM"), post.getLong("drivingDurationSec"), samplePost(post)?.places?.size ?: course?.getJSONArray("stops")?.length()) }
        item { T(post.getString("summary"), 14) }
        if (course != null && course.has("track")) item {
            val shared = course.getJSONArray("track").length() > 0
            T(if (shared) "기록된 주행 경로 공개" else "주행 경로 비공개", 13, C.Muted)
        }
        if (course != null) {
            val stops = course.getJSONArray("stops").objects()
            if (stops.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stops.forEachIndexed { i, stop ->
                        val active = selectedStop == i && personal == null
                        Row(
                            Modifier.fillMaxWidth().height(40.dp)
                                .background(if (active) C.Selection else C.Base, RoundedCornerShape(10.dp))
                                .tap {
                                    personal = null
                                    selectedStop = if (active) null else i
                                }.padding(horizontal = 14.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            T("${i + 1}", 16, C.Green, true, Modifier.width(28.dp))
                            T(stop.getString("name"), 15, bold = true, modifier = Modifier.weight(1f), maxLines = 1)
                            val count = stop.optJSONArray("images")?.length() ?: 0
                            T(if (count == 0) "사진 없음" else "사진 ${count}장", 13, if (active) C.Green else C.Muted)
                        }
                    }
                }
            }
            item { CourseActions(trips, post.getString("postId"), course) }
        }
        if (candidate != null) item {
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Btn(when {
                    loading -> "지도를 여는 중…"
                    privateMap == null -> "내 기기에서만 지도와 사진 보기"
                    else -> "공개 화면으로 돌아가기"
                }, Modifier.fillMaxWidth().height(44.dp)) {
                    if (privateMap != null) personal = null
                    else if (!loading) scope.launch {
                        loading = true
                        try { personal = trips.preview(candidate.getString("id")); previewError=false }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { previewError=true }
                        finally { loading=false }
                    }
                }
                if (previewError) T("지도를 열지 못했어요. 다시 시도해 주세요.",13)
                if (privateMap != null) {
                    T("나만 보는 방문 순서",14,C.Green,true)
                    T(privateMap.getJSONArray("visits").objects().filter { it.optString("status")=="ACCEPTED" }
                        .joinToString("   →   ") { it.getString("displayName") },14)
                }
            }
        }
        if (post.getBoolean("mine")) item {
            if (error) T("공유 해제 결과를 확인하지 못했어요. 새로고침해 주세요.", 16)
            when {
                busy -> T("해제 중…", 16)
                !confirm -> Btn("공유 해제", Modifier.width(160.dp).height(46.dp), BtnKind.SELECTION) { confirm = true }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    T("글을 내릴까요?", 15, modifier = Modifier.padding(top = 10.dp))
                    Btn("취소", Modifier.width(120.dp).height(46.dp), BtnKind.SELECTION) { confirm = false }
                    Btn("해제 확인", Modifier.width(140.dp).height(46.dp)) {
                        if (busy) return@Btn
                        busy = true
                        scope.launch {
                            try {
                                trips.unpublish(post.getString("postId"))
                                removed()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if ((e as? TravelApiError)?.status == 404) removed() else error = true
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionButton(label: String, all: Set<String>, selection: Set<String>, change: (Set<String>) -> Unit) {
    val checked = all.isNotEmpty() && selection == all
    Btn("$label ${selection.size}/${all.size}     ${if (checked) "전체 해제" else "전체 선택"}",
        Modifier.fillMaxWidth().height(34.dp), if (checked) BtnKind.GREEN else BtnKind.DARK, 13) {
        change(if (checked) emptySet() else all)
    }
}
