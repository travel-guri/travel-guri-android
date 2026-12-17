package com.triprecap.mockup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val PAGE_SIZE = 5
private val publicationTime = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(calendarZone)

private fun JSONObject.timestamp() = publicationTime.format(Instant.parse(getString("publishedAt")))
private fun JSONObject.stats(): String {
    val seconds = getLong("drivingDurationSec")
    return "${getLong("distanceM") / 1000.0} km  ·  주행 ${seconds / 60}분 ${seconds % 60}초"
}

@Composable
internal fun ShareRecap(trips: ConnectedTrips, id: String, revision: Long) {
    var confirm by remember(revision) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember(revision) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("제목, 요약, 거리, 주행 시간, 게시 시각이 등록된 모든 기기에 공개됩니다. 다시 공유하면 기존 글이 갱신됩니다.", 15, C.Muted)
        if (message.isNotEmpty()) T(message, 16, C.Green)
        when {
            busy -> T("공유 중…", 16)
            confirm -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Btn("취소", Modifier.width(130.dp).height(44.dp), BtnKind.SELECTION) { confirm = false }
                Btn("공개 확인", Modifier.width(170.dp).height(44.dp)) {
                    if (busy) return@Btn
                    busy = true
                    confirm = false
                    scope.launch {
                        message = try {
                            trips.share(id, revision)
                            "공유 완료 · 게시판의 내 글에서 해제할 수 있어요."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if ((e as? TravelApiError)?.status == 409) "기록이 변경됐어요. 새로고침 후 다시 확인해 주세요."
                            else "공유 결과를 확인하지 못했어요. 게시판을 확인해 주세요."
                        } finally {
                            busy = false
                        }
                    }
                }
            }
            else -> Btn("게시판에 공유", Modifier.width(200.dp).height(44.dp)) {
                message = ""
                confirm = true
            }
        }
    }
}

@Composable
internal fun BoxScope.ConnectedBoard(trips: ConnectedTrips, close: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("") }
    Box(Modifier.at(172, 0, 1028, 560).background(C.Base)) {
        T(if (selected == null) "여행 게시판 · 최신순" else "공유된 여행", 23, C.Green, true, Modifier.at(24, 20))
        Btn("새로고침", Modifier.at(716, 14, 132, 42), BtnKind.SELECTION) { notice = ""; refresh++ }
        Btn(if (selected == null) "여행 기록" else "목록", Modifier.at(860, 14, 144, 42), BtnKind.SELECTION) {
            if (selected == null) close() else { selected = null; notice = "" }
        }
        key(page, selected, refresh) {
            val id = selected
            var loading by remember { mutableStateOf(true) }
            var posts by remember { mutableStateOf(emptyList<JSONObject>()) }
            var detail by remember { mutableStateOf<JSONObject?>(null) }
            var error by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                try {
                    if (id == null) {
                        posts = trips.posts(PAGE_SIZE + 1, page * PAGE_SIZE)
                        if (posts.isEmpty() && page > 0) page--
                    } else detail = trips.post(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = if ((e as? TravelApiError)?.status == 404) "더 이상 공개되지 않는 글입니다."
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
                    if (posts.isEmpty()) T("아직 공유된 여행이 없어요.", 18, C.Muted, modifier = Modifier.at(24, 112))
                    LazyColumn(Modifier.at(24, 86, 980, 382), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(posts.take(PAGE_SIZE)) { post ->
                            Box(Modifier.fillMaxWidth().height(68.dp).background(C.Card, RoundedCornerShape(12.dp))
                                .tap { selected = post.getString("postId"); notice = "" }) {
                                T(post.getString("title"), 18, bold = true, modifier = Modifier.at(16, 8, 570, 26), maxLines = 1)
                                T(post.stats(), 14, C.Muted, modifier = Modifier.at(16, 38))
                                T(post.timestamp(), 15, C.Muted, modifier = Modifier.at(708, 24))
                                T(if (post.getBoolean("mine")) "내 글  ›" else "보기  ›", 16, C.Green, true, Modifier.at(896, 23))
                            }
                        }
                    }
                    if (page > 0) Btn("이전", Modifier.at(324, 484, 116, 44), BtnKind.SELECTION) { notice = ""; page-- }
                    T("${page + 1} 페이지", 16, modifier = Modifier.at(478, 496))
                    if (posts.size > PAGE_SIZE) Btn("다음", Modifier.at(584, 484, 116, 44)) { notice = ""; page++ }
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
    LazyColumn(Modifier.at(24, 88, 980, 442).background(C.Card, RoundedCornerShape(16.dp)).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { T("게시 ${post.timestamp()}", 16, C.Muted) }
        item { T(post.getString("title"), 28, bold = true) }
        item { T(post.stats(), 21, C.Green, true) }
        item { T(post.getString("summary"), 19) }
        if (post.getBoolean("mine")) item {
            if (error) T("공유 해제 결과를 확인하지 못했어요. 새로고침해 주세요.", 16)
            when {
                busy -> T("해제 중…", 16)
                !confirm -> Btn("공유 해제", Modifier.width(160.dp).height(46.dp), BtnKind.SELECTION) { confirm = true }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    T("게시판에서 이 글을 내릴까요?", 17, modifier = Modifier.padding(top = 10.dp))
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
