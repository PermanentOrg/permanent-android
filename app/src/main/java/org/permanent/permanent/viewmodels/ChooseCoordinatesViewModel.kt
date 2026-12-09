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
    var showDiscardDialog by mutableStateOf(false)
    var saveError by mutableStateOf<String?>(null)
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

    private val isValid: Boolean
        get() = text.isBlank() || CoordinatesText.parse(text.trim()) != null

    private val hasChange: Boolean
        get() = coordinates?.let { !it.isSamePlaceAs(opening) } ?: (opening != null)

    val showsSave: Boolean get() = isValid && hasChange

    fun onTextChanged(typed: String) {
        if (isSaving) return
        text = typed
        val trimmed = typed.trim()
        if (trimmed.isEmpty()) {
            coordinates = null
            return
        }
        val place = CoordinatesText.parse(trimmed) ?: return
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
    }

    fun onClearClick() {
        if (isSaving) return
        text = ""
        coordinates = null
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
        if (!showsSave || isSaving) return
        val saved = coordinates
        isSaving = true
        fileRepository.updateRecordCoordinates(fileData, saved, object : IResponseListener {
            override fun onSuccess(message: String?) {
                isSaving = false
                onSaved.value = message
            }

            override fun onFailed(error: String?) {
                isSaving = false
                saveError = error
            }
        })
    }

    companion object {
        const val PLACE_ZOOM = 12f
        private const val DEFAULT_ZOOM = 6f
        private val DEFAULT_PLACE = Coordinates(38.8938592, -77.0969767)
    }
}
