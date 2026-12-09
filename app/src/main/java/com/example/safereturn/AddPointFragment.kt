package com.example.safereturn

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class AddPointFragment : Fragment(R.layout.fragment_add_point) {

    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var tvCurrentCoordinates: TextView

    private var currentLocation: Location? = null

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                fetchCurrentLocation()
            } else {
                tvCurrentCoordinates.text = "Brak uprawnienia do lokalizacji. Nie można zapisać punktu."
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        val etName = view.findViewById<EditText>(R.id.etPointName)
        val etDesc = view.findViewById<EditText>(R.id.etPointDesc)
        val switchPrivate = view.findViewById<Switch>(R.id.switchPrivate)
        val btnSave = view.findViewById<Button>(R.id.btnSavePoint)
        tvCurrentCoordinates = view.findViewById(R.id.tvCurrentCoordinates)

        fetchCurrentLocation()

        btnSave.setOnClickListener {
            val currentUser = auth.currentUser
            if (currentUser == null) {
                Toast.makeText(requireContext(), "Zaloguj się, aby zapisać punkt.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val name = etName.text.toString().trim()
            val description = etDesc.text.toString().trim()
            val location = currentLocation

            if (name.isBlank()) {
                Toast.makeText(requireContext(), "Wpisz nazwę punktu.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (location == null) {
                Toast.makeText(requireContext(), "Nie udało się pobrać GPS. Spróbuj ponownie.", Toast.LENGTH_SHORT).show()
                fetchCurrentLocation()
                return@setOnClickListener
            }

            val waypointId = db.collection("waypoints").document().id
            val waypoint = Waypoint(
                id = waypointId,
                userId = currentUser.uid,
                name = name,
                description = description,
                latitude = location.latitude,
                longitude = location.longitude,
                isPrivate = switchPrivate.isChecked
            )

            db.collection("waypoints").document(waypointId)
                .set(waypoint)
                .addOnSuccessListener {
                    if (!isAdded) return@addOnSuccessListener
                    Toast.makeText(requireContext(), "Punkt zapisany na Twoim koncie.", Toast.LENGTH_SHORT).show()
                    etName.text.clear()
                    etDesc.text.clear()
                    switchPrivate.isChecked = false
                }
                .addOnFailureListener { error ->
                    if (!isAdded) return@addOnFailureListener
                    Toast.makeText(requireContext(), "Błąd zapisu: ${error.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun fetchCurrentLocation() {
        if (ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }

        tvCurrentCoordinates.text = "Pobieranie lokalizacji GPS..."
        fusedLocationClient.lastLocation
            .addOnSuccessListener { location: Location? ->
                if (!isAdded) return@addOnSuccessListener
                if (location != null) {
                    currentLocation = location
                    tvCurrentCoordinates.text = String.format(
                        Locale.getDefault(),
                        "Szerokość: %.6f\nDługość: %.6f",
                        location.latitude,
                        location.longitude
                    )
                } else {
                    currentLocation = null
                    tvCurrentCoordinates.text = "Brak ostatniego odczytu GPS. Włącz lokalizację i spróbuj ponownie."
                }
            }
            .addOnFailureListener { error ->
                if (!isAdded) return@addOnFailureListener
                currentLocation = null
                tvCurrentCoordinates.text = "Nie udało się pobrać GPS: ${error.localizedMessage ?: "nieznany błąd"}"
            }
    }
}