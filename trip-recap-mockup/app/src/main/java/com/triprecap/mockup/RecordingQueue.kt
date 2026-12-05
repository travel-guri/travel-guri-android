package com.triprecap.mockup

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal class RecordingQueue(context: Context, namespace: String) :
    SQLiteOpenHelper(context, "travel-recording-$namespace.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE recording (id INTEGER PRIMARY KEY CHECK (id = 1), state TEXT)")
        db.execSQL("INSERT INTO recording (id) VALUES (1)")
        db.execSQL("""
            CREATE TABLE pending_request (
                id INTEGER PRIMARY KEY AUTOINCREMENT, method TEXT NOT NULL,
                path TEXT NOT NULL, body TEXT NOT NULL, point INTEGER NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun active(): Boolean = state(readableDatabase) != null

    @Synchronized
    fun start(at: Long) = transaction { db ->
        check(state(db) == null)
        val current = Run(UUID.randomUUID().toString(), at)
        enqueue(db, "PUT", current.tripPath, JSONObject().put("title", "새 여행")
            .put("startedAt", time(at)).put("timeZone", ZoneId.systemDefault().id))
        save(db, current)
    }

    @Synchronized
    fun parks(parked: Boolean, at: Long) = transaction { db ->
        val current = state(db) ?: return@transaction
        val session = current.session
        // Keep measuring during a parking stop so the server can establish actual dwell.
        if (!parked && current.parked && session != null) closeSession(db, current, session, at)
        current.parked = parked
        if (!parked && current.session == null) {
            val next = Segment(UUID.randomUUID().toString(), maxOf(at, current.startedAt, current.lastSessionEnd))
            current.sessionCount++
            current.session = next
            enqueue(db, "PUT", current.sessionPath(next), sessionJson(current, next))
        }
        save(db, current)
    }

    @Synchronized
    fun addPoint(at: Long, lat: Double, lng: Double, speedKph: Double?) = transaction { db ->
        val current = state(db) ?: return@transaction
        val session = current.session ?: return@transaction
        if (at < session.startedAt || at <= session.lastPoint
            || (session.sequence > 0 && at - session.lastPoint < 5_000)) return@transaction
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) return@transaction

        session.sequence++
        session.lastPoint = at
        val data = JSONObject().put("sequenceNo", session.sequence).put("recordedAt", time(at))
            .put("latitude", lat).put("longitude", lng)
        if (speedKph != null) data.put("speedKph", speedKph)
        enqueue(db, "POST", "${current.sessionPath(session)}/track-batches", data, point = true)
        save(db, current)
    }

    @Synchronized
    fun finish(at: Long) = transaction { db ->
        val current = state(db) ?: return@transaction
        current.session?.let { closeSession(db, current, it, at) }
        val endedAt = maxOf(at, current.startedAt, current.lastSessionEnd)
        enqueue(db, "POST", "${current.tripPath}/finish",
            JSONObject().put("endedAt", time(endedAt)).put("expectedSessionCount", current.sessionCount))
        save(db, null)
    }

    @Synchronized
    fun next(): Request? {
        val entries = readableDatabase.rawQuery(
            "SELECT id, method, path, body, point FROM pending_request ORDER BY id LIMIT 100", null,
        )
        entries.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val id = cursor.getLong(0)
            val method = cursor.getString(1)
            val path = cursor.getString(2)
            val body = JSONObject(cursor.getString(3))
            if (cursor.getInt(4) == 0) return Request(id, method, path, body)
            var lastId = id
            val points = JSONArray().put(body)
            while (cursor.moveToNext() && cursor.getInt(4) == 1 && cursor.getString(2) == path) {
                lastId = cursor.getLong(0)
                points.put(JSONObject(cursor.getString(3)))
            }
            return Request(lastId, method, path, JSONObject().put("points", points))
        }
    }

    @Synchronized
    fun acknowledge(request: Request) {
        writableDatabase.delete("pending_request", "id <= ?", arrayOf(request.lastId.toString()))
    }

    private fun closeSession(db: SQLiteDatabase, run: Run, segment: Segment, at: Long) {
        run.lastSessionEnd = maxOf(at, segment.startedAt, segment.lastPoint)
        enqueue(db, "PUT", run.sessionPath(segment), sessionJson(run, segment)
            .put("endedAt", time(run.lastSessionEnd)).put("expectedLastSequenceNo", segment.sequence))
        run.session = null
    }

    private fun sessionJson(run: Run, segment: Segment) = JSONObject()
        .put("sessionNo", run.sessionCount).put("startedAt", time(segment.startedAt))

    private fun enqueue(db: SQLiteDatabase, method: String, path: String, body: JSONObject, point: Boolean = false) {
        db.insertOrThrow("pending_request", null, ContentValues().apply {
            put("method", method)
            put("path", path)
            put("body", body.toString())
            put("point", point)
        })
    }

    private fun state(db: SQLiteDatabase): Run? =
        db.rawQuery("SELECT state FROM recording WHERE id = 1", null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else {
                val state = JSONObject(cursor.getString(0))
                val segment = state.optJSONObject("session")?.let {
                    Segment(it.getString("id"), it.getLong("startedAt"), it.getInt("sequence"), it.getLong("lastPoint"))
                }
                Run(state.getString("id"), state.getLong("startedAt"), state.getInt("sessionCount"),
                    segment, state.getLong("lastSessionEnd"), state.optBoolean("parked"))
            }
        }

    private fun save(db: SQLiteDatabase, run: Run?) {
        val contents = run?.let {
            JSONObject().put("id", it.id).put("startedAt", it.startedAt).put("sessionCount", it.sessionCount)
                .put("lastSessionEnd", it.lastSessionEnd).put("parked", it.parked)
                .put("session", it.session?.let { segment ->
                    JSONObject().put("id", segment.id).put("startedAt", segment.startedAt)
                        .put("sequence", segment.sequence).put("lastPoint", segment.lastPoint)
                }).toString()
        }
        db.update("recording", ContentValues().apply { put("state", contents) }, "id = 1", null)
    }

    private fun transaction(action: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            action(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun time(timestamp: Long) = Instant.ofEpochMilli(timestamp).toString()

    private data class Run(val id: String, val startedAt: Long, var sessionCount: Int = 0,
        var session: Segment? = null, var lastSessionEnd: Long = 0, var parked: Boolean = false) {
        val tripPath get() = "/trips/$id"
        fun sessionPath(segment: Segment) = "$tripPath/sessions/${segment.id}"
    }

    private data class Segment(val id: String, val startedAt: Long, var sequence: Int = 0, var lastPoint: Long = 0)
    data class Request(val lastId: Long, val method: String, val path: String, val body: JSONObject)
}
