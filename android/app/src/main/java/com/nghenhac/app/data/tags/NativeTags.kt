package com.nghenhac.app.data.tags

import android.os.ParcelFileDescriptor
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib

internal object NativeTags : TagFiles {
    override fun read(file: ParcelFileDescriptor): TagMap? = native {
        TagLib.getMetadata(file.dup().detachFd(), readPictures = false)?.propertyMap?.mapValues { it.value.toList() }
    }

    override fun write(file: ParcelFileDescriptor, tags: TagMap): Boolean = native {
        TagLib.savePropertyMap(file.dup().detachFd(), HashMap(tags.mapValues { it.value.toTypedArray() }))
    } == true

    override fun cover(file: ParcelFileDescriptor, jpeg: ByteArray?): Boolean = native {
        val pictures = if (jpeg == null) emptyArray() else arrayOf(Picture(jpeg, "", "Front Cover", "image/jpeg"))
        TagLib.savePictures(file.dup().detachFd(), pictures)
    } == true

    private fun <T> native(block: () -> T): T? = try {
        block()
    } catch (_: LinkageError) {
        null
    }
}
