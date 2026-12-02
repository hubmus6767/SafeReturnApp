package com.example.safereturn

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.firestore.FirebaseFirestore

class CompassFragment : Fragment(R.layout.fragment_compass), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private lateinit var spinnerTargets: Spinner
    private lateinit var tvTargetName: TextView
    private lateinit var tvTargetCoords: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvCompassArrow: TextView
    private lateinit var tvAzimuth: TextView

    private val waypointsList = mutableListOf<Waypoint>()
    private var selectedTarget: Waypoint? = null
    private var currentLocation: Location? = null
    private var currentAzimuth = 0f

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        spinnerTargets = view.findViewById(R.id.spinnerTargets)
        tvTargetName = view.findViewById(R.id.tvTargetName)
        tvTargetCoords = view.findViewById(R.id.tvTargetCoords)
        tvDistance = view.findViewById(R.id.tvDistance)
        tvCompassArrow = view.findViewById(R.id.tvCompassArrow)
        tvAzimuth = view.findViewById(R.id.tvAzimuth)

        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        fetchCurrentLocation()
        fetchWaypoints()
    }

    private fun fetchCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    currentLocation = location
                    updateCompassDirection()
                }
            }
        }
    }

    private fun fetchWaypoints() {
        db.collection("waypoints").get().addOnSuccessListener { result ->
            waypointsList.clear()
            val names = mutableListOf("Wybierz punkt z bazy...")

            for (document in result) {
                val id = document.getString("id") ?: document.id
                val name = document.getString("name") ?: "Bez nazwy"
                val desc = document.getString("description") ?: ""
                val lat = document.getDouble("latitude") ?: 0.0
                val lon = document.getDouble("longitude") ?: 0.0

                val wp = Waypoint(id = id, name = name, description = desc, latitude = lat, longitude = lon)
                waypointsList.add(wp)
                names.add(name)
            }

            val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, names)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinnerTargets.adapter = adapter

            spinnerTargets.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                    if (position == 0) {
                        selectedTarget = null
                        tvTargetName.text = "Cel: Brak wybranego punktu"
                        tvTargetCoords.text = "Współrzędne: --"
                        tvDistance.text = "Odległość: --"
                        updateCompassDirection()
                    } else {
                        selectedTarget = waypointsList[position - 1]
                        selectedTarget?.let { target ->
                            tvTargetName.text = "Cel: ${target.name}"
                            tvTargetCoords.text = String.format("Szer: %.4f • Dł: %.4f", target.latitude, target.longitude)
                            updateCompassDirection()
                        }
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>) {}
            }
        }
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        fetchCurrentLocation()
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravity, 0, event.values.size)
            hasGravity = true
        } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, geomagnetic, 0, event.values.size)
            hasGeomagnetic = true
        }

        if (hasGravity && hasGeomagnetic) {
            val r = FloatArray(9)
            val i = FloatArray(9)
            if (SensorManager.getRotationMatrix(r, i, gravity, geomagnetic)) {
                val orientation = FloatArray(3)
                SensorManager.getOrientation(r, orientation)
                val azimuthInRadians = orientation[0]
                var azimuthInDegrees = Math.toDegrees(azimuthInRadians.toDouble()).toFloat()
                currentAzimuth = (azimuthInDegrees + 360) % 360

                tvAzimuth.text = String.format("Azymut urządzenia: %.0f°", currentAzimuth)
                updateCompassDirection()
            }
        }
    }

    private fun updateCompassDirection() {
        val target = selectedTarget
        val loc = currentLocation

        if (target != null && loc != null) {
            val targetLocation = Location("target").apply {
                latitude = target.latitude
                longitude = target.longitude
            }

            val bearing = loc.bearingTo(targetLocation) // Kierunek geograficzny do celu
            val distance = loc.distanceTo(targetLocation) // Odległość w metrach

            tvDistance.text = if (distance > 1000) {
                String.format("Odległość: %.2f km", distance / 1000)
            } else {
                String.format("Odległość: %.0f m", distance)
            }

            // Obrót strzałki względem tego, gdzie aktualnie patrzy telefon
            val rotationAngle = bearing - currentAzimuth
            tvCompassArrow.rotation = rotationAngle
        } else {
            // Jeśli brak celu, strzałka obraca się zgodnie z północą magnetyczną
            tvCompassArrow.rotation = -currentAzimuth
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}