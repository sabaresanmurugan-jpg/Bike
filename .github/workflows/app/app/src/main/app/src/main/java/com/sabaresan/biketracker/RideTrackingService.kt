package com.sabaresan.biketracker

import android.app.*
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import org.osmdroid.util.GeoPoint
import kotlin.math.max

class RideTrackingService : Service() {

    private lateinit var fusedClient: FusedLocationProviderClient
    private var lastLocation: Location? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (!RideStore.isTracking || RideStore.isPaused) return

            for (loc in result.locations) {
                if (loc.hasAccuracy() && loc.accuracy > 25f) continue

                val speedKmh = if (loc.hasSpeed()) max(0f, loc.speed * 3.6f) else 0f
                if (speedKmh > 190f) continue

                val prev = lastLocation
                var addedKm = 0.0
                if (prev != null) {
                    val meters = prev.distanceTo(loc)
                    if (speedKmh < 1.5f && meters < 5f) continue
                    if (meters >= 3f) addedKm = meters / 1000.0
                }

                lastLocation = loc
                RideStore.distanceKm += addedKm
                RideStore.currentSpeedKmh = speedKmh
                RideStore.routePoints.add(GeoPoint(loc.latitude, loc.longitude))
                RideStore.onUpdate?.invoke()

                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(101, buildNotification())
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("bike_ride", "Bike Ride Tracking", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "START" -> {
                lastLocation = null
                RideStore.reset()
                RideStore.isTracking = true
                startForeground(101, buildNotification())
                val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
                    .setMinUpdateDistanceMeters(4f)
                    .build()
                try {
                    fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
                } catch (_: SecurityException) {
                    stopSelf()
                }
            }
            "PAUSE" -> {
                RideStore.isPaused = true
                RideStore.onUpdate?.invoke()
            }
            "RESUME" -> {
                RideStore.isPaused = false
                RideStore.onUpdate?.invoke()
            }
            "STOP" -> {
                fusedClient.removeLocationUpdates(locationCallback)
                RideStore.isTracking = false
                RideStore.isPaused = false
                RideStore.onUpdate?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, "bike_ride")
            .setContentTitle("Bike Ride Tracking Active")
            .setContentText("Distance: ${"%.2f".format(RideStore.distanceKm)} km | Speed: ${"%.1f".format(RideStore.currentSpeedKmh)} km/h")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }
}

object RideStore {
    var isTracking = false
    var isPaused = false
    var distanceKm = 0.0
    var currentSpeedKmh = 0f
    val routePoints = mutableListOf<GeoPoint>()
    var onUpdate: (() -> Unit)? = null

    fun reset() {
        distanceKm = 0.0
        currentSpeedKmh = 0f
        routePoints.clear()
    }
}
