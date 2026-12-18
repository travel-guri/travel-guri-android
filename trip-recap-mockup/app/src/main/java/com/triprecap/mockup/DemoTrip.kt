package com.triprecap.mockup

import android.content.res.AssetManager
import org.json.JSONObject
import java.util.UUID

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
    return id
}
