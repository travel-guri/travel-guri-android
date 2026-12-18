package com.triprecap.mockup

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

private val samples = mapOf(
    "example-sokcho" to POSTS[0],
    "example-jeonju" to POSTS[1],
    "example-namhae" to POSTS[2]
)
internal fun samplePost(post: JSONObject) = samples[post.optString("postId")]

internal class ExampleBoard(context: Context) {
    private val prefs = context.getSharedPreferences("example-board", Context.MODE_PRIVATE)

    fun posts(saved: Boolean) = if (!BuildConfig.DEBUG) emptyList() else samples.keys
        .filter { !saved || prefs.getBoolean("$it:true", false) }.mapNotNull(::post)

    fun post(id: String) = samples[id]?.let {
        JSONObject().put("postId", id).put("mine", false).put("title", it.title)
            .put("distanceM", it.km * 1000).put("drivingDurationSec", it.minutes * 60)
            .put("summary", it.places.joinToString(" → "))
    }

    fun course(id: String) = samples[id]?.let {
        val coverStop = if (id == "example-sokcho") "속초해수욕장" else it.places.first()
        val stops = JSONArray()
        it.places.forEach { name ->
            val photos = JSONArray()
            if (name == coverStop) photos.put("cover")
            stops.put(JSONObject().put("name", name).put("images", photos))
        }
        JSONObject().put("stops", stops).put("images", JSONArray().put("cover"))
            .put("likes", reaction(id, false)).put("saves", reaction(id, true))
    }

    private fun reaction(id: String, save: Boolean): JSONObject {
        val sample = samples.getValue(id)
        val active = prefs.getBoolean("$id:$save", false)
        val count = if (save) sample.saves else sample.likes
        return JSONObject().put("active", active).put("total", count + if (active) 1 else 0)
    }

    fun react(id: String, save: Boolean, active: Boolean): JSONObject? {
        if (id !in samples) return null
        prefs.edit().putBoolean("$id:$save", active).apply()
        return reaction(id, save)
    }
}
