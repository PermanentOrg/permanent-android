package org.permanent.permanent.viewmodels

import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.permanent.permanent.R
import org.permanent.permanent.ServerFeatureFlags
import org.permanent.permanent.ui.bytesToHumanReadableString
import org.permanent.permanent.ui.recordMenu.RecordUiModel

data class HeaderInfo(
    val thumbUrl: String?,
    val name: String,
    val infoText: String,
    val showMultipleShadow: Boolean
)

class SelectionMenuViewModel(application: Application) : ObservableAndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _menuItems = MutableStateFlow<List<RecordMenuItem>>(emptyList())
    val menuItems: StateFlow<List<RecordMenuItem>> = _menuItems

    private val _headerInfo = MutableStateFlow<HeaderInfo?>(null)
    val headerInfo: StateFlow<HeaderInfo?> = _headerInfo

    fun initWithSelection(records: List<RecordUiModel>, canAdjustDate: Boolean) {
        if (records.isEmpty()) return

        val first = records.first()
        val files = records.filterNot { it.isFolder }
        val folders = records.filter { it.isFolder }

        val titleText = if (records.size == 1) first.name else appContext.getString(
            R.string.items_selected,
            records.size
        )

        val totalFileSize = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val totalSizeText = bytesToHumanReadableString(totalFileSize)

        val infoText = when {
            // Single selection: 1 file → size + date
            records.size == 1 && !first.isFolder -> {
                val date = first.createdDate
                listOfNotNull(totalSizeText.ifEmpty { null }, date.ifEmpty { null })
                    .joinToString(" • ")
            }

            // Single selection: 1 folder → only date
            records.size == 1 && first.isFolder -> {
                first.createdDate
            }

            // Several items: the files' size; the first folder's date only while folder dates can't be edited
            else -> {
                val sizeText = if (files.isNotEmpty()) totalSizeText else ""
                val folderDate =
                    if (ServerFeatureFlags.editsFolderDates) "" else folders.firstOrNull()?.createdDate.orEmpty()
                listOf(sizeText, folderDate).filter { it.isNotEmpty() }.joinToString(" • ")
            }
        }

        _headerInfo.value = HeaderInfo(
            thumbUrl = first.thumbUrl,
            name = titleText,
            infoText = infoText,
            showMultipleShadow = records.size > 1
        )

        _menuItems.value = buildMenuItems(folders.isEmpty(), canAdjustDate)
    }

    private fun buildMenuItems(includeEditMetadata: Boolean, includeAdjustDate: Boolean): List<RecordMenuItem> {
        val items = mutableListOf<RecordMenuItem>()

        if (includeEditMetadata) {
            items += RecordMenuItem.EditMetadata
        }
        if (includeAdjustDate) {
            items += RecordMenuItem.AdjustDateTime
        }

        items += listOf(
            RecordMenuItem.Copy,
            RecordMenuItem.Move,
            RecordMenuItem.Delete
        )

        return items
    }
}