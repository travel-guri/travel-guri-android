package com.triprecap.mockup

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
internal fun BoxScope.RecapPanel(trips: ConnectedTrips, id: String, close: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var retry by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(refresh) {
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
    Modal(18, 524, left = 198, width = 976, onDismiss = close) {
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
            if (bitmap != null) Image(bitmap.asImageBitmap(), "대표 사진", Modifier.at(24, 88, 394, 390))
            else T(when {
                cover == null -> "등록된 사진이 없어요"
                imageError -> "사진을 불러오지 못했어요"
                else -> "사진을 불러오는 중"
            }, 18, C.Muted, modifier = Modifier.at(80, 264))
            val format = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(calendarZone)
            fun time(field: String) = format.format(Instant.parse(recap.getString(field)))
            val seconds = recap.getLong("drivingDurationSec")
            val meters = recap.getLong("distanceM")
            val stops = recap.getJSONArray("highlights")
            LazyColumn(Modifier.at(446, 84, 500, 410), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { T(recap.getString("title"), 26, bold = true) }
                item { T("${time("startedAt")} – ${time("endedAt")}", 16, C.Muted) }
                item { T("${meters / 1000.0} km   ·   주행 ${seconds / 60}분 ${seconds % 60}초", 21, C.Green, true) }
                item { T(recap.getString("summary"), 18) }
                if (!busy && !error && recap.optString("status") == "READY") {
                    item { ShareRecap(trips, id, recap.getLong("publishedRevision")) }
                }
                items(stops.length()) { index ->
                    val stop = stops.getJSONObject(index)
                    T("${index + 1}. ${stop.getString("title")}  ·  ${stop.getString("description")}", 17)
                }
            }
        }
    }
}
