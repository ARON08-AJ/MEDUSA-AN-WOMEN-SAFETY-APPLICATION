package com.womensafety.eps.data.local

import androidx.room.*
import com.womensafety.eps.data.model.EmergencyContact
import com.womensafety.eps.data.model.SOSEvent
import kotlinx.coroutines.flow.Flow

/**
 * DAO for Emergency Contacts and SOS Events
 */
@Dao
interface EmergencyContactDao {

    @Query("SELECT * FROM emergency_contacts WHERE isActive = 1 ORDER BY priority DESC, name ASC")
    fun observeAllContacts(): Flow<List<EmergencyContact>>

    @Query("SELECT * FROM emergency_contacts WHERE isActive = 1 ORDER BY priority DESC, name ASC")
    suspend fun getAllActiveContacts(): List<EmergencyContact>

    @Query("SELECT * FROM emergency_contacts WHERE contactId = :contactId")
    suspend fun getContactById(contactId: String): EmergencyContact?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: EmergencyContact)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContacts(contacts: List<EmergencyContact>)

    @Update
    suspend fun updateContact(contact: EmergencyContact)

    @Delete
    suspend fun deleteContact(contact: EmergencyContact)

    @Query("DELETE FROM emergency_contacts WHERE contactId = :contactId")
    suspend fun deleteContactById(contactId: String)

    @Query("SELECT COUNT(*) FROM emergency_contacts WHERE isActive = 1")
    suspend fun getActiveContactsCount(): Int
}

@Dao
interface SOSEventDao {

    @Query("SELECT * FROM sos_events ORDER BY timestamp DESC")
    fun observeAllEvents(): Flow<List<SOSEvent>>

    @Query("SELECT * FROM sos_events WHERE eventId = :eventId")
    suspend fun getEventById(eventId: String): SOSEvent?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: SOSEvent)

    @Update
    suspend fun updateEvent(event: SOSEvent)

    @Query("SELECT * FROM sos_events WHERE isCancelled = 0 AND timestamp > :since ORDER BY timestamp DESC LIMIT 1")
    suspend fun getRecentActiveEvent(since: Long): SOSEvent?

    @Query("DELETE FROM sos_events WHERE timestamp < :cutoffTime")
    suspend fun deleteOldEvents(cutoffTime: Long)
}