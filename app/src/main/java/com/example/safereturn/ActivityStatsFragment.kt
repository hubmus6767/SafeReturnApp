package com.example.safereturn

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale
import kotlin.math.sqrt


class ActivityStatsFragment : Fragment(R.layout.fragment_activity_stats), SensorEventListener {

    companion object {
        private const val METERS_PER_STEP = 0.75f
        private const val PREFS_PREFIX = "SafeReturnActivityStats_"
        private const val KEY_TOTAL_STEPS = "total_steps"
    }

    private lateinit var sensorManager: SensorManager
    private lateinit var tvTrackingStatus: TextView
    private lateinit var tvSessionSteps: TextView
    private lateinit var tvSessionDistance: TextView
    private lateinit var tvTotalSteps: TextView
    private lateinit var tvTotalDistance: TextView
    private lateinit var tvSensorInfo: TextView
    private lateinit var btnToggleTracking: Button

    private var userId: String? = null
    private var totalSteps = 0L
    private var sessionSteps = 0L
    private var trackingActive = false
    private var sensorRegistered = false
    private var activeSensor: Sensor? = null
    private var usingAccelerometerFallback = false


    private var gravityMagnitude = 0f
    private var aboveStepThreshold = false
    private var lastDetectedStepAt = 0L

    private val activityPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startTracking()
            else if (isAdded) tvTrackingStatus.text = "Brak zgody na rozpoznawanie aktywności. Licznik nie został uruchomiony."
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvTrackingStatus = view.findViewById(R.id.tvTrackingStatus)
        tvSessionSteps = view.findViewById(R.id.tvSessionSteps)
        tvSessionDistance = view.findViewById(R.id.tvSessionDistance)
        tvTotalSteps = view.findViewById(R.id.tvTotalSteps)
        tvTotalDistance = view.findViewById(R.id.tvTotalDistance)
        tvSensorInfo = view.findViewById(R.id.tvSensorInfo)
        btnToggleTracking = view.findViewById(R.id.btnToggleTracking)

        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        userId = FirebaseAuth.getInstance().currentUser?.uid

        val uid = userId
        if (uid == null) {
            tvTrackingStatus.text = "Zaloguj się, aby zapisywać statystyki swojej aktywności."
            btnToggleTracking.isEnabled = false
            return
        }

        val preferences = requireContext().getSharedPreferences(PREFS_PREFIX + uid, Context.MODE_PRIVATE)
        totalSteps = preferences.getLong(KEY_TOTAL_STEPS, 0L)
        updateStatistics()

        btnToggleTracking.setOnClickListener {
            if (trackingActive) {
                stopTracking("Pomiar został zatrzymany.")
            } else {
                requestPermissionAndStart()
            }
        }

        tvTrackingStatus.text = "Naciśnij przycisk, aby rozpocząć liczenie kroków."
        tvSensorInfo.text = "Długość kroku przyjęta do obliczeń: 75 cm."
    }

    override fun onResume() {
        super.onResume()
        if (trackingActive) registerStepSensor()
    }

    override fun onPause() {
        super.onPause()
        if (trackingActive) {
            unregisterStepSensor()
            trackingActive = false
            if (::btnToggleTracking.isInitialized) {
                btnToggleTracking.text = "ROZPOCZNIJ POMIAR"
                tvTrackingStatus.text = "Pomiar wstrzymany po opuszczeniu zakładki Trasa. Uruchom go ponownie, aby kontynuować."
            }
        } else {
            unregisterStepSensor()
        }
    }

    private fun requestPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED
        ) {
            activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        } else {
            startTracking()
        }
    }

    private fun startTracking() {
        sessionSteps = 0L
        gravityMagnitude = 0f
        aboveStepThreshold = false
        lastDetectedStepAt = 0L

        val detector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        activeSensor = detector ?: accelerometer
        usingAccelerometerFallback = detector == null && accelerometer != null

        if (activeSensor == null) {
            tvTrackingStatus.text = "Ten telefon nie udostępnia czujnika potrzebnego do liczenia kroków."
            tvSensorInfo.text = "Brak czujnika Step Detector i akcelerometru."
            return
        }

        trackingActive = true
        btnToggleTracking.text = "ZATRZYMAJ POMIAR"
        tvTrackingStatus.text = "Pomiar aktywny. Trzymaj telefon przy sobie podczas marszu."
        tvSensorInfo.text = if (usingAccelerometerFallback) {
            "Tryb awaryjny: kroki są wykrywane z akcelerometru i mogą być mniej dokładne."
        } else {
            "Używany jest systemowy czujnik Step Detector oparty na ruchu urządzenia."
        }
        registerStepSensor()
    }

    private fun registerStepSensor() {
        if (!trackingActive || sensorRegistered) return
        val sensor = activeSensor ?: return

        val delay = if (usingAccelerometerFallback) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_NORMAL
        sensorRegistered = sensorManager.registerListener(this, sensor, delay)
        if (!sensorRegistered) {
            trackingActive = false
            btnToggleTracking.text = "ROZPOCZNIJ POMIAR"
            tvTrackingStatus.text = "Nie udało się uruchomić czujnika kroków."
        }
    }

    private fun unregisterStepSensor() {
        if (::sensorManager.isInitialized) sensorManager.unregisterListener(this)
        sensorRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        if (!trackingActive) return

        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                val detectedSteps = event.values.firstOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
                addSteps(detectedSteps.toLong())
            }
            Sensor.TYPE_ACCELEROMETER -> detectStepsFromAccelerometer(event.values)
        }
    }

    private fun detectStepsFromAccelerometer(values: FloatArray) {
        val magnitude = sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
        if (gravityMagnitude == 0f) gravityMagnitude = magnitude
        gravityMagnitude = 0.8f * gravityMagnitude + 0.2f * magnitude
        val linearAcceleration = magnitude - gravityMagnitude
        val now = android.os.SystemClock.elapsedRealtime()


        if (linearAcceleration > 1.2f && !aboveStepThreshold && now - lastDetectedStepAt > 320L) {
            addSteps(1L)
            lastDetectedStepAt = now
            aboveStepThreshold = true
        } else if (linearAcceleration < 0.25f) {
            aboveStepThreshold = false
        }
    }

    private fun addSteps(amount: Long) {
        if (amount <= 0L) return
        sessionSteps += amount
        totalSteps += amount

        val uid = userId ?: return
        requireContext().getSharedPreferences(PREFS_PREFIX + uid, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_TOTAL_STEPS, totalSteps)
            .apply()

        updateStatistics()
    }

    private fun stopTracking(message: String) {
        trackingActive = false
        unregisterStepSensor()
        btnToggleTracking.text = "ROZPOCZNIJ POMIAR"
        tvTrackingStatus.text = message
    }

    private fun updateStatistics() {
        if (!::tvSessionSteps.isInitialized) return
        tvSessionSteps.text = sessionSteps.toString()
        tvSessionDistance.text = String.format(Locale.getDefault(), "%.3f km", sessionSteps * METERS_PER_STEP / 1000f)
        tvTotalSteps.text = totalSteps.toString()
        tvTotalDistance.text = String.format(Locale.getDefault(), "%.3f km", totalSteps * METERS_PER_STEP / 1000f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
