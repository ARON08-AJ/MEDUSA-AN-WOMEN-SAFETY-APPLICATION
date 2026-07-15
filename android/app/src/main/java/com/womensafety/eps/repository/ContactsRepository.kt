package com.womensafety.eps.repository

import android.content.Context
import android.content.SharedPreferences
import com.womensafety.eps.BuildConfig
import com.womensafety.eps.data.local.EmergencyContactDao
import com.womensafety.eps.data.model.EmergencyContact
import com.womensafety.eps.data.remote.ContactDto
import com.womensafety.eps.data.remote.ContactRequest
import com.womensafety.eps.data.remote.ContactsApiService
import kotlinx.coroutines.flow.Flow

/**
 * Stores emergency contacts locally in Room for the standalone Android app.
 * An optional API service can still be injected by a future remote-sync build.
 */
class ContactsRepository(
    private val context: Context,
    private val contactDao: EmergencyContactDao,
    private val contactsApiService: ContactsApiService? = null
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("women_safety_prefs", Context.MODE_PRIVATE)
    }

    private fun getAuthToken(): String? = prefs.getString("auth_token", null)
    private fun isLoggedIn(): Boolean = getAuthToken() != null
    private fun bearerToken(): String = "Bearer ${getAuthToken()}"
    private fun shouldSyncWithServer(): Boolean =
        !BuildConfig.STANDALONE_MODE && contactsApiService != null && isLoggedIn()

    /** Load contacts from Room, with optional remote sync for non-standalone builds. */
    suspend fun loadContacts(): List<EmergencyContact> {
        if (shouldSyncWithServer()) {
            try {
                val response = contactsApiService?.getContacts(bearerToken())
                if (response?.isSuccessful == true) {
                    val remoteContacts = response.body() ?: emptyList()
                    // Sync into Room as local cache
                    remoteContacts.forEach { dto -> contactDao.insertContact(dto.toEntity()) }
                    return remoteContacts.map { it.toEntity() }
                }
            } catch (_: Exception) {}
        }
        return contactDao.getAllActiveContacts()
    }

    /** Observe local Room contacts (always reactive) */
    fun observeContacts(): Flow<List<EmergencyContact>> = contactDao.observeAllContacts()

    /** Add contact to Room, with optional remote sync for non-standalone builds. */
    suspend fun addContact(
        name: String,
        phone: String,
        email: String,
        relationship: String = ""
    ): Boolean {
        if (shouldSyncWithServer()) {
            try {
                val response = contactsApiService?.addContact(
                    bearerToken(),
                    ContactRequest(name, phone, email)
                )
                if (response?.isSuccessful == true && response.body() != null) {
                    contactDao.insertContact(response.body()!!.toEntity())
                    return true
                }
            } catch (_: Exception) {}
        }

        // Standalone/offline fallback: always save to Room.
        contactDao.insertContact(
            EmergencyContact(
                contactId = System.currentTimeMillis().toString(16),
                name = name,
                phone = phone,
                email = email,
                relationship = relationship
            )
        )
        return true
    }

    /** Delete contact from Room, with optional remote sync for non-standalone builds. */
    suspend fun deleteContact(contactId: String) {
        if (shouldSyncWithServer()) {
            try { contactsApiService?.deleteContact(bearerToken(), contactId) } catch (_: Exception) {}
        }
        contactDao.deleteContactById(contactId)
    }

    private fun ContactDto.toEntity() = EmergencyContact(
        contactId = id, name = name, phone = phone, email = email
    )
}
