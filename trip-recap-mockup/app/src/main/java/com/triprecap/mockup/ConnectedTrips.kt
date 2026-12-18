package com.triprecap.mockup

import ai.pleos.playground.location.fused.model.LocationData
import ai.pleos.playground.vehicle.constant.control.VehicleGear
import android.content.Context
import android.location.Location
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.time.YearMonth
import kotlinx.coroutines.ensureActive

internal class ConnectedTrips(context: Context, private val scope: CoroutineScope) {

    private val app = context.applicationContext
    private val examples = ExampleBoard(app)
    private val origin = BuildConfig.TRAVEL_GURI_API_URL
    private val local = Mutex()
    private var queue: RecordingQueue? = null
    private var api: TravelApi? = null
    private var vinConnected = false
    private var latestGear: VehicleGear? = null
    private var lastDistancePoint: LocationData? = null
    private var meters = 0.0

    var speedKph by mutableStateOf<Double?>(null)
    var locationStatus by mutableStateOf<String?>(null)
    var locationReady by mutableStateOf(false)
    var currentLocation by mutableStateOf<LocationData?>(null)
        private set
    var syncFailed by mutableStateOf(false)
        private set
    var syncStatus by mutableStateOf("Pleos 차량 연결을 기다리는 중")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var recording by mutableStateOf(false)
        private set
    var distanceKm by mutableStateOf(0)
        private set
    var trips by mutableStateOf<List<JSONObject>>(emptyList())
        private set
    var tripMap by mutableStateOf<JSONObject?>(null)
        private set
    var visits by mutableStateOf<List<JSONObject>>(emptyList())
        private set

    fun connect(gear: GearMonitor) = scope.launch {
        while (isActive && !vinConnected) {
            try {
                val vin = gear.readVin()
                val namespace = withContext(Dispatchers.Default) {
                    MessageDigest.getInstance("SHA-256").digest("$origin|$vin".toByteArray())
                        .joinToString("") { "%02x".format(it) }
                }
                val (store, client) = withContext(Dispatchers.IO) {
                    RecordingQueue(app, namespace) to TravelApi(origin, Installation(app, namespace))
                }
                scope.coroutineContext[Job]?.invokeOnCompletion { store.close() }
                queue = store
                api = client
                recording = withContext(Dispatchers.IO) { store.active() }
                vinConnected = true
                ready = true
                latestGear?.let(::gearChanged)
                syncOrWait(store, client, vin)
            } catch (exception: TimeoutCancellationException) {
                syncStatus = "Pleos VIN 응답을 기다리는 중"
                delay(3_000)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                syncStatus = "차량 VIN 또는 설치 인증을 확인할 수 없습니다."
                delay(3_000)
            }
        }
    }

    fun connectPhoneDemo() = scope.launch {
        check(BuildConfig.DEBUG)
        try {
            val (store, client) = withContext(Dispatchers.IO) {
                val namespace = "phone-demo-" + MessageDigest.getInstance("SHA-256")
                    .digest(origin.toByteArray()).joinToString("") { "%02x".format(it) }
                RecordingQueue(app, namespace) to TravelApi(origin, Installation(app, namespace))
            }
            scope.coroutineContext[Job]?.invokeOnCompletion { store.close() }
            queue = store
            api = client
            syncOrWait(store, client, "DEMO-PHONE-${client.installationId}", phoneDemo = true)
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            syncStatus = "여행 데이터를 불러오지 못했습니다."
        }
    }

    private suspend fun syncOrWait(store: RecordingQueue, client: TravelApi, vin: String, phoneDemo: Boolean = false) {
        var enrolled = false
        var firstRefresh = true
        var ended: String? = null
        while (scope.isActive) {
            var changed = false
            try {
                withContext(Dispatchers.IO) {
                    if (!enrolled) {
                        client.enroll(vin)
                        enrolled = true
                    }
                    while (true) {
                        val next = store.next() ?: break
                        client.request(next.method, next.path, next.body)
                        store.acknowledge(next)
                        if (next.path.endsWith("/finish")) ended = next.path.split("/")[2]
                        if (next.path.endsWith("/finish") || next.path.count { it == '/' } == 2) changed = true
                    }
                }
                syncFailed = false
                syncStatus = if (recording) "여행 기록 중" else "여행 기록 동기화됨"
                if (changed || firstRefresh || ended != null) {
                    refreshNow(client)
                    ended?.let {
                        loadTrip(client,it)
                        if (tripMap?.getJSONObject("trip")?.optString("status")=="COMPLETED") {
                            finishedId = it
                            ended = null
                        }
                    }
                    firstRefresh = false
                    ready = true
                    if (phoneDemo) importDemo()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: TravelApiError) {
                syncFailed = true
                syncStatus = if (!enrolled && exception.status == 409) {
                    "이 차량의 기존 설치 인증을 확인해 주세요."
                } else {
                    "서버 응답 ${exception.status} / 기록은 기기에 보관 중"
                }
            } catch (exception: Exception) {
                syncFailed = true
                syncStatus = "서버 연결 대기 / 기록은 기기에 보관 중"
            }
            delay(3_000)
        }
    }

    var startedAt by mutableStateOf(0L)
    var askEnd by mutableStateOf(false)
    var finishedId by mutableStateOf<String?>(null)
    fun gearChanged(gear: VehicleGear?) {
        if (recording && isParked(latestGear) == false && isParked(gear) == true) askEnd = true
        latestGear = gear
        val parked = isParked(gear) ?: return
        val store = queue ?: return
        val at = System.currentTimeMillis()
        modifyLocal(action = { store.parks(parked, at) })
    }

    fun acceptLocation(sample: LocationData, recentSpeed: Double?) {
        if (!sample.latitude.isFinite() || sample.latitude !in -90.0..90.0
            || !sample.longitude.isFinite() || sample.longitude !in -180.0..180.0
            || sample.timestampMillis <= (currentLocation?.timestampMillis ?: 0L)
            || sample.timestampMillis > System.currentTimeMillis() + 30_000) return
        currentLocation = sample
        if (!recording) return
        val store = queue ?: return
        val previous = lastDistancePoint
        if (previous == null || sample.timestampMillis - previous.timestampMillis >= 5_000) {
            lastDistancePoint = sample
            if (previous != null) {
                val elapsed = (sample.timestampMillis - previous.timestampMillis) / 1000.0
                val result = FloatArray(1)
                Location.distanceBetween(previous.latitude, previous.longitude,
                    sample.latitude, sample.longitude, result)
                val leg = result[0]
                if (elapsed <= 90 && leg >= 5 && leg / elapsed * 3.6 <= 240) {
                    meters += leg.toDouble()
                    distanceKm = (meters / 1000).toInt()
                }
            }
        }
        modifyLocal(action = { store.addPoint(sample.timestampMillis, sample.latitude, sample.longitude, recentSpeed) })
    }

    fun start() {
        val store = queue ?: return
        if (!locationReady || !ready || recording) return
        val at = System.currentTimeMillis()
        val parked = isParked(latestGear)
        modifyLocal(
            action = {
                if (!store.active()) {
                    store.start(at)
                    if (parked != null) store.parks(parked, at)
                }
            },
            completed = {
                startedAt = at
                recording = true
                meters = 0.0
                distanceKm = 0
                lastDistancePoint = null
            },
        )
    }

    fun finish() {
        val store = queue ?: return
        modifyLocal(action = { store.finish(System.currentTimeMillis()) }, completed = {
            recording = false
            lastDistancePoint = null
        })
    }

    suspend fun monthTrips(month: YearMonth): List<JSONObject> {
        val client = checkNotNull(api)
        return withContext(Dispatchers.IO) {
            val limit = 100
            val results = linkedMapOf<String, JSONObject>()
            var offset = 0
            while (true) {
                ensureActive()
                val page = client.monthPage(month, limit, offset).objects()
                val previous = results.size
                page.forEach { results[it.getString("id")] = it }
                if (page.size < limit) break
                check(results.size > previous)
                offset += page.size
            }
            results.values.toList()
        }
    }

    suspend fun issueQr(id: String) = withContext(Dispatchers.IO) { checkNotNull(api).uploadLink(id) }

    suspend fun share(id: String, revision: Long, selection: JSONObject?) = withContext(Dispatchers.IO) {
        checkNotNull(api).share(id, revision, selection)
    }

    suspend fun posts(limit: Int, offset: Int, saved: Boolean) = withContext(Dispatchers.IO) {
        val localPosts = examples.posts(saved)
        val client = checkNotNull(api)
        if (localPosts.isEmpty()) return@withContext client.posts(limit, offset, saved).objects()
        val start = (offset - localPosts.size).coerceAtLeast(0)
        val remote = client.posts(limit, start, saved).objects()
        if (start > 0) remote else (remote.take(1) + localPosts + remote.drop(1)).drop(offset).take(limit)
    }

    suspend fun progress() = withContext(Dispatchers.IO) {
        checkNotNull(api).request("GET","/progress") as JSONObject
    }
    suspend fun course(id: String, includeTrack: Boolean) = withContext(Dispatchers.IO) {
        examples.course(id) ?: checkNotNull(api).request("GET", "/posts/$id/course?includeTrack=$includeTrack") as JSONObject
    }
    suspend fun publicPhoto(id: String, image: String) = withContext(Dispatchers.IO) {
        checkNotNull(api).photo(id, image, true)
    }
    suspend fun react(id: String, save: Boolean, active: Boolean) = withContext(Dispatchers.IO) {
        examples.react(id, save, active) ?: checkNotNull(api).request("PUT", "/posts/$id/reaction?save=$save&active=$active") as JSONObject
    }
    suspend fun preview(id: String) = withContext(Dispatchers.IO) {
        val client = checkNotNull(api)
        val map = client.map(id)
        try { map.put("photos", client.photos(id)) } catch (_: java.io.IOException) { }
        map
    }
    suspend fun post(id: String) = withContext(Dispatchers.IO) { examples.post(id) ?: checkNotNull(api).post(id) }
    suspend fun unpublish(id: String) = withContext(Dispatchers.IO) { checkNotNull(api).unpublish(id) }

    suspend fun recap(id: String, retry: Boolean) = withContext(Dispatchers.IO) {
        val client = checkNotNull(api)
        if (retry) client.retryRecap(id)
        client.recap(id)
    }

    suspend fun photo(id: String, photo: String) = withContext(Dispatchers.IO) { checkNotNull(api).photo(id, photo) }

    suspend fun changeMatch(id: String, photo: String, visit: String?) {
        withContext(Dispatchers.IO) { checkNotNull(api).matchPhoto(id, photo, visit) }
        refreshPhotos(id)
    }

    suspend fun refreshPhotos(id: String) {
        val photos = withContext(Dispatchers.IO) { checkNotNull(api).photos(id) }
        val current = tripMap ?: return
        if (current.getJSONObject("trip").getString("id") == id && current.optJSONArray("photos")?.toString() != photos.toString()) {
            tripMap = JSONObject(current.toString()).put("photos", photos).apply { remove("photoError") }
        }
    }

    var importingDemo by mutableStateOf(false)
        private set

    fun importDemo() {
        if (!BuildConfig.DEBUG || importingDemo || recording || !ready) return
        importingDemo = true
        network { client ->
            try {
                val id = withContext(Dispatchers.IO) { client.importDemoTrip(app.assets) }
                trips = withContext(Dispatchers.IO) { client.listTrips().objects() }
                loadTrip(client, id)
            } finally {
                importingDemo = false
            }
        }
    }

    fun refresh() = network { refreshNow(it) }
    fun openTrip(id: String, loaded: () -> Unit = {}) = network { loadTrip(it, id); loaded() }

    fun saveVisit(tripId: String, id: String, visit: JSONObject, done: () -> Unit) = network {
        withContext(Dispatchers.IO) { it.saveVisit(tripId, id, visit) }
        loadTrip(it, tripId)
        done()
    }

    fun excludeVisit(tripId: String, id: String, done: () -> Unit) = network {
        withContext(Dispatchers.IO) { it.excludeVisit(tripId, id) }
        loadTrip(it, tripId)
        done()
    }

    private suspend fun refreshNow(client: TravelApi) {
        val list = withContext(Dispatchers.IO) { client.listTrips().objects() }
        trips = list
        val currentId = tripMap?.getJSONObject("trip")?.getString("id")
        val id = currentId?.takeIf { selected -> list.any { it.getString("id") == selected } }
            ?: list.firstOrNull()?.getString("id")
        if (id == null) {
            tripMap = null
            visits = emptyList()
        } else loadTrip(client, id)
    }

    private suspend fun loadTrip(client: TravelApi, id: String) {
        val (draw, allVisits) = withContext(Dispatchers.IO) {
            val summary = client.trip(id)
            val route = client.map(id)
            val list = if (summary.getString("status") == "COMPLETED"
                || route.getJSONObject("trip").getString("status") == "COMPLETED") {
                client.visits(id).objects()
            } else emptyList()
            try {
                route.put("photos", client.photos(id))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: java.io.IOException) {
                route.put("photoError", true)
            }
            route to list
        }
        tripMap = draw
        visits = allVisits
    }

    private fun network(action: suspend (TravelApi) -> Unit) {
        val client = api ?: return
        scope.launch {
            try {
                error = null
                action(client)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: TravelApiError) {
                error = "요청을 처리하지 못했습니다. (HTTP ${exception.status})"
            } catch (exception: Exception) {
                error = "서버 연결을 확인해 주세요."
            }
        }
    }

    private fun modifyLocal(action: () -> Unit, completed: () -> Unit = {}) = scope.launch {
        try {
            local.withLock {
                withContext(Dispatchers.IO) { action() }
                completed()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            error = "차량에 여행 기록을 저장하지 못했습니다."
        }
    }

    private fun isParked(gear: VehicleGear?): Boolean? = when (gear) {
        VehicleGear.GEAR_PARK -> true
        VehicleGear.GEAR_DRIVE, VehicleGear.GEAR_REVERSE, VehicleGear.GEAR_NEUTRAL -> false
        else -> null
    }
}

internal fun org.json.JSONArray.objects() = (0 until length()).map(::getJSONObject)
