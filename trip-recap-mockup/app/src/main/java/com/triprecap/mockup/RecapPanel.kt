package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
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
    val cover = recap?.takeUnless { it.isNull("coverPhotoId") }?.getString("coverPhotoId")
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
        val previous = if (published && (busy || failed || error)) " · 이전 기록 표시 중" else ""
        T("여행 리캡 · $label$previous", 22, C.Green, true, Modifier.at(24, 22))
        if (!busy) Btn(if (failed && !error) "다시 생성" else "새로고침",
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
            val all = trips.tripMap?.optJSONArray("photos")?.objects().orEmpty()
            Btn("사진 더 추가", Modifier.at(24,404,360,46), BtnKind.SELECTION) { photos(null) }
            LazyColumn(Modifier.at(404, 76, 546, 378), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { T(recap.getString("title"), 26, bold = true) }
                item { T("${time("startedAt")} – ${time("endedAt")}", 16, C.Muted) }
                item { TripStats(meters, seconds, stops.size, all.size) }
                item { T("방문 순서대로 본 여행", 16, bold=true) }
                item {
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        items(stops.size) { index ->
                            val stop = stops[index]
                            val key = stop.getString("id")
                            val matches = all.filter { it.optString("visitId") == key }
                            Column(Modifier.width(166.dp).tap { photos(MapPin(key)) }) {
                                val photo = matches.firstOrNull()?.getString("photoId")
                                val tile = Modifier.size(166.dp,78.dp)
                                if (photo == null) Box(tile.background(C.Base,RoundedCornerShape(12.dp)), contentAlignment=androidx.compose.ui.Alignment.Center) { T("사진 추가  +",13,C.Green) }
                                else TravelImage(tile,photo) { trips.photo(id,photo) }
                                T("${index+1} · ${stop.getString("displayName")} (${matches.size})", 14, maxLines=1)
                            }
                        }
                    }
                }
                if (!busy && !error && recap.optString("status") == "READY") {
                    item { ShareRecap(trips, id, recap.getLong("publishedRevision"), opened) }
                }
                item { T(recap.getString("summary"), 15, C.Muted) }
                val highlights = recap.getJSONArray("highlights")
                items(highlights.length()) { i ->
                    val stop = highlights.getJSONObject(i)
                    T("${stop.getString("title")}  ·  ${stop.getString("description")}", 14)
                }
            }
        } else if (busy) {
            trips.tripMap?.let { TripMapPanel(it, Modifier.at(24,76,480,364)) }
            T("여행의 순간을 모으고 있어요", 22, bold=true, modifier=Modifier.at(540,210))
        } else T("리캡을 준비하지 못했어요. 다시 시도해 주세요.",18,modifier=Modifier.at(24,112))
    }
}
