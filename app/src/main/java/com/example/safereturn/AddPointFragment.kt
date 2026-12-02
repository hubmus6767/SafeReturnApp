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
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.firestore.FirebaseFirestore

class AddPointFragment : Fragment(R.layout.fragment_add_point) {

    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var tvCurrentCoordinates: TextView

    private var currentLatitude: Double = 49.621435 // Wartość domyślna w razie braku odczytu
    private var currentLongitude: Double = 20.704210

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        val etName = view.findViewById<EditText>(R.id.etPointName)
        val etDesc = view.findViewById<EditText>(R.id.etPointDesc)
        val switchPrivate = view.findViewById<Switch>(R.id.switchPrivate)
        val btnSave = view.findViewById<Button>(R.id.btnSavePoint)
        tvCurrentCoordinates = view.findViewById(R.id.tvCurrentCoordinates)

        // pobranie aktualnej pozycji GPS
        fetchCurrentLocation()

        btnSave.setOnClickListener {
            val name = etName.text.toString().trim()
            val description = etDesc.text.toString().trim()
            val isPrivate = switchPrivate.isChecked

            if (name.isNotEmpty()) {
                val waypointId = db.collection("waypoints").document().id
                val waypoint = Waypoint(
                    id = waypointId,
                    name = name,
                    description = description,
                    latitude = currentLatitude,  // Użycie dynamicznie pobranych współrzędnych
                    longitude = currentLongitude,
                    isPrivate = isPrivate
                )

                db.collection("waypoints").document(waypointId)
                    .set(waypoint)
                    .addOnSuccessListener {
                        Toast.makeText(requireContext(), "Punkt zapisany w chmurze!", Toast.LENGTH_SHORT).show()
                        etName.text.clear()
                        etDesc.text.clear()
                        switchPrivate.isChecked = false
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(requireContext(), "Błąd zapisu: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            } else {
                Toast.makeText(requireContext(), "Wpisz nazwę punktu!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun fetchCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    currentLatitude = location.latitude
                    currentLongitude = location.longitude
                    tvCurrentCoordinates.text = String.format("Szerokość: %.6f N\nDługość: %.6f E", currentLatitude, currentLongitude)
                } else {
                    tvCurrentCoordinates.text = "Brak odczytu GPS. Użyto domyślnych."
                }
            }
        } else {
            tvCurrentCoordinates.text = "Brak uprawnień do lokalizacji GPS."
        }
    }
}