package com.lagradost.cloudstream3.gentv

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/** Read-only bridge from CloudStream's prepared cover cache to the GHCP host. */
class GentvCoverProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException("Context unavailable")
        if ((mode != "r" && mode != "rt") ||
            GentvHomeContentSecurity.resolveTrustedHostPackage(context, Binder.getCallingUid()) == null
        ) {
            throw FileNotFoundException("Caller is not allowed")
        }
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != "cover") {
            throw FileNotFoundException("Unknown cover")
        }
        val episodeId = segments[1].toIntOrNull() ?: throw FileNotFoundException("Invalid cover")
        val revision = segments[2]
        if (!revision.matches(Regex("[0-9a-f]{1,8}"))) throw FileNotFoundException("Invalid revision")
        val file = GentvCoverCache.cachedFile(context, episodeId, revision)
        if (!file.isFile || file.length() !in 1..(2L * 1024L * 1024L)) {
            throw FileNotFoundException("Cover unavailable")
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
