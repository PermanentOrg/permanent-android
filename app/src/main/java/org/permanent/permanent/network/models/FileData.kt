package org.permanent.permanent.network.models

import android.os.Parcel
import android.os.Parcelable
import org.permanent.permanent.Constants
import org.permanent.permanent.models.AccessRole
import org.permanent.permanent.models.Coordinates
import org.permanent.permanent.models.PlaceAddress
import org.permanent.permanent.models.DisplayDated
import org.permanent.permanent.models.FileType
import org.permanent.permanent.models.Tag

class FileData private constructor() : Parcelable, DisplayDated {
    var recordId: Int = -1
    var folderLinkId: Int = -1
    var archiveId: Int = -1
    var archiveNr: String? = null
    var accessRole: AccessRole? = null
    var fileName: String? = null
    var displayName: String? = null
    var description: String? = null
    override var displayDate: String? = null
    override var displayTime: String? = null
    override var timezone: String? = null
    var createdDate: String? = null
    var updatedDate: String? = null
    var derivedDate: String? = null
    var derivedCreatedDate: String? = null
    var size: Long = -1L
    var originalFileName: String? = null
    var originalFileType: String? = null
    var completeAddress: String? = null
    var place: PlaceAddress? = null
    var latitude: Double = -1.0
    var longitude: Double = -1.0
    val hasCoordinates: Boolean
        get() = latitude != -1.0 && longitude != -1.0
    var coordinates: Coordinates?
        get() = if (hasCoordinates) Coordinates(latitude, longitude) else null
        set(value) {
            latitude = value?.latitude ?: -1.0
            longitude = value?.longitude ?: -1.0
        }
    var fileURL: String? = null
    var downloadURL: String? = null
    var thumbnail256: String? = null
    var thumbURL2000: String? = null
    var contentType: String? = null
    // Non-null when the record renders through the native PDF viewer: the file itself for
    // a PDF original, or the backend-generated PDF access copy for document types the
    // WebView can't render (spreadsheets etc.). This is the single source of the PDF-vs-
    // WebView routing decision. Preview-only: download/share/filename stay on the original.
    var pdfPreviewURL: String? = null
    // The user's own upload, which "Open with…" hands to another app when no preview renders
    var originalUploadName: String? = null
    var originalURL: String? = null
    var originalContentType: String? = null
    var width: Int = -1
    var height: Int = -1
    var tags: List<Tag>? = null

    constructor(recordVO: RecordVO) : this() {
        recordId = recordVO.recordId ?: -1
        folderLinkId = recordVO.folder_linkId ?: -1
        archiveId = recordVO.archiveId ?: -1
        archiveNr = recordVO.archiveNbr
        accessRole = AccessRole.fromBackendValue(recordVO.accessRole)
        val fileVOs = recordVO.FileVOs ?: emptyList()

        val fileVO: FileVO? = when {
            // Prefer converted MP4 if available
            fileVOs.any { it.contentType?.equals("video/mp4", true) == true } -> {
                fileName = recordVO.displayName + ".mp4"
                fileVOs.first { it.contentType?.equals("video/mp4", true) == true }
            }
            // Fallback to any other video type
            fileVOs.any { it.contentType?.startsWith("video/", true) == true } -> {
                fileName = recordVO.uploadFileName
                fileVOs.first { it.contentType?.startsWith("video/", true) == true }
            }
            // Prefer the converted access copy for images (always a decodable JPEG),
            // fall back to the original upload below if no access copy exists
            fileVOs.any { it.contentType?.startsWith("image/", true) == true && it.isAccessCopy() } -> {
                fileName = recordVO.uploadFileName
                fileVOs.first { it.contentType?.startsWith("image/", true) == true && it.isAccessCopy() }
            }
            // Otherwise just take the first available file
            else -> {
                fileName = recordVO.uploadFileName
                fileVOs.firstOrNull()
            }
        }
        displayName = recordVO.displayName
        description = recordVO.description
        displayDate = recordVO.displayDT?.replace("T", " ")
        displayTime = recordVO.displayTime
        timezone = recordVO.timezone
        createdDate = recordVO.createdDT?.replace("T", " ")
        updatedDate = recordVO.updatedDT?.replace("T", " ")
        derivedDate = recordVO.derivedDT?.replace("T", " ")
        derivedCreatedDate = recordVO.derivedCreatedDT?.replace("T", " ")
        size = recordVO.size ?: -1L
        originalFileName = recordVO.uploadFileName?.substringBefore(".")
        originalFileType = recordVO.uploadFileName?.substringAfter(".")

        completeAddress = recordVO.LocnVO?.getRecordAddress()
        place = PlaceAddress.from(recordVO.LocnVO).takeUnless { it.isEmpty }
        latitude = recordVO.LocnVO?.latitude ?: -1.0
        longitude = recordVO.LocnVO?.longitude ?: -1.0

        fileURL = fileVO?.fileURL
        downloadURL = fileVO?.downloadURL
        thumbnail256 = recordVO.thumbnail256
        thumbURL2000 = recordVO.thumbURL2000
        contentType = fileVO?.contentType
        pdfPreviewURL = if (contentType?.contains(FileType.PDF.toString(), true) == true) {
            fileURL
        } else {
            findPdfAccessCopyURL(fileVOs, contentType)
        }
        // Access copies carry null dimensions — fall back to the original file's
        val originalVO = fileVOs.firstOrNull { it.format == Constants.FILE_FORMAT_ORIGINAL }
        originalUploadName = recordVO.uploadFileName
        originalURL = originalVO?.downloadURL ?: originalVO?.fileURL
        originalContentType = originalVO?.contentType
        width = fileVO?.width ?: originalVO?.width ?: -1
        height = fileVO?.height ?: originalVO?.height ?: -1
        initTags(recordVO.TagVOs)
    }

    private fun initTags(tagVOs: List<TagVO>?) {
        tags = ArrayList()
        tagVOs?.let {
            for (tagVO in it) {
                (tags as ArrayList<Tag>).add(Tag(tagVO))
            }
        }
    }

    constructor(parcel: Parcel) : this() {
        recordId = parcel.readInt()
        folderLinkId = parcel.readInt()
        archiveId = parcel.readInt()
        archiveNr = parcel.readString()
        accessRole = parcel.readParcelable(AccessRole::class.java.classLoader)
        fileName = parcel.readString()
        displayName = parcel.readString()
        description = parcel.readString()
        displayDate = parcel.readString()
        createdDate = parcel.readString()
        updatedDate = parcel.readString()
        derivedDate = parcel.readString()
        derivedCreatedDate = parcel.readString()
        size = parcel.readLong()
        originalFileName = parcel.readString()
        originalFileType = parcel.readString()
        completeAddress = parcel.readString()
        place = parcel.readParcelable(PlaceAddress::class.java.classLoader)
        latitude = parcel.readDouble()
        longitude = parcel.readDouble()
        fileURL = parcel.readString()
        downloadURL = parcel.readString()
        thumbnail256 = parcel.readString()
        thumbURL2000 = parcel.readString()
        contentType = parcel.readString()
        pdfPreviewURL = parcel.readString()
        width = parcel.readInt()
        height = parcel.readInt()
        tags = parcel.createTypedArrayList(Tag)
        displayTime = parcel.readString()
        originalUploadName = parcel.readString()
        originalURL = parcel.readString()
        originalContentType = parcel.readString()
        timezone = parcel.readString()
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeInt(recordId)
        parcel.writeInt(folderLinkId)
        parcel.writeInt(archiveId)
        parcel.writeString(archiveNr)
        parcel.writeParcelable(accessRole, flags)
        parcel.writeString(fileName)
        parcel.writeString(displayName)
        parcel.writeString(description)
        parcel.writeString(displayDate)
        parcel.writeString(createdDate)
        parcel.writeString(updatedDate)
        parcel.writeString(derivedDate)
        parcel.writeString(derivedCreatedDate)
        parcel.writeLong(size)
        parcel.writeString(originalFileName)
        parcel.writeString(originalFileType)
        parcel.writeString(completeAddress)
        parcel.writeParcelable(place, flags)
        parcel.writeDouble(latitude)
        parcel.writeDouble(longitude)
        parcel.writeString(fileURL)
        parcel.writeString(downloadURL)
        parcel.writeString(thumbnail256)
        parcel.writeString(thumbURL2000)
        parcel.writeString(contentType)
        parcel.writeString(pdfPreviewURL)
        parcel.writeInt(width)
        parcel.writeInt(height)
        parcel.writeTypedList(tags)
        parcel.writeString(displayTime)
        parcel.writeString(originalUploadName)
        parcel.writeString(originalURL)
        parcel.writeString(originalContentType)
        parcel.writeString(timezone)
    }

    fun getTagIds(): ArrayList<String> {
        val resultList = ArrayList<String>()
        tags?.let {
            for (tag in it) {
                tag.tagId?.let { tagId -> resultList.add(tagId) }
            }
        }
        return resultList
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<FileData> {
        override fun createFromParcel(parcel: Parcel): FileData {
            return FileData(parcel)
        }

        override fun newArray(size: Int): Array<FileData?> {
            return arrayOfNulls(size)
        }

        /**
         * Picks the backend-generated PDF rendition for records the app can't render
         * natively (spreadsheets and other documents): the selected variant is neither
         * image, video nor PDF, and the record carries an Archivematica PDF access copy.
         * fileURL is preferred — downloadURL carries an attachment content-disposition,
         * which makes the load a download instead of a render.
         */
        fun findPdfAccessCopyURL(fileVOs: List<FileVO>, selectedContentType: String?): String? {
            val isNativelyRenderable = listOf(FileType.IMAGE, FileType.VIDEO, FileType.PDF)
                .any { selectedContentType?.contains(it.toString(), true) == true }
            if (isNativelyRenderable) return null
            val accessCopy = fileVOs.firstOrNull { it.isPdfAccessCopy() } ?: return null
            return accessCopy.fileURL ?: accessCopy.downloadURL
        }
    }
}