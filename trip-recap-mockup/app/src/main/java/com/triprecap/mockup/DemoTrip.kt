package com.triprecap.mockup

import android.content.res.AssetManager
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.coroutineContext

// Use this installation's normal APIs and stable IDs, including after a partial upload.
internal suspend fun TravelApi.importDemoTrip(assets: AssetManager): String {
    check(BuildConfig.DEBUG)
    val data = assets.open("guri-demo/trip.json").bufferedReader().use { JSONObject(it.readText()) }
    fun key(part: String) = UUID.nameUUIDFromBytes("gangneung-v1:$installationId:$part".toByteArray()).toString()
    val id = key("trip")
    val path = "/trips/$id"
    val session = "$path/sessions/${key("drive")}"
    val current = request("PUT", path, data.getJSONObject("trip")) as JSONObject
    if (current.getString("status") != "COMPLETED") {
        request("PUT", session, data.getJSONObject("session"))
        request("POST", "$session/track-batches", data.getJSONObject("batch"))
        request("POST", "$path/finish", data.getJSONObject("finish"))
    }
    val stops = data.getJSONArray("stops")
    val detected = visits(id).objects()
    check(detected.size >= stops.length())
    for (i in 0 until stops.length()) {
        val stop = stops.getJSONObject(i)
        val visit = detected.single { it.getDouble("latitude") == stop.getDouble("latitude") &&
            it.getDouble("longitude") == stop.getDouble("longitude") }
        if (visit.isNull("editedAt") && visit.getString("status") == "ACCEPTED") {
            saveVisit(id, visit.getString("id"), stop)
        }
    }
    val existing = photos(id).objects().map { it.getString("photoId") }
    val missing = (0 until stops.length()).filter { key("photo-$it") !in existing }
    if (missing.isEmpty()) return id
    val url = uploadLink(id).getString("uploadUrl")
    val upload = URL(url)
    require(upload.protocol == "https" && upload.userInfo == null &&
        upload.path.matches(Regex("/upload/[A-Za-z0-9_-]{43}")) &&
        upload.query == null && upload.ref == null)
    for (i in missing) {
        coroutineContext.ensureActive()
        val connection = URL("$url/photos").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            val boundary = UUID.randomUUID().toString()
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.outputStream.use { stream ->
                fun line(text: String = "") = stream.write("$text\r\n".toByteArray())
                line("--$boundary")
                line("Content-Disposition: form-data; name=\"photoId\"")
                line()
                line(key("photo-$i"))
                line("--$boundary")
                line("Content-Disposition: form-data; name=\"file\"; filename=\"stop$i.jpg\"")
                line("Content-Type: image/jpeg")
                line()
                assets.open("guri-demo/stop$i.jpg").use { it.copyTo(stream) }
                line()
                line("--$boundary--")
            }
            if (connection.responseCode !in 200..299) throw TravelApiError(connection.responseCode)
        } finally {
            connection.disconnect()
        }
    }
    return id
}
