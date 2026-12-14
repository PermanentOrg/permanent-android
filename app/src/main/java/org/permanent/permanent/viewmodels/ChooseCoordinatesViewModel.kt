package org.permanent.permanent.viewmodels

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.permanent.permanent.models.Coordinates
import org.permanent.permanent.models.CoordinatesText
import org.permanent.permanent.network.IResponseListener
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.repositories.FileRepositoryImpl
import org.permanent.permanent.repositories.IFileRepository

class ChooseCoordinatesViewModel(application: Application) : ObservableAndroidViewModel(application) {

    private var fileRepository: IFileRepository = FileRepositoryImpl(application)
    private var fileData: FileData? = null
    private var opening: Coordinates? = null

    var text by mutableStateOf("")
        private set
    var coordinates by mutableStateOf<Coordinates?>(null)
        private set
    var isSaving by mutableStateOf(false)
        private set
    private var isValid by mutableStateOf(true)
    var showDiscardDialog by mutableStateOf(false)
    var showSaveFailed by mutableStateOf(false)
    var showNotRecognized by mutableStateOf(false)
    // Typed coordinates can be off screen, so the map goes to them. A long press leaves the map still.
    var typedPlace by mutableStateOf<Coordinates?>(null)
        private set
    val onSaved = SingleLiveEvent<String?>()

    fun start(fileData: FileData, restoredText: String?) {
        if (this.fileData != null) return
        this.fileData = fileData
        opening = fileData.coordinates
        coordinates = opening
        text = opening?.let(CoordinatesText::decimalDegrees) ?: ""
        restoredText?.let(::onTextChanged)
    }

    val startPlace: Coordinates get() = opening ?: DEFAULT_PLACE

    val startZoom: Float get() = if (opening == null) DEFAULT_ZOOM else PLACE_ZOOM

    private val hasChange: Boolean get() = coordinates != opening

    // Save also shows for text that is not a coordinate; a tap then says why it cannot save.
    val showsSave: Boolean get() = hasChange || !isValid

    // True when the text can be read; otherwise the member is told how to write it.
    fun checkText(): Boolean {
        if (!isValid) showNotRecognized = true
        return isValid
    }

    fun onTextChanged(typed: String) {
        if (isSaving) return
        text = typed
        val trimmed = typed.trim()
        val place = CoordinatesText.parse(trimmed)
        isValid = trimmed.isEmpty() || place != null
        if (trimmed.isEmpty()) coordinates = null
        if (place == null) return
        // The field text is rounded, so text the app wrote itself must not count as a change.
        val written = CoordinatesText.decimalDegrees(place)
        coordinates = listOfNotNull(coordinates, opening)
            .firstOrNull { CoordinatesText.decimalDegrees(it) == written } ?: place
        typedPlace = coordinates
    }

    fun onMapLongPress(place: Coordinates) {
        if (isSaving) return
        coordinates = place
        text = CoordinatesText.decimalDegrees(place)
        isValid = true
    }

    fun onClearClick() {
        if (isSaving) return
        text = ""
        coordinates = null
        isValid = true
    }

    // True when the sheet can close now; otherwise it waits for a save or asks to confirm.
    fun onCloseRequest(): Boolean {
        if (isSaving) return false
        if (!hasChange && isValid) return true
        showDiscardDialog = true
        return false
    }

    fun onSaveClick() {
        val fileData = fileData ?: return
        if (!isValid || !hasChange || isSaving) return
        val saved = coordinates
        isSaving = true
        fileRepository.updateRecordCoordinates(fileData, saved, object : IResponseListener {
            override fun onSuccess(message: String?) {
                isSaving = false
                onSaved.value = message
            }

            override fun onFailed(error: String?) {
                isSaving = false
                showSaveFailed = true
            }
        })
    }

    companion object {
        const val PLACE_ZOOM = 12f
        private const val DEFAULT_ZOOM = 6f
        private val DEFAULT_PLACE = Coordinates(38.8938592, -77.0969767)
    }
}
