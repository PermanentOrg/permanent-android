package org.permanent.permanent.network.models

import android.os.Parcel
import android.os.Parcelable

class LocnVO() : Parcelable {
    var locnId: Int? = null
    var displayName: String? = null
    var name: String? = null
    var sublocation: String? = null
    var postalCode: String? = null
    var precision: String? = null
    var country: String? = null
    var streetNumber: String? = null
    var streetName: String? = null
    var locality: String? = null
    // V1 reads send Web-set cities here, with locality empty.
    var city: String? = null
    var adminOneName: String? = null
    var countryCode: String? = null
    var latitude: Double? = null
    var longitude: Double? = null
    private var uiAddress: String? = null

    constructor(parcel: Parcel) : this() {
        locnId = parcel.readValue(Int::class.java.classLoader) as? Int
        displayName = parcel.readString()
        country = parcel.readString()
        streetNumber = parcel.readString()
        streetName = parcel.readString()
        locality = parcel.readString()
        city = parcel.readString()
        adminOneName = parcel.readString()
        countryCode = parcel.readString()
        latitude = parcel.readValue(Double::class.java.classLoader) as? Double
        longitude = parcel.readValue(Double::class.java.classLoader) as? Double
        uiAddress = parcel.readString()
        name = parcel.readString()
        sublocation = parcel.readString()
        postalCode = parcel.readString()
        precision = parcel.readString()
    }

    fun getUIAddress(): String {
        if (uiAddress.isNullOrEmpty()) {
            uiAddress = address(countryCode ?: country)
        }

        return uiAddress!!
    }

    // Records show the country name, like Web: V2 writes store no countryCode, V1 writes do.
    fun getRecordAddress(): String = address(country ?: countryCode)

    private fun address(countryPart: String?): String {
        val street = listOfNotNull(streetNumber, streetName).joinToString(" ")
        return listOf(street, locality ?: city, adminOneName, countryPart)
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString(", ")
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeValue(locnId)
        parcel.writeString(displayName)
        parcel.writeString(country)
        parcel.writeString(streetNumber)
        parcel.writeString(streetName)
        parcel.writeString(locality)
        parcel.writeString(city)
        parcel.writeString(adminOneName)
        parcel.writeString(countryCode)
        parcel.writeValue(latitude)
        parcel.writeValue(longitude)
        parcel.writeString(uiAddress)
        parcel.writeString(name)
        parcel.writeString(sublocation)
        parcel.writeString(postalCode)
        parcel.writeString(precision)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<LocnVO> {
        override fun createFromParcel(parcel: Parcel): LocnVO {
            return LocnVO(parcel)
        }

        override fun newArray(size: Int): Array<LocnVO?> {
            return arrayOfNulls(size)
        }
    }
}