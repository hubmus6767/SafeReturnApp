package com.example.safereturn

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.hardware.GeomagneticField
import android.os.Bundle
import android.os.Looper
import android.view.Surface
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale
import kotlin.math.roundToInt

class CompassFragment : Fragment(R.layout.fragment_compass), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var rotationVectorSensor: Sensor? = null
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false
    private var hasHeading = false

    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var spinnerTargets: Spinner
    private lateinit var tvTargetName: TextView
    private lateinit var tvTargetCoords: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvAzimuth: TextView
    private lateinit var tvCompassStatus: TextView
    private lateinit var compassView: CompassView

    private val waypointsList = mutableListOf<Waypoint>()
    private var selectedTarget: Waypoint? = null
    private var currentLocation: Location? = null
    private var currentAzimuth = 0f
    private var magneticDeclination = 0f
    private var locationUpdatesStarted = false

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startLocationUpdates()
            else if (isAdded) tvCompassStatus.text = "Brak uprawnienia GPS — nie można obliczyć dystansu do celu."
        }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            currentLocation = location
            magneticDeclination = GeomagneticField(
                location.latitude.toFloat(),
                location.longitude.toFloat(),
                location.altitude.toFloat(),
                System.currentTimeMillis()
            ).declination
            updateCompassDirection()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        spinnerTargets = view.findViewById(R.id.spinnerTargets)
        tvTargetName = view.findViewById(R.id.tvTargetName)
        tvTargetCoords = view.findViewById(R.id.tvTargetCoords)
        tvDistance = view.findViewById(R.id.tvDistance)
        tvAzimuth = view.findViewById(R.id.tvAzimuth)
        tvCompassStatus = view.findViewById(R.id.tvCompassStatus)
        compassView = view.findViewById(R.id.compassView)

        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        updateCompassDirection()
    }

    override fun onResume() {
        super.onResume()
        fetchWaypoints()
        registerCompassSensors()

        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startLocationUpdates()
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        locationUpdatesStarted = false
    }

    private fun registerCompassSensors() {
        val sensor = rotationVectorSensor
        if (sensor != null) {
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
            tvCompassStatus.text = "Kompas korzysta z czujnika wektorowego urządzenia."
        } else if (accelerometer != null && magnetometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
            sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI)
            tvCompassStatus.text = "Kompas korzysta z akcelerometru i magnetometru. Trzymaj telefon z dala od magnesów."
        } else {
            tvCompassStatus.text = "Ten telefon nie udostępnia wymaganych czujników kompasu."
        }
    }

    private fun startLocationUpdates() {
        if (locationUpdatesStarted) return
        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(1500L)
            .build()

        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (isAdded && location != null) {
                    currentLocation = location
                    magneticDeclination = GeomagneticField(
                        location.latitude.toFloat(),
                        location.longitude.toFloat(),
                        location.altitude.toFloat(),
                        System.currentTimeMillis()
                    ).declination
                    updateCompassDirection()
                }
            }
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
            locationUpdatesStarted = true
        } catch (_: SecurityException) {
            tvCompassStatus.text = "Brak dostępu do lokalizacji."
        }
    }

    private fun fetchWaypoints() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            tvCompassStatus.text = "Zaloguj się, aby wybrać jeden ze swoich punktów."
            return
        }

        db.collection("waypoints")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { result ->
                if (!isAdded) return@addOnSuccessListener

                waypointsList.clear()
                val names = mutableListOf("Wybierz punkt docelowy...")

                for (document in result) {
                    val waypoint = Waypoint(
                        id = document.getString("id") ?: document.id,
                        userId = document.getString("userId") ?: uid,
                        name = document.getString("name") ?: "Bez nazwy",
                        description = document.getString("description") ?: "",
                        latitude = document.getDouble("latitude") ?: 0.0,
                        longitude = document.getDouble("longitude") ?: 0.0,
                        isPrivate = document.getBoolean("isPrivate") ?: false,
                        timestamp = document.getLong("timestamp") ?: System.currentTimeMillis()
                    )
                    waypointsList.add(waypoint)
                    names.add(waypoint.name)
                }

                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, names)
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                spinnerTargets.adapter = adapter

                spinnerTargets.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>, itemView: View?, position: Int, id: Long) {
                        selectedTarget = if (position == 0) null else waypointsList.getOrNull(position - 1)
                        val target = selectedTarget
                        if (target == null) {
                            tvTargetName.text = "Cel: nie wybrano"
                            tvTargetCoords.text = "Współrzędne celu: —"
                        } else {
                            tvTargetName.text = "Cel: ${target.name}"
                            tvTargetCoords.text = String.format(
                                Locale.getDefault(),
                                "%.5f°, %.5f°",
                                target.latitude,
                                target.longitude
                            )
                        }
                        updateCompassDirection()
                    }

                    override fun onNothingSelected(parent: AdapterView<*>) {
                        selectedTarget = null
                        updateCompassDirection()
                    }
                }
            }
            .addOnFailureListener { error ->
                if (isAdded) tvCompassStatus.text = "Nie udało się pobrać punktów: ${error.localizedMessage}"
            }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return

        val rotationMatrix = FloatArray(9)
        val validMatrix = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                true
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val alpha = 0.85f
                for (i in 0..2) gravity[i] = alpha * gravity[i] + (1f - alpha) * event.values[i]
                hasGravity = true
                hasGravity && hasGeomagnetic && SensorManager.getRotationMatrix(
                    rotationMatrix, null, gravity, geomagnetic
                )
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                hasGeomagnetic = true
                hasGravity && hasGeomagnetic && SensorManager.getRotationMatrix(
                    rotationMatrix, null, gravity, geomagnetic
                )
            }
            else -> false
        }
        if (!validMatrix) return

        val remappedMatrix = FloatArray(9)
        val (axisX, axisY) = when (requireActivity().windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> Pair(SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X)
            Surface.ROTATION_180 -> Pair(SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y)
            Surface.ROTATION_270 -> Pair(SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X)
            else -> Pair(SensorManager.AXIS_X, SensorManager.AXIS_Y)
        }
        if (!SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)) return

        val orientation = FloatArray(3)
        SensorManager.getOrientation(remappedMatrix, orientation)
        val magneticHeading = Math.toDegrees(orientation[0].toDouble()).toFloat()
        val trueHeading = normalizeDegrees(magneticHeading + magneticDeclination)

        if (!hasHeading) {
            currentAzimuth = trueHeading
            hasHeading = true
        } else {
            // Wygładzanie po okręgu: unika skoku przy przejściu np. z 359° na 0°.
            val difference = ((trueHeading - currentAzimuth + 540f) % 360f) - 180f
            currentAzimuth = normalizeDegrees(currentAzimuth + difference * 0.18f)
        }
        updateCompassDirection()
    }

    private fun updateCompassDirection() {
        if (!::compassView.isInitialized) return

        val target = selectedTarget
        val location = currentLocation
        if (target != null && location != null) {
            val destination = Location("target").apply {
                latitude = target.latitude
                longitude = target.longitude
            }
            val bearing = normalizeDegrees(location.bearingTo(destination))
            val distanceMeters = location.distanceTo(destination)
            compassView.updateCompass(currentAzimuth, bearing)
            tvDistance.text = if (distanceMeters >= 1000f) {
                String.format(Locale.getDefault(), "Odległość: %.2f km", distanceMeters / 1000f)
            } else {
                String.format(Locale.getDefault(), "Odległość: %.0f m", distanceMeters)
            }
        } else {
            compassView.updateCompass(currentAzimuth, null)
            tvDistance.text = if (target == null) "Odległość: wybierz punkt docelowy" else "Odległość: oczekiwanie na GPS"
        }

        tvAzimuth.text = String.format(
            Locale.getDefault(),
            "Kierunek telefonu: %03d° • %s",
            currentAzimuth.roundToInt() % 360,
            cardinalDirection(currentAzimuth)
        )
    }

    private fun cardinalDirection(degrees: Float): String {
        val directions = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val index = ((normalizeDegrees(degrees) + 22.5f) / 45f).toInt() % directions.size
        return directions[index]
    }

    private fun normalizeDegrees(value: Float): Float = (value % 360f + 360f) % 360f

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE && isAdded) {
            tvCompassStatus.text = "Niska dokładność kompasu. Oddal telefon od metalowych i magnetycznych przedmiotów."
        }
    }
}