package org.permanent.permanent.viewmodels

import android.app.Application
import android.text.Editable
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import org.permanent.permanent.CurrentArchivePermissionsManager
import org.permanent.permanent.R
import org.permanent.permanent.models.AccessRole
import org.permanent.permanent.models.Coordinates
import org.permanent.permanent.models.CoordinatesText
import org.permanent.permanent.models.DisplayDated
import org.permanent.permanent.models.EditedDate
import org.permanent.permanent.models.ZoneChange
import org.permanent.permanent.models.applyEditedDate
import org.permanent.permanent.network.IResponseListener
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.repositories.FileRepositoryImpl
import org.permanent.permanent.repositories.IFileRepository
import org.permanent.permanent.repositories.IFileRepository.RecordField
import org.permanent.permanent.ui.fileView.InfoRowDate

class FileInfoViewModel(application: Application) : ObservableAndroidViewModel(application) {

    private val appContext = application.applicationContext
    private lateinit var fileData: FileData
    private val name = MutableLiveData<String>()
    private val description = MutableLiveData<String>()
    private val infoDate = MutableLiveData<InfoRowDate?>()
    private var pickedDate: EditedDate? = null
    private val locationText = MutableLiveData<String?>()
    private val onShowDatePickerRequest = SingleLiveEvent<Void?>()
    val onShowCoordinatesRequest = SingleLiveEvent<Void?>()
    val onShowTagsEdit = SingleLiveEvent<Void?>()
    private val onFileInfoUpdated = SingleLiveEvent<String>()
    private val showMessage = SingleLiveEvent<String>()
    private val showError = SingleLiveEvent<String>()
    private val existsTags = MutableLiveData(false)
    private val hasCoordinates = MutableLiveData(false)
    private val isEditable = MutableLiveData(false)
    private val isBusy = MutableLiveData(false)
    private var fileRepository: IFileRepository = FileRepositoryImpl(application)

    fun setFileData(fileData: FileData) {
        this.fileData = fileData
        isEditable.value = !(!CurrentArchivePermissionsManager.instance.isEditAvailable()
                || fileData.accessRole == AccessRole.VIEWER
                || fileData.accessRole == AccessRole.CONTRIBUTOR)
        name.value = fileData.displayName
        description.value = fileData.description
        refreshDate()
        existsTags.value = !fileData.tags.isNullOrEmpty()
        refreshLocation()
    }

    fun onNameTextChanged(text: Editable) {
        name.value = text.toString()
    }

    fun onDescriptionTextChanged(text: Editable) {
        description.value = text.toString()
    }

    fun onDatePicked(value: EditedDate) {
        pickedDate = value
        saveChanges()
    }

    private fun refreshDate() {
        infoDate.value = InfoRowDate.from(fileData, appContext)
    }

    fun savedDate(): DisplayDated = fileData

    fun savesZone(): Boolean = fileRepository.canPatchOnV2(fileData)

    fun onDateClick() {
        if (isEditable.value == true)
            onShowDatePickerRequest.value = onShowDatePickerRequest.value
    }

    fun onLocationClick() {
        if (isEditable.value == true) onShowCoordinatesRequest.call()
    }

    fun onCoordinatesSaved(coordinates: Coordinates?, message: String?) {
        fileData.coordinates = coordinates
        refreshLocation()
        message?.let { showMessage.value = it }
    }

    // Coordinates when the file has them, else its address.
    private fun refreshLocation() {
        locationText.value =
            fileData.coordinates?.let(CoordinatesText::decimalDegrees) ?: fileData.completeAddress
        hasCoordinates.value = fileData.hasCoordinates
    }

    fun onEditTagsClick() {
        if (isEditable.value == true)
            onShowTagsEdit.call()
    }

    fun saveChanges() {
        if (isBusy.value != null && isBusy.value!!) {
            return
        }

        val nameValue = name.value?.trim()
        val description = description.value?.trim()

        if (nameValue.isNullOrEmpty()) {
            showError.value = appContext.getString(R.string.invalid_name_error)
            name.value = fileData.displayName
            return
        }

        val changedFields = buildSet {
            if (fileData.displayName != nameValue) add(RecordField.NAME)
            if (fileData.description != description) add(RecordField.DESCRIPTION)
            if (pickedDate != null) add(RecordField.DATE)
        }
        if (changedFields.isNotEmpty()) {
            fileData.displayName = nameValue
            fileData.description = description
            val retryOnV1 = pickedDate?.let { listOf(fileData).applyEditedDate(it) } ?: true
            val zone = pickedDate?.zone ?: ZoneChange.Keep
            if (pickedDate != null) refreshDate()
            pickedDate = null

            isBusy.value = true
            fileRepository.updateRecords(mutableListOf(fileData), changedFields, retryOnV1 = retryOnV1, zone = zone, listener = object : IResponseListener {
                override fun onSuccess(message: String?) {
                    fileData.applyZone(zone)
                    refreshDate()
                    message?.let { showMessage.value = it }
                    onFileInfoUpdated.value = nameValue
                    onSaveFinished()
                }

                override fun onFailed(error: String?) {
                    error?.let { showError.value = it }
                    onSaveFinished()
                }
            })
        }
    }

    // Edits made while the previous save was running are saved now
    private fun onSaveFinished() {
        isBusy.value = false
        saveChanges()
    }

    fun getName(): LiveData<String> = name

    fun getDescription(): LiveData<String> = description

    fun getInfoDate(): LiveData<InfoRowDate?> = infoDate

    fun getLocationText(): LiveData<String?> = locationText

    fun getShowDatePicker(): LiveData<Void?> = onShowDatePickerRequest

    fun getOnFileInfoUpdated(): LiveData<String> = onFileInfoUpdated

    fun getShowTagsEdit(): LiveData<Void?> = onShowTagsEdit

    fun getShowError(): LiveData<String> = showError

    fun getShowMessage(): LiveData<String> = showMessage

    fun getExistsTags(): LiveData<Boolean> = existsTags

    fun getHasCoordinates(): LiveData<Boolean> = hasCoordinates

    fun getIsEditable(): LiveData<Boolean> = isEditable

    fun getIsBusy(): LiveData<Boolean> = isBusy
}