package com.triprecap.mockup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import com.kakao.vectormap.label.Label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

internal data class MapPin(val visitId: String?, val photoId: String? = null, val order: Int? = null)

private var kakaoInitialized = false

@Composable
internal fun TripMapPanel(
    map: JSONObject,
    modifier: Modifier,
    initialPoint: LatLng? = null,
    focus: JSONObject? = null,
    photoPreview: Boolean = false,
    preferredPhoto: String? = null,
    showZoomControls: Boolean = true,
    onPick: ((LatLng) -> Unit)? = null,
    loadPhoto: (suspend (String) -> Bitmap)? = null,
    onPin: (MapPin) -> Unit = {},
) = key(map, initialPoint, preferredPhoto) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val sdkReady = remember(context) { initializeKakao(context) }
    var failed by remember { mutableStateOf(false) }
    val routes = remember {
        map.getJSONArray("track").objects().map { session ->
            session.getJSONArray("points").objects().map(::toLatLng).distinctAdjacent()
        }
    }
    val stops = remember {
        map.getJSONArray("visits").objects()
            .filter { it.optString("status") != "EXCLUDED" }
            .map { toLatLng(it) to MapPin(it.getString("id"), order = if (it.isNull("visitOrder")) null else it.optInt("visitOrder")) }
    }
    val photos = remember {
        val visits = map.getJSONArray("visits").objects().associateBy { it.getString("id") }
        map.optJSONArray("photos")?.objects().orEmpty().mapNotNull { photo ->
            val visit = visits[photo.optString("visitId")]
            (visit ?: photo.optJSONObject("routeMatch"))?.let {
                toLatLng(it) to MapPin(visit?.getString("id"), photo.getString("photoId"))
            }
        }.sortedByDescending { it.second.photoId == preferredPhoto }.distinctBy { it.first }
    }
    val extent = remember { (routes.flatten() + (stops + photos).map { it.first }).distinct() }
    val cameraPadding = with(LocalDensity.current) { 28.dp.roundToPx() }

    val webKey = remember(context) {
        if (BuildConfig.DEBUG && !sdkReady) runCatching {
            context.filesDir.resolve("map-js.txt").readText().trim().removePrefix("\uFEFF")
        }.getOrNull()?.takeIf { it.matches(Regex("[a-zA-Z0-9]{32}")) } else null
    }
    if (webKey != null && (extent.isNotEmpty() || onPick != null)) {
        WebTripMap(webKey, modifier, routes, stops + photos, initialPoint, focus?.let(::toLatLng),
            showZoomControls, photoPreview, onPick, onPin)
    } else if (onPick != null && (!sdkReady || failed)) {
        Box(modifier, contentAlignment = Alignment.Center) {
            T("지도를 열 수 없습니다. 연결을 확인해 주세요.", 14, C.Text)
        }
    } else if (!sdkReady || failed || (extent.isEmpty() && onPick == null)) {
        Box(modifier) {
            RoutePlot(map, Modifier.fillMaxSize())
            if (extent.isNotEmpty()) {
                val reason = when {
                    !BuildConfig.DEBUG || sdkReady -> "카카오맵 연결 불가   경로 도식"
                    !context.filesDir.resolve("map-js.txt").isFile -> "웹 지도 v3   현재 사용자에게 JS 키가 없습니다"
                    else -> "웹 지도 v3   JS 키 파일 읽기 또는 형식 오류"
                }
                T(reason, 12, C.Muted, modifier = Modifier.padding(8.dp))
            }
        }
    } else {
        val view = remember(context) { MapView(context) }
        var readyMap by remember(view, owner) { mutableStateOf<KakaoMap?>(null) }
        LaunchedEffect(readyMap, focus) {
            if (focus != null) readyMap?.moveCamera(CameraUpdateFactory.newCenterPosition(toLatLng(focus), 16))
            else if (initialPoint == null && extent.size > 1) readyMap?.moveCamera(CameraUpdateFactory.fitMapPoints(extent.toTypedArray(), cameraPadding, 17))
        }
        val labels = remember(view, owner) { mutableMapOf<String, Label>() }
        LaunchedEffect(readyMap) {
            if (readyMap == null || loadPhoto == null) return@LaunchedEffect
            for ((id, label) in labels.toMap()) {
                try {
                    val icon = withContext(Dispatchers.Default) { thumbnail(loadPhoto(id)) }
                    val styles = readyMap?.labelManager?.addLabelStyles(LabelStyles.from(LabelStyle.from(icon)))
                    if (styles != null) label.changeStyles(styles, false)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                }
            }
        }
        Box(modifier.background(C.Card)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(), onRelease = { it.finish() })
            val cameraMap = readyMap
            if (cameraMap == null) {
                T("카카오맵을 여는 중", 12, C.Muted, modifier = Modifier.padding(8.dp))
            } else {
                if (onPick != null) {
                    CenterPin()
                    Btn("이 위치로 지정", Modifier.align(Alignment.BottomEnd).padding(12.dp).size(134.dp, 40.dp)) {
                        cameraMap.cameraPosition?.position?.let(onPick)
                    }
                }
                if (showZoomControls) Column(
                    Modifier.align(Alignment.BottomStart).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val button = Modifier.size(40.dp)
                    Btn("+", button.semantics { contentDescription = "지도 확대" }, BtnKind.CARD, 22) {
                        cameraMap.moveCamera(CameraUpdateFactory.zoomIn())
                    }
                    Btn("−", button.semantics { contentDescription = "지도 축소" }, BtnKind.CARD, 22) {
                        cameraMap.moveCamera(CameraUpdateFactory.zoomOut())
                    }
                }
            }
        }
        DisposableEffect(view, owner) {
            var active = true
            view.start(object : MapLifeCycleCallback() {
                override fun onMapDestroy() = Unit

                override fun onMapError(error: Exception) {
                    view.post { if (active) failed = true }
                }
            }, object : KakaoMapReadyCallback() {
                override fun getPosition(): LatLng = initialPoint ?: extent.firstOrNull() ?: LatLng.from(37.5665, 126.9780)

                override fun onMapReady(kakaoMap: KakaoMap) {
                    view.post {
                        if (active) {
                            try {
                                drawTrip(kakaoMap, routes, stops, photos, extent, cameraPadding, labels, initialPoint, photoPreview)
                                kakaoMap.setOnLabelClickListener { _, _, label ->
                                    val pin = label.tag as? MapPin ?: return@setOnLabelClickListener false
                                    view.post { if (active) onPin(pin) }
                                    true
                                }
                                readyMap = kakaoMap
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
    stops: List<Pair<LatLng, MapPin>>,
    photos: List<Pair<LatLng, MapPin>>,
    extent: List<LatLng>,
    cameraPadding: Int,
    labels: MutableMap<String, Label>,
    initialPoint: LatLng?,
    photoPreview: Boolean,
) {
    val lineLayer = checkNotNull(map.routeLineManager?.layer)
    val lineStyle = RouteLineStyles.from(RouteLineStyle.from(7f, Color.rgb(0, 101, 77)))
    routes.filter { it.size > 1 }.forEach { points ->
        lineLayer.addRouteLine(RouteLineOptions.from(RouteLineSegment.from(points, lineStyle)))
    }

    val labelManager = checkNotNull(map.labelManager)
    val labelLayer = checkNotNull(labelManager.layer)
    val covered = photos.mapNotNull { it.second.visitId }.toSet()
    stops.forEachIndexed { index, (point, pin) ->
        if (pin.visitId !in covered) labelLayer.addLabel(
            LabelOptions.from(point).setStyles(labelManager.addLabelStyles(LabelStyles.from(LabelStyle.from(numberIcon(pin.order ?: (index + 1)))))).setTag(pin).setClickable(true)
        )
    }
    val isolatedPoints = routes.filter { it.size == 1 }.map { it.first() }
    if (isolatedPoints.isNotEmpty()) {
        val pointStyle = labelManager.addLabelStyles(LabelStyles.from(LabelStyle.from(markerIcon(Color.rgb(0, 101, 77)))))
        isolatedPoints.forEach { point -> labelLayer.addLabel(LabelOptions.from(point).setStyles(pointStyle)) }
    }

    if (photos.isNotEmpty()) {
        val icon = Bitmap.createBitmap(58, 54, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val canvas = Canvas(icon)
        paint.color = Color.rgb(42, 92, 190)
        canvas.drawRoundRect(2f, 2f, 56f, 42f, 10f, 10f, paint)
        paint.color = Color.WHITE
        canvas.drawRoundRect(12f, 13f, 46f, 34f, 4f, 4f, paint)
        canvas.drawRect(22f, 9f, 36f, 15f, paint)
        paint.color = Color.rgb(42, 92, 190)
        canvas.drawCircle(29f, 23f, 7f, paint)
        val style = labelManager.addLabelStyles(LabelStyles.from(LabelStyle.from(icon)))
        photos.forEach { (point, pin) ->
            val label = labelLayer.addLabel(LabelOptions.from(point).setStyles(style).setRank(100).setTag(pin).setClickable(true))
            if (label != null && pin.photoId != null) labels[pin.photoId] = label
        }
    }

    val camera = if (initialPoint != null) CameraUpdateFactory.newCenterPosition(initialPoint, 16)
    else if (extent.isEmpty()) return
    else if (extent.size == 1) CameraUpdateFactory.newCenterPosition(extent.first(), if (photoPreview) 15 else 16)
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

@Composable
private fun BoxScope.CenterPin() {
    androidx.compose.foundation.Canvas(Modifier.align(Alignment.Center).offset(y = (-18).dp).size(30.dp, 36.dp)) {
        val red = androidx.compose.ui.graphics.Color(0xFFDC4235)
        val tip = androidx.compose.ui.graphics.Path().apply {
            moveTo(4.dp.toPx(), 20.dp.toPx())
            lineTo(size.width / 2, size.height)
            lineTo(26.dp.toPx(), 20.dp.toPx())
            close()
        }
        drawPath(tip, red)
        val center = androidx.compose.ui.geometry.Offset(size.width / 2, 14.dp.toPx())
        drawCircle(red, 14.dp.toPx(), center)
        drawCircle(androidx.compose.ui.graphics.Color.White, 6.dp.toPx(), center)
    }
}

private fun thumbnail(source: Bitmap): Bitmap {
    val icon = Bitmap.createBitmap(76, 68, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(icon)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.color = Color.WHITE
    canvas.drawRoundRect(0f, 0f, 76f, 60f, 10f, 10f, paint)
    canvas.drawPath(android.graphics.Path().apply {
        moveTo(30f, 59f)
        lineTo(38f, 68f)
        lineTo(46f, 59f)
        close()
    }, paint)
    val crop = android.media.ThumbnailUtils.extractThumbnail(source, 70, 54)
    paint.shader = android.graphics.BitmapShader(crop, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
    canvas.translate(3f, 3f)
    canvas.drawRoundRect(0f, 0f, 70f, 54f, 8f, 8f, paint)
    return icon
}

private fun numberIcon(order: Int): Bitmap {
    val image = Bitmap.createBitmap(44,44, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.WHITE
    canvas.drawCircle(22f,22f,21f,paint)
    paint.color = Color.rgb(0,101,77)
    canvas.drawCircle(22f,22f,18f,paint)
    paint.color = Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = if (order < 100) 22f else 16f
    paint.isFakeBoldText = true
    if (order > 0) canvas.drawText(order.toString(),22f,22f-(paint.ascent()+paint.descent())/2,paint)
    return image
}
