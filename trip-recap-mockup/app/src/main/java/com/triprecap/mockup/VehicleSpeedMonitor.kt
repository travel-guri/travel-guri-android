package com.triprecap.mockup

import android.annotation.SuppressLint
import android.car.Car
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.round

internal class VehicleSpeedMonitor(context: Context, private val onSpeed: (Double?) -> Unit) {
    private val context = context.applicationContext
    private var car: Car? = null
    private var propertyManager: CarPropertyManager? = null
    private var lastSampleAt = 0L
    private var speedKph: Double? = null

    private val listener = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(value: CarPropertyValue<*>) {
            val speed = (value.value as? Float)?.takeIf {
                value.status == CarPropertyValue.STATUS_AVAILABLE && it.isFinite()
            }?.let { round(abs(it.toDouble()) * 360.0) / 100.0 }
            lastSampleAt = SystemClock.elapsedRealtime()
            speedKph = speed
            onSpeed(speed)
        }

        override fun onErrorEvent(propertyId: Int, areaId: Int) = clearSpeed()
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun start() {
        if (car != null) return
        car = Car.createCar(context, null, Car.CAR_WAIT_TIMEOUT_DO_NOT_WAIT) { connected, ready ->
            if (ready) {
                val manager = connected.getCarManager(Car.PROPERTY_SERVICE) as? CarPropertyManager
                val registered = runCatching {
                    manager?.registerCallback(
                        listener, VehiclePropertyIds.PERF_VEHICLE_SPEED,
                        CarPropertyManager.SENSOR_RATE_NORMAL,
                    ) == true
                }.getOrDefault(false)
                if (registered) propertyManager = manager
            } else {
                propertyManager = null
                clearSpeed()
            }
        }
    }

    fun recentSpeed(): Double? =
        speedKph?.takeIf { SystemClock.elapsedRealtime() - lastSampleAt <= 5_000 }

    @Suppress("DEPRECATION")
    fun stop() {
        runCatching { propertyManager?.unregisterCallback(listener) }
        propertyManager = null
        runCatching { car?.disconnect() }
        car = null
        clearSpeed()
    }

    private fun clearSpeed() {
        speedKph = null
        onSpeed(null)
    }
}
