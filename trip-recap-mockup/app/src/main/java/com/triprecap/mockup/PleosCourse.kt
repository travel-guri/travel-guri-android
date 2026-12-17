package com.triprecap.mockup

import android.content.Context
import android.content.pm.PackageManager
import ai.pleos.playground.navi.constants.NaviErrorCode
import ai.pleos.playground.navi.constants.WaypointIndex
import ai.pleos.playground.navi.data.NavigationScreenRequest
import ai.pleos.playground.navi.data.RequestWaypointInfo
import ai.pleos.playground.navi.data.RouteInfo
import ai.pleos.playground.navi.data.RouteStartInfo
import ai.pleos.playground.navi.data.RouteWithWaypointsRequest
import ai.pleos.playground.navi.helper.NaviHelper
import ai.pleos.playground.navi.helper.listener.NaviHelperEventListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

// Called from the confirmation dialog's main-thread scope. Disposal cancels any pending request.
internal suspend fun sendPleosCourse(context: Context, stops: List<JSONObject>): String? {
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE))
        return "Pleos Connect 차량에서만 내비게이션을 열 수 있어요."
    if (stops.size !in 1..3) return "목적지와 경유지 수를 확인해 주세요."
    if (stops.any { it.optDouble("latitude") !in -90.0..90.0 || it.optDouble("longitude") !in -180.0..180.0 })
        return "방문지 좌표를 확인해 주세요."
    val connected = CompletableDeferred<Unit>()
    val result = CompletableDeferred<String?>()
    val listener = object : NaviHelperEventListener {
        override fun onRouteStarted(routeStartInfo: RouteStartInfo) { result.complete(null) }
        override fun onRoutingCompleted() { result.complete(null) }
        override fun onError(errorCode: NaviErrorCode) { result.complete("경로 요청 실패 · $errorCode") }
    }
    var helper: NaviHelper? = null
    return try {
        val navi = NaviHelper(context.applicationContext)
        helper = navi
        withTimeout(12000) {
            navi.initialize({ connected.complete(Unit) }, { connected.completeExceptionally(it) })
            connected.await()
        }
        navi.addListener(listener)
        val end = stops.last()
        val destination = RouteInfo(latitude=end.getDouble("latitude"), longitude=end.getDouble("longitude"),
            poiName=end.getString("name"), poiId="", address="", poiSubId="")
        val waypoints = stops.dropLast(1).mapIndexed { i, point ->
            RequestWaypointInfo(latitude=point.getDouble("latitude"), longitude=point.getDouble("longitude"),
                poiName=point.getString("name"), poiId="", address="", poiSubId="",
                waypointIndex=if (i==0) WaypointIndex.FIRST else WaypointIndex.SECOND)
        }
        if (waypoints.isEmpty()) navi.requestRoute(destination)
        else navi.requestRouteWithWaypoints(RouteWithWaypointsRequest(destination=destination, waypoints=waypoints))
        val error = withTimeout(30000) { result.await() }
        if (error == null) navi.requestNavigationScreen(NavigationScreenRequest.Foreground)
        error
    } catch (_: TimeoutCancellationException) {
        "차량 내비 응답을 확인하지 못했어요. 차량 화면을 확인해 주세요."
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecurityException) {
        "Pleos 내비게이션 접근 권한을 확인해 주세요."
    } catch (_: Exception) {
        "차량 내비게이션 연결 상태를 확인해 주세요."
    } catch (_: LinkageError) {
        "이 차량에서는 NaviHelper를 사용할 수 없어요."
    } finally {
        runCatching { helper?.removeListener(listener) }
        runCatching { helper?.release() }
    }
}
