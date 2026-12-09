package com.example.safereturn

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class NavigatorFragment : Fragment(R.layout.fragment_navigator), OnMapReadyCallback {

    private lateinit var mMap: GoogleMap
    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var tvCurrentCoordinates: TextView

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && ::mMap.isInitialized) {
                enableMyLocationAndCenterMap()
            } else if (!granted && isAdded) {
                Toast.makeText(requireContext(), "Uprawnienie do lokalizacji jest potrzebne do pokazania Twojej pozycji.", Toast.LENGTH_LONG).show()
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        tvCurrentCoordinates = view.findViewById(R.id.tvCurrentCoordinates)

        val mapFragment = childFragmentManager.findFragmentById(R.id.map) as SupportMapFragment?
        mapFragment?.getMapAsync(this)
    }

    override fun onResume() {
        super.onResume()
        if (::mMap.isInitialized) loadWaypointsOnMap()
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            enableMyLocationAndCenterMap()
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        loadWaypointsOnMap()
    }

    private fun enableMyLocationAndCenterMap() {
        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        try {
            mMap.isMyLocationEnabled = true
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (!isAdded || location == null) return@addOnSuccessListener
                val currentLatLng = LatLng(location.latitude, location.longitude)
                tvCurrentCoordinates.text = String.format(
                    Locale.getDefault(),
                    "Szerokość: %.4f • Długość: %.4f",
                    location.latitude,
                    location.longitude
                )
                mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(currentLatLng, 15f))
            }
        } catch (_: SecurityException) {

        }
    }

    private fun loadWaypointsOnMap() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return

        db.collection("waypoints")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { result ->
                if (!isAdded || !::mMap.isInitialized) return@addOnSuccessListener
                mMap.clear()
                for (document in result) {
                    val name = document.getString("name") ?: "Punkt"
                    val lat = document.getDouble("latitude") ?: 0.0
                    val lon = document.getDouble("longitude") ?: 0.0

                    if (lat != 0.0 || lon != 0.0) {
                        mMap.addMarker(MarkerOptions().position(LatLng(lat, lon)).title(name))
                    }
                }
            }
            .addOnFailureListener { error ->
                if (isAdded) Toast.makeText(requireContext(), "Błąd pobierania punktów: ${error.message}", Toast.LENGTH_LONG).show()
            }
    }
}