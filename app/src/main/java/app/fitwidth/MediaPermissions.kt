package app.fitwidth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Read access follows the platform split: READ_MEDIA_IMAGES on API 33+,
 * plus the partial-access permission on API 34+, and READ_EXTERNAL_STORAGE
 * before that. Writing through MediaStore needs no permission on API 29+.
 * API 26–28 still need WRITE_EXTERNAL_STORAGE to create a file in public Pictures.
 */
internal object MediaPermissions {
    fun readPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun writePermission(): String? =
        if (Build.VERSION.SDK_INT <= 28) Manifest.permission.WRITE_EXTERNAL_STORAGE else null

    fun hasWritePermission(context: Context): Boolean {
        val permission = writePermission() ?: return true
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }
}
