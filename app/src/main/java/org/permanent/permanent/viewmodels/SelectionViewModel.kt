package org.permanent.permanent.viewmodels

import org.permanent.permanent.ui.toListDate
import android.app.Application
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.permanent.permanent.CurrentArchivePermissionsManager
import org.permanent.permanent.PermanentApplication
import org.permanent.permanent.R
import org.permanent.permanent.ServerFeatureFlags
import org.permanent.permanent.models.Record
import org.permanent.permanent.models.RecordType
import org.permanent.permanent.network.IResponseListener
import org.permanent.permanent.ui.RelocationIslandState
import org.permanent.permanent.ui.myFiles.ModificationType
import org.permanent.permanent.ui.myFiles.RecordListener
import org.permanent.permanent.ui.recordMenu.RecordMenuAnchor
import org.permanent.permanent.ui.recordMenu.RecordUiModel

abstract class SelectionViewModel(application: Application) : RelocationViewModel(application),
    RecordListener {

    private val appContext = application.applicationContext
    val isSelectionMode = MutableLiveData(false)
    val areAllSelected = MutableLiveData(false)
    val selectBtnText = MutableLiveData(application.getString(R.string.button_select))
    val selectedRecordsSize = MutableLiveData(0)
    private val selectedRecords = MutableLiveData<MutableList<Record>>(ArrayList())
    private var isRelocationInFlight = false
    private val expandIslandRequest = SingleLiveEvent<Void?>()
    private val showSelectionOptionsRequest = SingleLiveEvent<List<RecordUiModel>>()
    private val showEditMetadataRequest = SingleLiveEvent<MutableList<Record>>()
    private val showAdjustDateRequest = SingleLiveEvent<ArrayList<Record>>()
    private val refreshCurrentFolderRequest = SingleLiveEvent<Void?>()
    private val showRecordMenuRequest = SingleLiveEvent<Pair<Record, RecordMenuAnchor?>>()

    override fun onRecordOptionsClick(record: Record) {
        showRecordMenuRequest.value = Pair(record, null)
    }

    override fun onRecordLongClick(record: Record, anchor: RecordMenuAnchor): Boolean {
        if (isSelectionMode.value == true || isRelocationMode.value == true) return false
        showRecordMenuRequest.value = Pair(record, anchor)
        return true
    }

    override fun onRecordCheckBoxClick(record: Record) {
        onRecordChecked(record)
    }

    fun getShowRecordMenuRequest(): MutableLiveData<Pair<Record, RecordMenuAnchor?>> =
        showRecordMenuRequest

    fun onSelectBtnClick() {
        isSelectionMode.value = true
        selectBtnText.value = appContext.getString(R.string.button_select_all)
    }

    fun onRecordChecked(record: Record) {
        if (record.isChecked?.value == true) {
            selectedRecords.value?.add(record)
            selectedRecordsSize.value = selectedRecordsSize.value!! + 1
            if (selectedRecordsSize.value == 1) showActionIsland()
        } else {
            selectedRecords.value?.remove(record)
            selectedRecordsSize.value = selectedRecordsSize.value!! - 1
            areAllSelected.value = false
            if (selectedRecordsSize.value == 0) shrinkAndHideActionIsland()
        }
    }

    fun onSelectAllRecords(allRecords: List<Record>) {
        if (selectedRecordsSize.value == allRecords.size) {
            // If there are all selected, we deselect
            deselectAllRecords()
            shrinkAndHideActionIsland()
        } else { // If there are none selected, we select them all
            areAllSelected.value = true
            showActionIsland()
            for (record in allRecords) {
                record.isChecked?.value = true
            }
            selectedRecords.value?.clear() // We remove those selected one by one first
            selectedRecords.value?.addAll(allRecords)
            selectedRecordsSize.value = selectedRecords.value!!.size
        }
    }

    private fun deselectAllRecords() {
        areAllSelected.value = false
        for (record in selectedRecords.value!!) {
            record.isChecked?.value = false
        }
        selectedRecords.value?.clear()
        selectedRecordsSize.value = selectedRecords.value!!.size
    }

    fun onClearBtnClick() {
        isSelectionMode.value = false
        selectBtnText.value = appContext.getString(R.string.button_select)
        deselectAllRecords()
        shrinkAndHideActionIsland()
    }

    override fun onCancelRelocationBtnClick() {
        super.onCancelRelocationBtnClick()
        selectBtnText.value = appContext.getString(R.string.button_select)
        deselectAllRecords()
        PermanentApplication.instance.relocateData = null
    }

    private fun showActionIsland() {
        showActionIsland.value = true
        getExpandIslandRequest().call()
        viewModelScope.launch {
            delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
            relocationIslandState.value = RelocationIslandState.SELECTION
        }
    }

    fun onSelectionModifyBtnClick(type: ModificationType) {
        when (type) {
            ModificationType.DELETE -> {
                deleteSelectedRecords()
            }

            ModificationType.EDIT -> {
                editMetadataForSelectedRecords()
            }

            ModificationType.ADJUST_DATE -> {
                adjustDateForSelectedRecords()
            }

            else -> {
                setRelocationModeForMultipleRecords(type)
            }
        }
    }

    private fun setRelocationModeForMultipleRecords(type: ModificationType) {
        isSelectionMode.value = false
        isRelocationMode.value = true
        modificationType.value = type
        relocationIslandState.value = RelocationIslandState.CONFIRMATION
        recordsToRelocate.value = ArrayList(selectedRecords.value ?: emptyList())
        selectedRecords.value?.let { PermanentApplication.instance.relocateData = Pair(it, type) }
    }

    fun onSelectionOptionsBtnClick() {
        val currentSelection = selectedRecords.value ?: emptyList()
        if (currentSelection.isEmpty()) return

        val uiModels = currentSelection.map { record ->
            RecordUiModel(
                id = record.id ?: 0,
                name = record.displayName ?: "",
                isFolder = record.type == RecordType.FOLDER,
                thumbUrl = if (record.type == RecordType.FILE) record.thumbnail256 ?: record.thumbURL200 else null,
                sizeBytes = record.size,
                createdDate = record.toListDate()
            )
        }

        showSelectionOptionsRequest.value = uiModels
    }

    fun onPasteOrMoveBtnClick() {
        // A double-tap must not fire the relocation twice.
        if (isRelocationInFlight) return
        PermanentApplication.instance.relocateData = null
        getShrinkIslandRequest().call()
        relocationIslandState.value = RelocationIslandState.PROCESSING
        val recordsToRelocate = recordsToRelocate.value
        val folderIdentifier = currentFolder.value?.getFolderIdentifier()
        val folderLinkId = folderIdentifier?.folderLinkId
        val relocationTypeValue = modificationType.value
        if (!recordsToRelocate.isNullOrEmpty() && folderLinkId != null && relocationTypeValue != null) {
            isRelocationInFlight = true
            fileRepository.relocateRecords(
                recordsToRelocate,
                folderLinkId,
                folderIdentifier!!.folderId,
                relocationTypeValue,
                object : IResponseListener {
                    override fun onSuccess(message: String?) {
                        isRelocationInFlight = false
                        relocationIslandState.value = RelocationIslandState.DONE
                        onNewTemporaryFiles.value = recordsToRelocate
                        existsFiles.value = true
                        waitAndHideActionIsland()
                        viewModelScope.launch {
                            delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
                            isRelocationMode.value = false
                            selectBtnText.value = appContext.getString(R.string.button_select)
                            deselectAllRecords()
                        }
                        viewModelScope.launch {
                            delay(DELAY_TO_REFRESH_MILLIS)
                            refreshCurrentFolderRequest.call()
                        }
                    }

                    override fun onFailed(error: String?) {
                        isRelocationInFlight = false
                        waitAndHideActionIsland()
                        viewModelScope.launch {
                            delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
                            isRelocationMode.value = false
                            selectBtnText.value = appContext.getString(R.string.button_select)
                            deselectAllRecords()
                            error?.let { showMessage.value = it }
                        }
                    }
                })
        }
    }

    // Only for several items with a folder: Edit metadata takes files alone, and one item has its own menu.
    fun canAdjustDateOfSelection(): Boolean {
        val records = selectedRecords.value.orEmpty()
        return ServerFeatureFlags.editsFolderDates && records.size > 1 &&
                records.any { it.type == RecordType.FOLDER } &&
                canEditAll(records) && fileRepository.canSaveDatesOnV2(records)
    }

    protected open fun canEditAll(records: List<Record>): Boolean =
        CurrentArchivePermissionsManager.instance.isEditAvailable()

    private fun editMetadataForSelectedRecords() = leaveSelectionWith { showEditMetadataRequest.value = it }

    // A copy: the selection is emptied while the sheet is open.
    private fun adjustDateForSelectedRecords() = leaveSelectionWith { showAdjustDateRequest.value = ArrayList(it) }

    private fun leaveSelectionWith(open: (MutableList<Record>) -> Unit) {
        isSelectionMode.value = false
        getShrinkIslandRequest().call()
        val recordsToModify = selectedRecords.value
        if (!recordsToModify.isNullOrEmpty()) {
            open(recordsToModify)
            waitAndHideActionIsland()
            viewModelScope.launch {
                delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
                isRelocationMode.value = false
                selectBtnText.value = appContext.getString(R.string.button_select)
                deselectAllRecords()
                refreshCurrentFolderRequest.call()
            }
        }
    }

    fun deleteSelectedRecords() {
        isSelectionMode.value = false
        getShrinkIslandRequest().call()
        relocationIslandState.value = RelocationIslandState.PROCESSING
        val recordsToRelocate = selectedRecords.value
        if (!recordsToRelocate.isNullOrEmpty()) {
            fileRepository.deleteRecords(recordsToRelocate, object : IResponseListener {
                override fun onSuccess(message: String?) {
                    relocationIslandState.value = RelocationIslandState.DONE
                    waitAndHideActionIsland()
                    viewModelScope.launch {
                        delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
                        isRelocationMode.value = false
                        selectBtnText.value = appContext.getString(R.string.button_select)
                        deselectAllRecords()
                        refreshCurrentFolderRequest.call()
                    }
                }

                override fun onFailed(error: String?) {
                    waitAndHideActionIsland()
                    viewModelScope.launch {
                        delay(DELAY_TO_POPULATE_ISLAND_MILLIS)
                        isRelocationMode.value = false
                        selectBtnText.value = appContext.getString(R.string.button_select)
                        deselectAllRecords()
                        error?.let { showMessage.value = it }
                    }
                }
            })
        }
    }

    fun getExpandIslandRequest(): SingleLiveEvent<Void?> = expandIslandRequest

    fun getShowSelectionOptionsRequest(): SingleLiveEvent<List<RecordUiModel>> = showSelectionOptionsRequest

    fun getShowEditMetadataScreenRequest(): SingleLiveEvent<MutableList<Record>> = showEditMetadataRequest

    fun getShowAdjustDateRequest(): SingleLiveEvent<ArrayList<Record>> = showAdjustDateRequest

    fun getRefreshCurrentFolderRequest(): SingleLiveEvent<Void?> = refreshCurrentFolderRequest

    companion object {
        const val DELAY_TO_POPULATE_ISLAND_MILLIS = 400L
        const val DELAY_TO_REFRESH_MILLIS = 3000L
    }
}