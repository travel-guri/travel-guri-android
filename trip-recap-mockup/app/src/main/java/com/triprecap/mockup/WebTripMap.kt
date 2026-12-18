package com.triprecap.mockup

import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import com.kakao.vectormap.LatLng

private fun LatLng.jsPoint() = "new M.LatLng($latitude,$longitude)"

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebTripMap(
    key: String, modifier: Modifier, routes: List<List<LatLng>>,
    pins: List<Pair<LatLng, MapPin>>, initial: LatLng?, focus: LatLng?, zoom: Boolean, photoPreview: Boolean,
    pick: ((LatLng) -> Unit)?, pin: (MapPin) -> Unit
) {
    val context = LocalContext.current
    val latestPin by rememberUpdatedState(pin)
    val latestPick by rememberUpdatedState(pick)
    val view = remember { runCatching { WebView(context) }.getOrNull() }
    if (view == null) {
        T("Pleos에 Android System WebView가 필요합니다.", 14, C.Text)
        return
    }
    var error by remember { mutableStateOf<String?>(null) }
    var measured by remember { mutableStateOf(IntSize.Zero) }
    var software by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("지도 준비 중") }
    val page = remember(routes, pins, initial, zoom, photoPreview, pick != null, key) {
        val lines = routes.filter { it.isNotEmpty() }.joinToString { line ->
            line.joinToString(prefix="[", postfix="]") { it.jsPoint() }
        }
        val points = pins.joinToString { it.first.jsPoint() }
        val orders = pins.mapIndexed { i, entry -> entry.second.order ?: (i + 1) }
        val cameras = pins.map { it.second.photoId != null }
        """
        <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;overflow:hidden;font:16px sans-serif}
        #map{position:relative;width:100vw;height:400px;min-height:1px}
        button{border:2px solid white;border-radius:20px;color:white;background:#176450;padding:8px;min-width:36px}</style>
        <div id="map">카카오 지도 로딩 중…</div>
        <script>
        window.stage='SDK';
        const el=document.getElementById('map');
        let ratio=400/642;
        function sizeMap(w,h){
          if(w>0 && h>0)ratio=h/w;
          const width=window.innerWidth||document.documentElement.clientWidth||w||642;
          const height=Math.max(1,Math.round(width*ratio));
          el.style.width=width+'px';
          el.style.height=height+'px';
        }
        sizeMap();
        window.addEventListener('resize',()=>sizeMap());
        function fail(){el.textContent='카카오 지도 로드 실패   인터넷, JS 키, https://localhost 도메인 등록 확인'}
        let ready=false;
        window.onerror=function(msg,url,line){window.stage='JS '+line;if(!ready) fail()};
        setTimeout(function(){if(!ready && window.stage!=='layout') el.textContent='지도 로딩 지연   '+window.stage},15000);
        </script>
        <script src="https://dapi.kakao.com/v2/maps/sdk.js?appkey=$key&autoload=false" onerror="fail()"></script>
        <script>
        window.stage='SDK load';
        kakao.maps.load(function start(){
          sizeMap();
          if(!el.clientWidth || !el.clientHeight){window.stage='layout';setTimeout(start,200);return}
          window.stage='init';
          const M=kakao.maps, lines=[$lines], pins=[$points], photos=$cameras, orders=$orders;
          el.textContent='';
          const initial=${initial?.jsPoint() ?: "null"};
          const map=new M.Map(el,{center:initial||pins[0]||new M.LatLng(37.5665,126.978),level:3});
          const bounds=new M.LatLngBounds();
          let count=0,first;
          function add(p){bounds.extend(p);count++;first=p}
          lines.forEach(path=>{
            path.forEach(add);
            if(path.length>1)new M.Polyline({map,path,strokeWeight:5,strokeColor:'#147864',strokeOpacity:0.9});
          });
          pins.forEach((position,i)=>{
            add(position);
            const b=document.createElement('button');
            b.textContent=photos[i]?'📷':String(orders[i] || '');
            b.onclick=()=>location.href='guri://pin/'+i;
            new M.CustomOverlay({map,position,content:b,clickable:true,yAnchor:photos[i]?1.05:0});
          });
          if($zoom)map.addControl(new M.ZoomControl(),M.ControlPosition.RIGHT);
          if(${pick != null}){
            const marker=new M.Marker({position:map.getCenter()});
            if(initial)marker.setMap(map);
            M.event.addListener(map,'click',e=>{
              marker.setPosition(e.latLng);marker.setMap(map);
              location.href='guri://pick/'+e.latLng.getLat()+'/'+e.latLng.getLng();
            });
          }
          window.reframe=function(p){
            map.relayout();
            if(p||initial||count===1){map.setLevel(${if (photoPreview) 4 else 3});map.setCenter(p||initial||first)}
            else if(count>1)map.setBounds(bounds,55,55,55,55);
          };
          M.event.addListener(map,'tilesloaded',()=>window.stage='tiles');
          window.stage='render';
          window.addEventListener('resize',()=>map.relayout());
          if(window.ResizeObserver)new ResizeObserver(()=>map.relayout()).observe(el);
          ready=true;
          const fit=()=>reframe(window.pendingPoint?new M.LatLng(...window.pendingPoint):null);
          requestAnimationFrame(fit);
          setTimeout(fit,450);
        });
        </script>
        """.trimIndent()
    }
    val document by rememberUpdatedState(page)
    androidx.compose.foundation.layout.Box(modifier) {
    AndroidView(factory = {
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = true
        }
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                v.evaluateJavascript("window.sizeMap && sizeMap(${v.width},${v.height})", null)
            }
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.isForMainFrame && request.url.toString() == "https://localhost/")
                    return WebResourceResponse("text/html", "UTF-8", document.byteInputStream())
                return null
            }
            override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, response: WebResourceResponse) {
                if (r.url.path != "/favicon.ico") error = "${r.url.host} HTTP ${response.statusCode}"
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.url.path != "/favicon.ico")
                    error = "${r.url.host} 네트워크 오류 ${e.errorCode}"
            }
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.scheme != "guri" || !request.isForMainFrame) return true
                val parts = u.pathSegments
                when (u.host) {
                    "pin" -> parts.firstOrNull()?.toIntOrNull()?.let { pins.getOrNull(it)?.let { pair -> latestPin(pair.second) } }
                    "pick" -> {
                        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return true
                        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return true
                        if (lat in -90.0..90.0 && lon in -180.0..180.0) latestPick?.invoke(LatLng.from(lat, lon))
                    }
                }
                return true
            }
        }
        view
    }, modifier = Modifier.matchParentSize().onSizeChanged { measured = it }, onRelease = { it.destroy() })
    T(error ?: "v5 $status", 12, C.Text, modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart)
        .background(C.Card).padding(4.dp))
    T(if (software) "GPU로 전환" else "CPU로 전환", 12, C.Text,
        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd).background(C.Card)
            .clickable { software = !software }.padding(8.dp))
    }
    LaunchedEffect(measured) {
        view.evaluateJavascript("window.sizeMap && sizeMap(${measured.width},${measured.height})", null)
    }
    LaunchedEffect(software) {
        view.setLayerType(if (software) android.view.View.LAYER_TYPE_SOFTWARE else android.view.View.LAYER_TYPE_HARDWARE, null)
        view.invalidate()
    }
    LaunchedEffect(page) {
        error = null
        view.loadUrl("https://localhost/")
        repeat(12) {
            delay(1000)
            view.evaluateJavascript("""(function(){
              const el=document.getElementById('map');
              if(!el)return 'HTML';
              const imgs=Array.from(el.querySelectorAll('img')).filter(i=>i.complete && i.naturalWidth>0);
              return [window.stage,el.clientWidth+'x'+el.clientHeight,'img '+imgs.length].join(' ');
            })()""") { info -> status = info.trim('"') }
        }
    }
    LaunchedEffect(page, focus) {
        val coords = focus?.let { "[${it.latitude},${it.longitude}]" } ?: "null"
        view.evaluateJavascript("window.pendingPoint=$coords;if(window.reframe)reframe(pendingPoint?new kakao.maps.LatLng(...pendingPoint):null)", null)
    }
}
