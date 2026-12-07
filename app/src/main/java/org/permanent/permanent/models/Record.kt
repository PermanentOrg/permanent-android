package org.permanent.permanent.models

import android.os.Parcel
import android.os.Parcelable
import androidx.lifecycle.MutableLiveData
import org.permanent.permanent.CurrentArchivePermissionsManager
import org.permanent.permanent.network.models.ArchiveVO
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.network.models.FolderVO
import org.permanent.permanent.network.models.ItemVO
import org.permanent.permanent.network.models.RecordVO
import org.permanent.permanent.network.models.ShareVO
import org.permanent.permanent.network.models.Shareby_urlVO
import org.permanent.permanent.ui.bytesToHumanReadableString
import org.permanent.permanent.ui.myFiles.SortType
import org.permanent.permanent.ui.toListDate

open class Record : Parcelable, DisplayDated {
    var id: Int? = null
    var archiveNr: String? = null
    var archiveId: Int? = null
    var recordId: Int? = null
    var folderId: Int? = null
    var folderLinkId: Int? = null
    var parentFolderArchiveNr: String? = null
    var parentFolderLinkId: Int? = null
    var displayName: String? = null
    override var displayDate: String? = null
    override var displayTime: String? = null
    override var timezone: String? = null
    var archiveFullName: String? = null
    var archiveThumbURL200: String? = null
    var showArchiveThumb: Boolean? = null
    var thumbURL200: String? = null
    var thumbnail256: String? = null
    var thumbURL2000: String? = null
    var isThumbBlurred: Boolean? = null
    var type: RecordType? = null
    var backendType: String? = null // Raw backend type, e.g. type.record.image
    var size: Long = -1L
    var accessRole: AccessRole? = null
    var isRelocateMode: MutableLiveData<Boolean>? = null
    var isSelectMode: MutableLiveData<Boolean>? = null
    var isChecked: MutableLiveData<Boolean>? = null
    var shares: MutableList<Share>? = null
    var displayFirstInCarousel = false
    var isProcessing = false
    var displayInShares = false
    var fileData: FileData? = null

    // Folders and files without a size show the date only
    val sizeAndDate: String
        get() {
            val date = toListDate()
            val shownSize = if (type == RecordType.FILE) bytesToHumanReadableString(size) else ""
            return listOf(shownSize, date).filter { it.isNotEmpty() }.joinToString(" • ")
        }

    // Nothing shows under the name: no size or date, no share icons, no archive name.
    val showsNameOnly: Boolean
        get() = sizeAndDate.isEmpty() && shares.isNullOrEmpty() &&
            !(displayInShares && showArchiveThumb == true && archiveFullName != null)
    var localDrawableRes: Int? = null
    var savedSort: SortType? = null

    constructor(parcel: Parcel) {
        id = parcel.readValue(Int::class.java.classLoader) as? Int
        archiveNr = parcel.readString()
        archiveId = parcel.readValue(Int::class.java.classLoader) as? Int
        recordId = parcel.readValue(Int::class.java.classLoader) as? Int
        folderId = parcel.readValue(Int::class.java.classLoader) as? Int
        folderLinkId = parcel.readValue(Int::class.java.classLoader) as? Int
        parentFolderArchiveNr = parcel.readString()
        parentFolderLinkId = parcel.readValue(Int::class.java.classLoader) as? Int
        displayName = parcel.readString()
        displayDate = parcel.readString()
        archiveFullName = parcel.readString()
        archiveThumbURL200 = parcel.readString()
        showArchiveThumb = parcel.readValue(Boolean::class.java.classLoader) as? Boolean
        thumbURL200 = parcel.readString()
        thumbnail256 = parcel.readString()
        thumbURL2000 = parcel.readString()
        isThumbBlurred = parcel.readValue(Boolean::class.java.classLoader) as? Boolean
        type = parcel.readParcelable(RecordType::class.java.classLoader)
        size = parcel.readLong()
        accessRole = parcel.readParcelable(AccessRole::class.java.classLoader)
        shares = parcel.createTypedArrayList(Share)
        displayFirstInCarousel = parcel.readValue(Boolean::class.java.classLoader) as Boolean
        isProcessing = parcel.readValue(Boolean::class.java.classLoader) as Boolean
        displayInShares = parcel.readValue(Boolean::class.java.classLoader) as Boolean
        fileData = parcel.readParcelable(FileData::class.java.classLoader)
        backendType = parcel.readString()
        savedSort = SortType.fromServerValue(parcel.readString())
        displayTime = parcel.readString()
        timezone = parcel.readString()
    }

    constructor(recordInfo: RecordVO) {
        id = if (recordInfo.folderId != null) recordInfo.folderId else recordInfo.recordId
        archiveNr = recordInfo.archiveNbr
        archiveId = recordInfo.archiveId
        recordId = recordInfo.recordId
        folderId = recordInfo.folderId
        folderLinkId = recordInfo.folder_linkId
        parentFolderLinkId = recordInfo.parentFolder_linkId
        displayName = recordInfo.displayName
        displayDate = recordInfo.displayDT?.replace("T", " ")
        displayTime = recordInfo.displayTime
        timezone = recordInfo.timezone
        showArchiveThumb = false
        thumbURL200 = recordInfo.thumbURL200
        thumbnail256 = recordInfo.thumbnail256
        thumbURL2000 = recordInfo.thumbURL2000
        isThumbBlurred = false
        type = if (recordInfo.folderId != null) RecordType.FOLDER else RecordType.FILE
        backendType = recordInfo.type
        size = recordInfo.size ?: -1L
        accessRole = AccessRole.fromBackendValue(recordInfo.accessRole)
        initShares(recordInfo.ShareVOs)
        displayFirstInCarousel = false
        isProcessing = deriveIsProcessing(recordInfo.thumbStatus)
        displayInShares = false
    }

    constructor(recordInfo: FolderVO) {
        id = recordInfo.folderId
        archiveNr = recordInfo.archiveNbr
        archiveId = recordInfo.archiveId
        folderId = recordInfo.folderId
        folderLinkId = recordInfo.folder_linkId
        parentFolderLinkId = recordInfo.parentFolder_linkId
        displayName = recordInfo.displayName
        displayDate = recordInfo.displayDT?.replace("T", " ")
        showArchiveThumb = false
        thumbURL200 = recordInfo.thumbURL200
        thumbnail256 = recordInfo.thumbnail256
        thumbURL2000 = recordInfo.thumbURL2000
        isThumbBlurred = false
        type = RecordType.FOLDER
        accessRole = AccessRole.fromBackendValue(recordInfo.accessRole)
        savedSort = SortType.fromServerValue(recordInfo.sort)
        initShares(recordInfo.ShareVOs)
        displayFirstInCarousel = false
        isProcessing = deriveIsProcessing(recordInfo.thumbStatus)
        displayInShares = false
    }

    constructor(itemVO: ItemVO, archiveVO: ArchiveVO, showArchiveThumbnail: Boolean) {
        id = if (itemVO.folderId != null) itemVO.folderId else itemVO.recordId
        archiveId = itemVO.archiveId
        archiveNr = itemVO.archiveNbr
        recordId = itemVO.recordId
        folderId = itemVO.folderId
        folderLinkId = itemVO.folder_linkId
        parentFolderLinkId = itemVO.parentFolder_linkId
        displayName = itemVO.displayName
        displayDate = itemVO.displayDT?.replace("T", " ")
        archiveFullName = "The ${archiveVO.fullName} Archive"
        archiveThumbURL200 = archiveVO.thumbURL200
        showArchiveThumb = showArchiveThumbnail
        thumbURL200 = itemVO.thumbURL200
        thumbnail256 = itemVO.thumbnail256
        thumbURL2000 = itemVO.thumbURL2000
        isThumbBlurred = false
        type = if (itemVO.folderId != null) RecordType.FOLDER else RecordType.FILE
        backendType = itemVO.type
        accessRole = AccessRole.fromBackendValue(itemVO.accessRole)
        if (type == RecordType.FOLDER) savedSort = SortType.fromServerValue(itemVO.sort)
        initShares(itemVO.ShareVOs)
        displayFirstInCarousel = false
        isProcessing = type == RecordType.FILE &&
                itemVO.thumbnail256.isNullOrEmpty() && itemVO.thumbURL200.isNullOrEmpty()
        displayInShares = true
    }

    constructor(recordId: Int, folderLinkId: Int) {
        id = recordId
        this.recordId = recordId
        this.folderLinkId = folderLinkId
        isThumbBlurred = false
        type = RecordType.FILE
        displayFirstInCarousel = false
        isProcessing = false
        displayInShares = false
    }

    constructor(archiveNr: String, folderLinkId: Int) {
        this.archiveNr = archiveNr
        this.folderLinkId = folderLinkId
        isThumbBlurred = false
        type = RecordType.FOLDER
        displayFirstInCarousel = false
        isProcessing = false
        displayInShares = false
    }

    constructor(shareByUrlVO: Shareby_urlVO) {
        val recordInfo = shareByUrlVO.RecordVO
        id = if (recordInfo?.folderId != null) recordInfo.folderId else recordInfo?.recordId
        archiveNr = recordInfo?.archiveNbr
        recordId = recordInfo?.recordId
        folderId = recordInfo?.folderId
        folderLinkId = recordInfo?.folder_linkId
        parentFolderLinkId = recordInfo?.parentFolder_linkId
        displayName = recordInfo?.displayName
        displayDate = recordInfo?.displayDT?.replace("T", " ")
        thumbURL200 = recordInfo?.thumbURL200
        thumbnail256 = recordInfo?.thumbnail256
        thumbURL2000 = recordInfo?.thumbURL2000
        isThumbBlurred = shareByUrlVO.previewToggle == null || shareByUrlVO.previewToggle == 0
        type = if (recordInfo?.folderId != null) RecordType.FOLDER else RecordType.FILE
        backendType = recordInfo?.type
        initShares(recordInfo?.ShareVOs)
        displayFirstInCarousel = false
        isProcessing = type == RecordType.FILE &&
                recordInfo?.thumbnail256.isNullOrEmpty() && recordInfo?.thumbURL200.isNullOrEmpty()
        displayInShares = false
    }

    /**
     * Must be called after [type], [thumbnail256] and [thumbURL200] are assigned.
     * Some endpoints (e.g. search/folderAndRecord) omit thumbStatus entirely; in that
     * case infer from the data: folders render a static icon so they never spin, and
     * files spin only while no thumbnail URL exists yet (VSP-1824).
     */
    private fun deriveIsProcessing(backendThumbStatus: String?): Boolean =
        when (ThumbStatus.createFromBackendString(backendThumbStatus)) {
            ThumbStatus.RECORD_NEEDS_THUMB,
            ThumbStatus.FOLDER_COPYING,
            ThumbStatus.FOLDER_MOVING,
            ThumbStatus.FOLDER_NEW -> true
            ThumbStatus.NULL -> type == RecordType.FILE &&
                    thumbnail256.isNullOrEmpty() && thumbURL200.isNullOrEmpty()
            else -> false
        }

    private fun initShares(shareVOs: List<ShareVO>?) {
        shares = ArrayList()
        shareVOs?.let {
            for (shareVO in it) {
                (shares as ArrayList<Share>).add(Share(shareVO))
            }
        }
    }

    fun isImage(): Boolean = backendType?.endsWith(".image") == true

    fun getFolderIdentifier(): NavigationFolderIdentifier? {
        if (folderId != null && folderLinkId != null)
            return NavigationFolderIdentifier(folderId!!, folderLinkId!!)
        return null
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeValue(id)
        parcel.writeString(archiveNr)
        parcel.writeValue(archiveId)
        parcel.writeValue(recordId)
        parcel.writeValue(folderId)
        parcel.writeValue(folderLinkId)
        parcel.writeString(parentFolderArchiveNr)
        parcel.writeValue(parentFolderLinkId)
        parcel.writeString(displayName)
        parcel.writeString(displayDate)
        parcel.writeString(archiveFullName)
        parcel.writeString(archiveThumbURL200)
        parcel.writeValue(showArchiveThumb)
        parcel.writeString(thumbURL200)
        parcel.writeString(thumbnail256)
        parcel.writeString(thumbURL2000)
        parcel.writeValue(isThumbBlurred)
        parcel.writeParcelable(type, flags)
        parcel.writeLong(size)
        parcel.writeParcelable(accessRole, flags)
        parcel.writeTypedList(shares)
        parcel.writeValue(displayFirstInCarousel)
        parcel.writeValue(isProcessing)
        parcel.writeValue(displayInShares)
        parcel.writeParcelable(fileData, flags)
        parcel.writeString(backendType)
        parcel.writeString(savedSort?.toBackendString())
        parcel.writeString(displayTime)
        parcel.writeString(timezone)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<Record> {
        override fun createFromParcel(parcel: Parcel): Record {
            return Record(parcel)
        }

        override fun newArray(size: Int): Array<Record?> {
            return arrayOfNulls(size)
        }
    }
}

// A shared item's role, never above the user's role in the current archive.
fun Record.effectiveAccessRole(): AccessRole =
    accessRole?.getInferior(CurrentArchivePermissionsManager.instance.getAccessRole()) ?: AccessRole.VIEWER
