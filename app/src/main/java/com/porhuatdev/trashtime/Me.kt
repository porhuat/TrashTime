package com.porhuatdev.trashtime

import android.app.Activity
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2

// Follows where the user is and which way the phone faces, only while the app is open.
// The position stays on the phone and is never saved.
class Me(private val activity: Activity, private val map: TruckMap) : LocationListener, SensorEventListener {
    private val places = activity.getSystemService(LocationManager::class.java)
    private val sensors = activity.getSystemService(SensorManager::class.java)
    private val rotation = FloatArray(9)
    private var north = 0f       // how far the compass is off from true north here
    private var sent = -1000f
    private var sentAt = 0L

    fun start() {
        if (!hasLocation(activity)) return
        val provider = bestProvider(places) ?: return
        try {
            places.requestLocationUpdates(provider, 3_000L, 3f, this, activity.mainLooper)
        } catch (e: SecurityException) {
            return
        }
        sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        places.removeUpdates(this)
        sensors.unregisterListener(this)
    }

    override fun onLocationChanged(location: Location) {
        north = GeomagneticField(
            location.latitude.toFloat(), location.longitude.toFloat(), 0f, System.currentTimeMillis()
        ).declination
        map.here(location.latitude, location.longitude)
    }

    override fun onProviderEnabled(provider: String) {}

    override fun onProviderDisabled(provider: String) {}

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        // The top of the screen, as [east, north]. It depends on how the screen is turned.
        val (column, sign) = when (activity.display?.rotation) {
            Surface.ROTATION_90 -> Pair(0, 1)
            Surface.ROTATION_180 -> Pair(1, -1)
            Surface.ROTATION_270 -> Pair(0, -1)
            else -> Pair(1, 1)
        }
        // Add the way the back of the phone looks, so it also works when the phone is held upright.
        val east = sign * rotation[column] - rotation[2]
        val toNorth = sign * rotation[column + 3] - rotation[5]
        val facing = Math.toDegrees(atan2(east, toNorth).toDouble()).toFloat() + north

        val time = System.currentTimeMillis()
        val turned = abs((facing - sent + 540f) % 360f - 180f)
        if (turned < 3f || time - sentAt < 80) return
        sent = facing
        sentAt = time
        map.facing(facing)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
}
