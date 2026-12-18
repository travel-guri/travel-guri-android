package com.triprecap.mockup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.time.YearMonth
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class TravelApi(private val origin: String, private val installation: Installation) {

    internal val installationId get() = installation.id

    fun enroll(vin: String) = request("POST", "/devices/pleos",
        JSONObject().put("installationId", installation.id).put("pleosVehicleId", vin))

    fun listTrips() = request("GET", "/trips") as JSONArray
    fun monthPage(month: YearMonth, limit: Int, offset: Int): JSONArray {
        fun boundary(value: YearMonth) = android.net.Uri.encode(
            value.atDay(1).atStartOfDay(calendarZone).toOffsetDateTime().toString()
        )
        val range = "from=${boundary(month)}&to=${boundary(month.plusMonths(1))}"
        return request("GET", "/trips?$range&limit=$limit&offset=$offset") as JSONArray
    }

    fun trip(id: String) = request("GET", "/trips/$id") as JSONObject
    fun map(id: String) = request("GET", "/trips/$id/map") as JSONObject
    fun visits(id: String) = request("GET", "/trips/$id/visits") as JSONArray

    fun saveVisit(tripId: String, visitId: String, visit: JSONObject) =
        request("PUT", "/trips/$tripId/visits/$visitId", visit)

    fun excludeVisit(tripId: String, visitId: String) =
        request("DELETE", "/trips/$tripId/visits/$visitId")

    fun share(id: String, revision: Long, selection: JSONObject?) =
        request("POST", "/trips/$id/${if (selection == null) "post" else "publish"}?revision=$revision", selection) as JSONObject
    fun posts(limit: Int, offset: Int, saved: Boolean) = request("GET", "/posts?limit=$limit&offset=$offset&saved=$saved") as JSONArray
    fun post(id: String) = request("GET", "/posts/$id") as JSONObject
    fun unpublish(id: String) = request("DELETE", "/posts/$id")

    fun recap(id: String) = request("GET", "/trips/$id/recap") as JSONObject
    fun retryRecap(id: String) = request("POST", "/trips/$id/recap/retry")
    private val retiredPhotoIds by lazy {
        (0..2).map { UUID.nameUUIDFromBytes("gangneung-v1:$installationId:photo-$it".toByteArray()).toString() }.toSet()
    }

    fun photos(id: String): JSONArray {
        val result = request("GET", "/trips/$id/photos") as JSONArray
        return JSONArray(result.objects().filterNot { it.getString("photoId") in retiredPhotoIds })
    }
    fun uploadLink(id: String) = request("POST", "/trips/$id/photo-upload-sessions") as JSONObject
    fun matchPhoto(id: String, photo: String, visit: String?) =
        request("PUT", "/trips/$id/photos/$photo/match", JSONObject().put("visitId", visit ?: JSONObject.NULL))

    fun photo(id: String, photo: String, shared: Boolean = false): Bitmap {
        val connection = open("GET", if (shared) "/posts/$id/images/$photo" else "/trips/$id/photos/$photo/content")
        try {
            val status = connection.responseCode
            if (status != 200) throw TravelApiError(status)
            val bytes = connection.inputStream.use { it.readBytes() }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1280) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw IOException()
        } finally {
            connection.disconnect()
        }
    }

    private fun open(method: String, path: String): HttpURLConnection {
        val connection = URL("$origin/api/v1$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = if (path.contains("/publish?")) 60_000 else 8_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Authorization", "Bearer ${installation.token}")
        connection.useCaches = false
        return connection
    }

    fun request(method: String, path: String, data: JSONObject? = null): Any? {
        val connection = open(method, path)
        try {
            if (data != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(data.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw TravelApiError(status)
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = reader.readText()
                if (text.isBlank()) null else JSONTokener(text).nextValue()
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal class TravelApiError(val status: Int) : IOException("여행 서버 응답 $status")

internal class Installation(context: Context, namespace: String) {

    private val preferences = context.getSharedPreferences("travel_installation_$namespace", Context.MODE_PRIVATE)
    private val keyAlias = "travel-installation-$namespace"
    private val random = SecureRandom()
    private val encoding = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

    val id: String
    val token: String

    init {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val oldId = preferences.getString("id", null)
        if (oldId == null) {
            val newToken = ByteArray(32).also(random::nextBytes)
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            keyGenerator.init(
                KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keyGenerator.generateKey())
            id = UUID.randomUUID().toString()
            token = Base64.encodeToString(newToken, encoding)
            check(preferences.edit().putString("id", id)
                .putString("iv", Base64.encodeToString(cipher.iv, encoding))
                .putString("credential", Base64.encodeToString(cipher.doFinal(newToken), encoding))
                .commit())
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val key = store.getKey(keyAlias, null) as SecretKey
            val iv = Base64.decode(preferences.getString("iv", null), encoding)
            val secret = Base64.decode(preferences.getString("credential", null), encoding)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            id = oldId
            token = Base64.encodeToString(cipher.doFinal(secret), encoding)
        }
    }
}
