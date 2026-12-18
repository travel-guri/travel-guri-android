package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun BoxScope.RecapPanel(trips: ConnectedTrips, id: String, photos: (MapPin?) -> Unit, opened: (String) -> Unit, close: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var retry by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(refresh, trips.tripMap) {
        busy = true
        error = false
        try {
            val requestRetry = retry
            retry = false
            data = trips.recap(id, requestRetry)
            while (data?.optString("status") == "PENDING") {
                delay(2000)
                data = trips.recap(id, false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        } finally {
            busy = false
        }
    }
    val recap = data
    val published = recap != null && !recap.isNull("publishedRevision")
    val failed = recap?.optString("status") == "FAILED"
    val visiblePhotos = trips.tripMap?.optJSONArray("photos")?.objects().orEmpty()
    val cover = recap?.optString("coverPhotoId")?.takeIf { id -> visiblePhotos.any { it.getString("photoId") == id } }
        ?: visiblePhotos.firstOrNull()?.getString("photoId")
    var image by remember(cover, refresh) { mutableStateOf<Bitmap?>(null) }
    var imageError by remember(cover, refresh) { mutableStateOf(false) }
    LaunchedEffect(cover, refresh) {
        if (cover != null) try {
            image = trips.photo(id, cover)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            imageError = true
        }
    }
    Box(Modifier.at(196, 70, 980, 474).background(C.Card, RoundedCornerShape(16.dp))) {
        val label = when {
            error -> "불러오기 실패"
            failed -> "생성 실패"
            busy -> if (published) "갱신 중" else "준비 중"
            else -> "완성"
        }
        if (!published) {
            T(label, 18, C.Green, true, Modifier.at(24, 22))
        } else if (busy || failed || error) {
            T("$label (이전 기록 표시 중)", 14, C.Muted, modifier = Modifier.at(406, 26))
        } else if (recap.optString("status") == "READY") {
            ShareRecap(trips, id, recap.getLong("publishedRevision"), opened)
        }
        if (!busy && (failed || error)) Btn(if (failed && !error) "다시 생성" else "다시 시도",
            Modifier.at(686, 14, 136, 42), BtnKind.SELECTION) {
            retry = failed && !error
            refresh++
        }
        Btn("닫기", Modifier.at(840, 14, 110, 42), BtnKind.SELECTION, onClick = close)
        if (published) {
            val bitmap = image
            if (bitmap != null) Image(bitmap.asImageBitmap(), "대표 사진", Modifier.at(24, 80, 360, 310).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
            else T(when {
                cover == null -> "등록된 사진이 없어요"
                imageError -> "사진을 불러오지 못했어요"
                else -> "사진을 불러오는 중"
            }, 18, C.Muted, modifier = Modifier.at(80, 264))
            val format = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(calendarZone)
            fun time(field: String) = format.format(Instant.parse(recap.getString(field)))
            val seconds = recap.getLong("drivingDurationSec")
            val meters = recap.getLong("distanceM")
            val stops = trips.visits.filter { it.optString("status") == "ACCEPTED" }
            val all = remember(trips.tripMap, stops) {
                orderedPhotos(trips.tripMap?.optJSONArray("photos")?.objects().orEmpty(), stops)
            }
            val groups = all.groupBy { photo ->
                stops.indexOfFirst { it.getString("id") == photo.optString("visitId") }
            }
            Column(Modifier.at(24, 10, 360, 64)) {
                T(recap.displayTitle(), 24, bold = true, maxLines = 1)
                T("${time("startedAt")} – ${time("endedAt")}", 14, C.Muted, maxLines = 1)
            }
            Btn("사진 더 추가", Modifier.at(24,404,360,46), BtnKind.SELECTION) { photos(null) }
            LazyColumn(Modifier.at(404, 80, 546, 374), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { TripStats(meters, seconds, stops.size, all.size) }
                item { T("방문 순서대로 본 여행", 16, bold=true) }
                fun androidx.compose.foundation.lazy.LazyListScope.gallery(index: Int, name: String) {
                    val entries = groups[index].orEmpty()
                    item {
                        Column(
                            Modifier.fillMaxWidth().background(C.Base, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            T("$name  (${entries.size}장)", 14, C.Text, true,
                                align = androidx.compose.ui.text.style.TextAlign.Center)
                            if (entries.isEmpty()) {
                                T("사진 추가  +", 14, C.Green, modifier = Modifier.tap {
                                    photos(MapPin(stops[index].getString("id")))
                                }.padding(horizontal = 12.dp, vertical = 4.dp))
                            }
                            entries.chunked(6).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    row.forEach { entry ->
                                        val photoId = entry.getString("photoId")
                                        TravelImage(Modifier.size(82.dp, 52.dp).tap {
                                            photos(MapPin(null, photoId))
                                        }, photoId) { trips.photo(id, photoId) }
                                    }
                                }
                            }
                        }
                    }
                }
                stops.forEachIndexed { index, stop ->
                    gallery(index, "${index + 1}. ${stop.getString("displayName")}")
                }
                if (-1 in groups) gallery(-1, "기타 사진")
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 8.dp)
                            .background(C.Base, RoundedCornerShape(12.dp)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        T("여행 요약", 15, C.Green, true)
                        T("${stops.size}곳을 방문하고 사진 ${all.size}장을 남겼어요.", 16, bold = true)
                        if (stops.size > 1) {
                            T(stops.joinToString(" → ") { it.getString("displayName") }, 14, C.Muted)
                        }
                    }
                }
            }
        } else if (busy) {
            trips.tripMap?.let { TripMapPanel(it, Modifier.at(24,76,480,364)) }
            T("여행의 순간을 모으고 있어요", 22, bold=true, modifier=Modifier.at(540,210))
        } else T("리캡을 준비하지 못했어요. 다시 시도해 주세요.",18,modifier=Modifier.at(24,112))
    }
}
