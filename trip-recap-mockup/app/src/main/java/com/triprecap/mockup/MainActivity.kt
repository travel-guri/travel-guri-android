package com.triprecap.mockup

import ai.pleos.playground.vehicle.constant.control.VehicleGear
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var gearMonitor: GearMonitor
    private var trips: ConnectedTrips? = null
    private var location: PleosLocationMonitor? = null
    private var speed: VehicleSpeedMonitor? = null
    private val ridePermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startLocation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gearMonitor = GearMonitor(this).also { it.start() }
        val connectedMode = BuildConfig.TRAVEL_GURI_API_URL.isNotEmpty()
        val phoneDemo = BuildConfig.DEBUG && connectedMode &&
            !packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
        if (connectedMode) {
            val connected = ConnectedTrips(this, lifecycleScope)
            trips = connected
            if (phoneDemo) {
                connected.connectPhoneDemo()
            } else {
                location = PleosLocationMonitor(this, { connected.acceptLocation(it, speed?.recentSpeed()) },
                    { connected.locationStatus = it })
                if (packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
                    speed = VehicleSpeedMonitor(this) { connected.speedKph = it }
                }
                connected.connect(gearMonitor)
            }
        }
        setContent { DesignCanvas { App(gearMonitor, trips, phoneDemo, ::requestRidePermissions) } }
    }

    override fun onStart() {
        super.onStart()
        startLocation()
    }

    override fun onStop() {
        location?.stop()
        speed?.stop()
        trips?.locationReady = false
        super.onStop()
    }

    private fun requestRidePermissions() {
        if (gearMonitor.gear != VehicleGear.GEAR_PARK) return
        val needed = mutableListOf(PLEOS_LOCATION, VEHICLE_SPEED).filterNot { hasPermission(it) }
        if (needed.isEmpty()) startLocation()
        else ridePermissions.launch(needed.toTypedArray())
    }

    private fun startLocation() {
        if (location == null) return
        val connected = trips ?: return
        if (hasPermission(VEHICLE_SPEED)) speed?.start()
        if (hasPermission(PLEOS_LOCATION)) {
            connected.locationReady = location?.start() == true
        } else {
            connected.locationStatus = "주차 상태에서 Pleos 위치 권한을 허용해 주세요."
        }
    }

    private fun hasPermission(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        gearMonitor.stop()
        super.onDestroy()
    }

    private companion object {
        const val PLEOS_LOCATION = "pleos.car.permission.FUSED_LOCATION"
        const val VEHICLE_SPEED = "android.car.permission.CAR_SPEED"
    }
}

@Composable
private fun DesignCanvas(content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Cluster).systemBarsPadding(), contentAlignment = Alignment.Center) {
        val scale = minOf(constraints.maxWidth / 1200f, constraints.maxHeight / 560f)
        CompositionLocalProvider(LocalDensity provides Density(scale, 1f)) {
            Box(Modifier.size(1200.dp, 560.dp).clip(RoundedCornerShape(20.dp)).background(C.Base), content = content)
        }
    }
}

@Composable
private fun BoxScope.App(gearMonitor: GearMonitor, connected: ConnectedTrips?, phoneDemo: Boolean, requestPermissions: () -> Unit) {
    val state = remember { AppState() }

    var demoDriving by remember { mutableStateOf(false) }
    val sdkUnavailable = connected == null && !gearMonitor.connected && gearMonitor.error != null
    val driving = when {
        phoneDemo -> false
        gearMonitor.connected -> gearMonitor.isDriving // 기어 미확인/오류면 주행으로 간주
        sdkUnavailable -> demoDriving
        else -> true // SDK 연결 대기 중: 안전하게 주행 화면
    }
    val gear = when {
        phoneDemo -> "P"
        sdkUnavailable -> if (demoDriving) "D" else "P"
        else -> when (gearMonitor.gear) {
            VehicleGear.GEAR_PARK -> "P"
            VehicleGear.GEAR_REVERSE -> "R"
            VehicleGear.GEAR_NEUTRAL -> "N"
            VehicleGear.GEAR_DRIVE -> "D"
            else -> ""
        }
    }

    LaunchedEffect(driving) {
        withFrameNanos { }
        if (gearMonitor.lastSignalAt > 0) {
            val latency = SystemClock.elapsedRealtime() - gearMonitor.lastSignalAt
            Log.i(GearMonitor.TAG, "screen switched driving=$driving latency=${latency}ms")
        }
    }

    if (connected != null) {
        LaunchedEffect(gearMonitor.gear) { connected.gearChanged(gearMonitor.gear) }
        Cluster(connected.speedKph?.roundToInt(), gear, driving)
        if (driving) ConnectedDriving(connected) else ConnectedTripScreen(connected, requestPermissions, phoneDemo)
        return
    }

    var km by remember { mutableIntStateOf(0) }
    var wasDriving by remember { mutableStateOf(false) }

    LaunchedEffect(driving) {
        if (driving) {
            state.dialog = null // 주행 중에는 팝업을 띄우지 않는다
        } else if (wasDriving && state.recording) {
            state.dialog = Dialog.EndTrip
        }
        wasDriving = driving
    }
    LaunchedEffect(driving, state.recording) {
        while (driving && state.recording) {
            delay(1500)
            km += 1
        }
    }
    LaunchedEffect(state.phase) {
        if (state.phase == Phase.GENERATING) {
            delay(2200)
            state.phase = Phase.DONE
        }
    }

    Cluster(speed = if (driving) 62 else 0, gear = gear, driving = driving)

    when {
        driving -> DrivingScreen(state.recording, km, animateMarker = sdkUnavailable)
        state.phase != Phase.NORMAL -> RecapReadyScreen(done = state.phase == Phase.DONE) {
            state.phase = Phase.NORMAL
            state.openTrip("gangneung", Tab.RECAP)
            state.dialog = Dialog.NewItem
        }
        else -> {
            TopNav(state)
            Box(Modifier.at(172, 65, 1028, 495).clipToBounds()) {
                when (state.tab) {
                    Tab.MAP -> MapBody(state)
                    Tab.CALENDAR -> CalendarBody(state)
                    Tab.RECAP -> RecapBody(state)
                    Tab.CHARACTER -> CharacterBody(state)
                    Tab.BOARD -> BoardBody(state)
                }
            }
            MapDialogs(
                state,
                onStartTrip = { state.recording = true; km = 0; state.dialog = null },
                onEndTrip = { state.recording = false; state.dialog = null; state.phase = Phase.GENERATING },
            )
            CalendarDialogs(state)
            RecapDialogs(state)
            CharacterDialogs(state)
            BoardDialogs(state)
        }
    }

    if (sdkUnavailable) DemoGearToggle(driving) { demoDriving = !demoDriving }
}

@Composable
private fun BoxScope.Cluster(speed: Int?, gear: String, driving: Boolean) {
    Box(Modifier.at(0, 0, 172, 560).background(C.Cluster)) {
        T("DRIVING VIEW", 11, C.Muted, bold = true, modifier = Modifier.at(20, 22))
        Row(Modifier.at(17, 42)) {
            T(speed?.toString() ?: "—", 62, bold = true)
            T("km/h", 14, C.Muted, modifier = Modifier.padding(start = 9.dp, top = 45.dp))
        }
        listOf("P", "R", "N", "D").forEachIndexed { i, g ->
            val x = 21 + i * 25
            T(g, 15, if (g == gear) C.Text else C.Muted, bold = true, modifier = Modifier.at(x, 121))
            if (g == gear) Box(Modifier.at(x, 145, 11, 2).clip(RoundedCornerShape(1.dp)).background(C.Green))
        }
        T(if (driving) "주행 중" else "주차 중", 13, C.Muted, modifier = Modifier.at(20, 525))
    }
}

@Composable
private fun BoxScope.TopNav(state: AppState) {
    Box(Modifier.at(172, 0, 1028, 65).background(C.Base)) {
        GuriFace(Modifier.at(18, 17, 30, 29.1))
        T("떠나구리", 16, C.Green, bold = true, modifier = Modifier.at(54, 22))
        TravelTabs(state.tab) { state.selectedPlace = null; state.tab = it }
        if (state.tab == Tab.RECAP) {
            Box(Modifier.at(870, 14, 136, 36).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1B3528))) {
                Box(Modifier.at(18, 12, 12, 12).clip(CircleShape).background(C.Green))
                T("리캡 생성 완료", 14, C.Green, bold = true, modifier = Modifier.at(35, 9))
            }
        } else {
            Btn(if (state.recording) "여행 종료" else "새 여행 시작", Modifier.at(870, 14, 136, 36)) {
                state.dialog = if (state.recording) Dialog.EndTrip else Dialog.NewTrip
            }
        }
        Box(Modifier.at(0, 64, 1028, 1).background(C.Line))
    }
}

@Composable
private fun BoxScope.DemoGearToggle(driving: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier.at(20, 478, 96, 30).clip(RoundedCornerShape(15.dp)).background(C.Card).tap(onToggle),
        contentAlignment = Alignment.Center,
    ) { T(if (driving) "데모   D → P" else "데모   P → D", 12, C.Muted, bold = true) }
}
