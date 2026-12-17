package com.triprecap.mockup

import ai.pleos.playground.location.fused.FusedLocation
import ai.pleos.playground.location.fused.listener.FusedLocationListener
import ai.pleos.playground.location.fused.model.LocationData
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper

internal class PleosLocationMonitor(
    context: Context,
    onLocation: (LocationData) -> Unit,
    private val onStatus: (String?) -> Unit,
) {
    private val sdk = FusedLocation(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())
    private var initialized = false
    private var subscribed = false
    private val listener = object : FusedLocationListener {
        override fun onChanged(location: LocationData?) {
            main.post {
                if (!subscribed) return@post
                if (location == null) onStatus("Pleos 위치를 기다리는 중")
                else {
                    onStatus(null)
                    onLocation(location)
                }
            }
        }

        override fun onError(exception: Exception) {
            main.post { if (subscribed) onStatus("Pleos 위치를 수신할 수 없습니다.") }
        }
    }

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (subscribed) return true
        return try {
            if (!sdk.isSupported()) {
                onStatus("이 환경에서 Pleos 위치 SDK를 지원하지 않습니다.")
                return false
            }
            sdk.initialize()
            initialized = true
            subscribed = true
            sdk.registerFusedLocationCallback(listener)
            sdk.getLastKnownLocation(listener)
            true
        } catch (exception: Exception) {
            stop()
            onStatus("Pleos 위치 SDK 연결에 실패했습니다.")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        if (subscribed) runCatching { sdk.unregisterFusedLocationCallback(listener) }
        subscribed = false
        if (initialized) runCatching { sdk.release() }
        initialized = false
        main.removeCallbacksAndMessages(null)
    }
}
