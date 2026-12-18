package com.triprecap.mockup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Tab(val label: String) { MAP("지도"), CALENDAR("캘린더"), RECAP("리캡"), CHARACTER("캐릭터"), BOARD("게시판") }

enum class Phase { NORMAL, GENERATING, DONE }

enum class Moment { RAIN, NIGHT }

sealed interface Dialog {
    data object NewTrip : Dialog
    data object EndTrip : Dialog
    data object PhotoQr : Dialog
    data class MapPlace(val index: Int) : Dialog
    data class CalendarTrip(val tripId: String) : Dialog
    data object ShareConfirm : Dialog
    data class RecapPlace(val index: Int) : Dialog
    data class RecapMoment(val moment: Moment) : Dialog
    data object NewItem : Dialog
    data class BoardPost(val index: Int) : Dialog
    data class WaypointsAdded(val index: Int) : Dialog
}

class AppState {
    var tab by mutableStateOf(Tab.MAP)
    var dialog by mutableStateOf<Dialog?>(null)
    var phase by mutableStateOf(Phase.NORMAL)

    var recording by mutableStateOf(false)

    var tripId by mutableStateOf("gangneung")

    var selectedPlace by mutableStateOf<Int?>(null)

    var shared by mutableStateOf(false)

    val equipped = mutableStateMapOf("모자" to "탐험 모자", "옷" to "탐험 조끼", "액세서리" to "강릉 커피잔", "신발" to "운동화")

    val trip: Trip get() = TRIPS.first { it.id == tripId }

    fun openTrip(id: String, to: Tab) {
        tripId = id; selectedPlace = null; dialog = null; tab = to
    }

    fun close() { dialog = null }
}
