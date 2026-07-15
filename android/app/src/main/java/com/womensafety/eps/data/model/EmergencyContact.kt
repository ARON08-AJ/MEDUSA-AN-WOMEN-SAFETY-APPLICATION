package com.womensafety.eps.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Emergency contact entity for SOS alerts
 */
@Entity(tableName = "emergency_contacts")
data class EmergencyContact(
    @PrimaryKey
    val contactId: String,
    val name: String,
    val phone: String,
    val email: String = "",
    val relationship: String = "",
    val priority: Int = 0, // Higher number = higher priority
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * SOS Event log - records when SOS was triggered and sent
 */
@Entity(tableName = "sos_events")
data class SOSEvent(
    @PrimaryKey
    val eventId: String,
    val triggerReason: String, // "manual", "unsafe_no_ack", "gps_lost", "emergency_button"
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val segmentName: String? = null,
    val safetyStatus: String? = null,
    val contactsNotified: Int = 0,
    val smsSent: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val isCancelled: Boolean = false,
    val cancelledAt: Long? = null
)