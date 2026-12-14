package dev.readaloud.document

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

/** The newest screenshot or camera photo on the phone (needs READ_MEDIA_IMAGES). */
object RecentImages {
    enum class Kind(val noun: String, val pathLike: String) {
        SCREENSHOT("screenshot", "%Screenshots%"),
        PHOTO("photo", "DCIM/%")
    }

    data class Found(val uri: Uri, val addedEpochSeconds: Long)

    fun newest(context: Context, kind: Kind): Found? {
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        context.contentResolver
            .query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                arrayOf(kind.pathLike),
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                if (!c.moveToFirst()) return null
                val id = c.getLong(0)
                return Found(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), c.getLong(1))
            }
        return null
    }

    /** "5 minutes ago", "yesterday", "3 days ago": how old a picture is, for speech. */
    fun age(addedEpochSeconds: Long, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): String {
        val s = (nowEpochSeconds - addedEpochSeconds).coerceAtLeast(0)
        fun plural(n: Long, unit: String) = if (n == 1L) "1 $unit ago" else "$n ${unit}s ago"
        return when {
            s < 60 -> "just now"
            s < 3600 -> plural(s / 60, "minute")
            s < 86_400 -> plural(s / 3600, "hour")
            s < 2 * 86_400 -> "yesterday"
            else -> plural(s / 86_400, "day")
        }
    }
}
