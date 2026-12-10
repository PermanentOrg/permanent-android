package org.permanent.permanent.network.models

data class LocationDTO(
    val id: String?,
    val name: String? = null,
    val sublocation: String? = null,
    val postalCode: String? = null,
    val streetNumber: String?,
    val streetName: String?,
    val locality: String?,
    val city: String? = null,
    val state: String?,
    val country: String?,
    val countryCode: String?,
    val latitude: Double?,
    val longitude: Double?,
    val timezone: String? = null,
    val precision: String? = null,
)
