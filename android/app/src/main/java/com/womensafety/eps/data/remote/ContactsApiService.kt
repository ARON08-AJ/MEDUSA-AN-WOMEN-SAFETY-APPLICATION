package com.womensafety.eps.data.remote

import retrofit2.Response
import retrofit2.http.*

/**
 * Optional remote API surface for future contact sync builds.
 */
interface ContactsApiService {

    @GET("/api/contacts")
    suspend fun getContacts(
        @Header("Authorization") token: String
    ): Response<List<ContactDto>>

    @POST("/api/contacts")
    suspend fun addContact(
        @Header("Authorization") token: String,
        @Body contact: ContactRequest
    ): Response<ContactDto>

    @DELETE("/api/contacts/{id}")
    suspend fun deleteContact(
        @Header("Authorization") token: String,
        @Path("id") contactId: String
    ): Response<Unit>
}

data class ContactDto(
    val id: String,
    val name: String,
    val phone: String,
    val email: String
)

data class ContactRequest(
    val name: String,
    val phone: String,
    val email: String
)
