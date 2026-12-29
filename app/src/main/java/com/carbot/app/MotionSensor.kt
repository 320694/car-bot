package com.carbot.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import java.util.Locale
import kotlin.math.sqrt

// Works for any mounting angle of an upright phone, so no calibration is needed.
class MotionSensor(private val context: Context, private val send: (String) -> Unit) :
    SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locations = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val up = floatArrayOf(0f, 1f, 0f)
    private var lat = 0f
    private var fwd = 0f
    private var kmh = 0f
    private var lastSent = 0L

    fun start() {
        stop()
        listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION).forEach { type ->
            sensors.getDefaultSensor(type)?.let {
                sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
        }
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
            }
        }
    }

    fun stop() {
        sensors.unregisterListener(this)
        locations.removeUpdates(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (event.sensor.type == Sensor.TYPE_GRAVITY) {
            val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            if (n > 1f) for (i in 0..2) up[i] = v[i] / n
            return
        }
        // forward = back of the phone, projected on the horizontal plane
        var fx = up[2] * up[0]
        var fy = up[2] * up[1]
        var fz = up[2] * up[2] - 1f
        var n = sqrt(fx * fx + fy * fy + fz * fz)
        if (n < 0.3f) { // phone lying flat: assume its top points forward
            fx = 0f; fy = 1f; fz = 0f; n = 1f
        }
        fx /= n; fy /= n; fz /= n
        val rx = fy * up[2] - fz * up[1]
        val ry = fz * up[0] - fx * up[2]
        val rz = fx * up[1] - fy * up[0]
        lat = lat * 0.8f + (v[0] * rx + v[1] * ry + v[2] * rz) * 0.2f
        fwd = fwd * 0.8f + (v[0] * fx + v[1] * fy + v[2] * fz) * 0.2f

        val now = SystemClock.elapsedRealtime()
        if (now - lastSent >= 100) {
            lastSent = now
            send(String.format(Locale.US, "onMotion(%.2f,%.2f,%.1f)", lat, fwd, kmh))
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onLocationChanged(location: Location) {
        if (location.hasSpeed()) kmh = location.speed * 3.6f
    }
    @Deprecated("Needed on old Android versions")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { kmh = 0f }
}
