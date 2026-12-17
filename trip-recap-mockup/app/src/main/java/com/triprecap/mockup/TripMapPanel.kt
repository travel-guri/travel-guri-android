package com.triprecap.mockup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.KakaoMapReadyCallback
import com.kakao.vectormap.KakaoMapSdk
import com.kakao.vectormap.LatLng
import com.kakao.vectormap.MapLifeCycleCallback
import com.kakao.vectormap.MapView
import com.kakao.vectormap.camera.CameraUpdateFactory
import com.kakao.vectormap.label.LabelOptions
import com.kakao.vectormap.label.LabelStyle
import com.kakao.vectormap.label.LabelStyles
import com.kakao.vectormap.route.RouteLineOptions
import com.kakao.vectormap.route.RouteLineSegment
import com.kakao.vectormap.route.RouteLineStyle
import com.kakao.vectormap.route.RouteLineStyles
import org.json.JSONObject

private var kakaoInitialized = false

@Composable
internal fun TripMapPanel(map: JSONObject, modifier: Modifier) = key(map) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val sdkReady = remember(context) { initializeKakao(context) }
    var failed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val routes = remember {
        map.getJSONArray("track").objects().map { session ->
            session.getJSONArray("points").objects().map(::toLatLng).distinctAdjacent()
        }
    }
    val stops = remember {
        map.getJSONArray("visits").objects()
            .filter { it.optString("status") != "EXCLUDED" }.map(::toLatLng)
    }
    val extent = remember { (routes.flatten() + stops).distinct() }
    val cameraPadding = with(LocalDensity.current) { 28.dp.roundToPx() }

    if (!sdkReady || failed || extent.isEmpty()) {
        Box(modifier) {
            RoutePlot(map, Modifier.fillMaxSize())
            if (extent.isNotEmpty()) {
                T("카카오맵 연결 불가 · 경로 도식", 12, C.Muted, modifier = Modifier.padding(8.dp))
            }
        }
    } else {
        val view = remember(context) { MapView(context) }
        Box(modifier.background(C.Card)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            if (!ready) T("카카오맵을 여는 중", 12, C.Muted, modifier = Modifier.padding(8.dp))
        }
        DisposableEffect(view, owner) {
            var active = true
            view.start(object : MapLifeCycleCallback() {
                override fun onMapDestroy() = Unit

                override fun onMapError(error: Exception) {
                    view.post { if (active) failed = true }
                }
            }, object : KakaoMapReadyCallback() {
                override fun getPosition(): LatLng = extent.first()

                override fun onMapReady(kakaoMap: KakaoMap) {
                    view.post {
                        if (active) {
                            try {
                                drawTrip(kakaoMap, routes, stops, extent, cameraPadding)
                                ready = true
                            } catch (_: RuntimeException) {
                                failed = true
                            }
                        }
                    }
                }
            })
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> view.resume()
                    Lifecycle.Event.ON_PAUSE -> view.pause()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose {
                active = false
                owner.lifecycle.removeObserver(observer)
            }
        }
    }
}

private fun initializeKakao(context: Context): Boolean {
    if (BuildConfig.KAKAO_NATIVE_APP_KEY.isBlank()) return false
    return try {
        if (!kakaoInitialized) {
            KakaoMapSdk.init(context.applicationContext, BuildConfig.KAKAO_NATIVE_APP_KEY)
            kakaoInitialized = true
        }
        true
    } catch (_: RuntimeException) {
        false
    } catch (_: LinkageError) {
        false
    }
}

private fun drawTrip(
    map: KakaoMap,
    routes: List<List<LatLng>>,
    stops: List<LatLng>,
    extent: List<LatLng>,
    cameraPadding: Int,
) {
    val lineLayer = checkNotNull(map.routeLineManager?.layer)
    val lineStyle = RouteLineStyles.from(RouteLineStyle.from(7f, Color.rgb(0, 101, 77)))
    routes.filter { it.size > 1 }.forEach { points ->
        lineLayer.addRouteLine(RouteLineOptions.from(RouteLineSegment.from(points, lineStyle)))
    }

    val labelManager = checkNotNull(map.labelManager)
    val labelLayer = checkNotNull(labelManager.layer)
    val stopStyle = labelManager.addLabelStyles(LabelStyles.from(LabelStyle.from(markerIcon(Color.rgb(190, 70, 24)))))
    stops.forEach { point -> labelLayer.addLabel(LabelOptions.from(point).setStyles(stopStyle)) }
    val isolatedPoints = routes.filter { it.size == 1 }.map { it.first() }
    if (isolatedPoints.isNotEmpty()) {
        val pointStyle = labelManager.addLabelStyles(LabelStyles.from(LabelStyle.from(markerIcon(Color.rgb(0, 101, 77)))))
        isolatedPoints.forEach { point -> labelLayer.addLabel(LabelOptions.from(point).setStyles(pointStyle)) }
    }

    val camera = if (extent.size == 1) CameraUpdateFactory.newCenterPosition(extent.first(), 16)
    else CameraUpdateFactory.fitMapPoints(extent.toTypedArray(), cameraPadding, 17)
    map.moveCamera(camera)
}

private fun markerIcon(color: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.WHITE
    canvas.drawCircle(12f, 12f, 11f, paint)
    paint.color = color
    canvas.drawCircle(12f, 12f, 8f, paint)
    return bitmap
}

private fun toLatLng(json: JSONObject): LatLng =
    LatLng.from(json.getDouble("latitude"), json.getDouble("longitude"))

private fun List<LatLng>.distinctAdjacent(): List<LatLng> =
    filterIndexed { index, point -> index == 0 || point != this[index - 1] }
