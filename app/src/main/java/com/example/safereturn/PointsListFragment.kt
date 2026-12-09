package com.example.safereturn

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class PointsListFragment : Fragment(R.layout.fragment_points_list) {

    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth
    private lateinit var recyclerPublic: RecyclerView
    private lateinit var recyclerPrivate: RecyclerView

    private val publicList = mutableListOf<Waypoint>()
    private val privateList = mutableListOf<Waypoint>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()

        recyclerPublic = view.findViewById(R.id.recyclerPublicPoints)
        recyclerPrivate = view.findViewById(R.id.recyclerPrivatePoints)

        recyclerPublic.layoutManager = LinearLayoutManager(requireContext())
        recyclerPrivate.layoutManager = LinearLayoutManager(requireContext())

        view.findViewById<Button>(R.id.btnOpenAddPoint).setOnClickListener {
            findNavController().navigate(R.id.action_pointsListFragment_to_addPointFragment)
        }

    }

    override fun onResume() {
        super.onResume()
        if (::db.isInitialized) fetchWaypoints()
    }

    private fun fetchWaypoints() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(requireContext(), "Zaloguj się, aby zobaczyć swoje punkty.", Toast.LENGTH_SHORT).show()
            publicList.clear()
            privateList.clear()
            recyclerPublic.adapter = WaypointAdapter(publicList)
            recyclerPrivate.adapter = WaypointAdapter(privateList)
            return
        }

        db.collection("waypoints")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { result ->
                if (!isAdded) return@addOnSuccessListener

                publicList.clear()
                privateList.clear()

                for (document in result) {
                    val isPrivate = document.getBoolean("isPrivate")
                        ?: document.getBoolean("private")
                        ?: false

                    val waypoint = Waypoint(
                        id = document.getString("id") ?: document.id,
                        userId = document.getString("userId") ?: uid,
                        name = document.getString("name") ?: "Nieznany punkt",
                        description = document.getString("description") ?: "",
                        latitude = document.getDouble("latitude") ?: 0.0,
                        longitude = document.getDouble("longitude") ?: 0.0,
                        isPrivate = isPrivate,
                        timestamp = document.getLong("timestamp") ?: System.currentTimeMillis()
                    )

                    if (isPrivate) privateList.add(waypoint) else publicList.add(waypoint)
                }

                recyclerPublic.adapter = WaypointAdapter(publicList)
                recyclerPrivate.adapter = WaypointAdapter(privateList)
            }
            .addOnFailureListener { error ->
                if (!isAdded) return@addOnFailureListener
                Toast.makeText(requireContext(), "Błąd pobierania punktów: ${error.message}", Toast.LENGTH_LONG).show()
            }
    }
}