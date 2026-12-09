package org.permanent.permanent.viewmodels

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import org.permanent.permanent.network.models.LocnVO
import org.permanent.permanent.repositories.ILocationRepository
import org.permanent.permanent.repositories.LocationRepositoryImpl

class LocationSearchViewModel(application: Application) : ObservableAndroidViewModel(application) {

    private lateinit var googleMap: GoogleMap
    private var marker: Marker? = null
    val showMessage = SingleLiveEvent<String?>()
    private val isBusy = MutableLiveData(false)
    private val onLocationUpdate = MutableLiveData<LocnVO>()
    private var locationRepository: ILocationRepository = LocationRepositoryImpl()

    fun setMap(googleMap: GoogleMap) {
        this.googleMap = googleMap
    }

    fun getIsBusy(): LiveData<Boolean> = isBusy

    fun getOnLocationUpdate(): LiveData<LocnVO> = onLocationUpdate

    fun onLatLngSelected(latLng: LatLng) {
        updateMarker(latLng)
        requestLocation(latLng)
    }

    fun updateMarker(latLng: LatLng) {
        googleMap.apply {
            if (marker != null) marker?.position = latLng
            else marker = addMarker(MarkerOptions().position(latLng))
            moveCamera(CameraUpdateFactory.newLatLng(latLng))
            animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 16.0f))
        }
    }

    private fun requestLocation(latLng: LatLng) {
        locationRepository.getLocation(latLng, object : ILocationRepository.LocationListener {

            override fun onSuccess(locnVO: LocnVO) {
                onLocationUpdate.value = locnVO
            }

            override fun onFailed(error: String?) {
            }
        })
    }
}
