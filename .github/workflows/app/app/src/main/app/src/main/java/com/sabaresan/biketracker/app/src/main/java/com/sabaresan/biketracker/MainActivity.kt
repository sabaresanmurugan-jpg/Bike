package com.sabaresan.biketracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.preference.PreferenceManager
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var statsText: TextView
    private lateinit var startStopBtn: Button
    private lateinit var pauseResumeBtn: Button
    private lateinit var routeLine: Polyline
    private var myLocationOverlay: MyLocationNewOverlay? = null

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { setupLocationOverlay() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        Configuration.getInstance().userAgentValue = packageName

        val root = FrameLayout(this)

        mapView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(13.0827, 80.2707))
        }
        routeLine = Polyline().apply {
            outlinePaint.color = Color.parseColor("#E53935")
            outlinePaint.strokeWidth = 12f
        }
        mapView.overlays.add(routeLine)
        root.addView(mapView)

        val bottomCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EE1E1E1E"))
            setPadding(36, 32, 36, 36)
        }

        statsText = TextView(this).apply {
            text = "Distance: 0.00 km   |   Speed: 0.0 km/h"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(0, 0, 0, 24)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        startStopBtn = Button(this).apply {
            text = "Start Ride"
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (!RideStore.isTracking) sendServiceAction("START")
                else sendServiceAction("STOP")
            }
        }

        pauseResumeBtn = Button(this).apply {
            text = "Pause"
            isEnabled = false
            setOnClickListener {
                if (!RideStore.isPaused) sendServiceAction("PAUSE")
                else sendServiceAction("RESUME")
            }
        }

        val btnParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(8, 0, 8, 0)
        }
        btnRow.addView(startStopBtn, btnParams)
        btnRow.addView(pauseResumeBtn, btnParams)

        bottomCard.addView(statsText)
        bottomCard.addView(btnRow)

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(bottomCard, cardParams)
        setContentView(root)

        requestPermissionsIfNeeded()

        RideStore.onUpdate = { runOnUiThread { refreshUi() } }
        refreshUi()
    }

    private fun requestPermissionsIfNeeded() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        else setupLocationOverlay()
    }

    private fun setupLocationOverlay() {
        if (myLocationOverlay != null) return
        myLocationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(this), mapView).apply {
            enableMyLocation()
            enableFollowLocation()
        }
        mapView.overlays.add(myLocationOverlay)
    }

    private fun sendServiceAction(action: String) {
        val intent = Intent(this, RideTrackingService::class.java).apply { this.action = action }
        if (action == "START" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun refreshUi() {
        statsText.text = "Distance: ${"%.2f".format(RideStore.distanceKm)} km   |   Speed: ${"%.1f".format(RideStore.currentSpeedKmh)} km/h"
        if (RideStore.isTracking) {
            startStopBtn.text = "Stop Ride"
            startStopBtn.setBackgroundColor(Color.parseColor("#C62828"))
            pauseResumeBtn.isEnabled = true
            pauseResumeBtn.text = if (RideStore.isPaused) "Resume" else "Pause"
        } else {
            startStopBtn.text = "Start Ride"
            startStopBtn.setBackgroundColor(Color.parseColor("#2E7D32"))
            pauseResumeBtn.isEnabled = false
            pauseResumeBtn.text = "Pause"
        }
        routeLine.setPoints(ArrayList(RideStore.routePoints))
        RideStore.routePoints.lastOrNull()?.let { mapView.controller.animateTo(it) }
        mapView.invalidate()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }
}
