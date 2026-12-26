package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private val Context.wallpaperDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "karya_wallpaper_prefs"
)

data class WallpaperState(
    val version: Long = 0L,
    val scrimAlpha: Float = 0.42f
) {
    val hasWallpaper: Boolean get() = version > 0L
}

class WallpaperPreferencesRepository(private val context: Context) {

    private val appContext = context.applicationContext
    private val wallpaperFile: File
        get() = File(appContext.filesDir, WALLPAPER_FILE_NAME)

    private object Keys {
        val WALLPAPER_VERSION = longPreferencesKey("wallpaper_version")
        val SCRIM_ALPHA = floatPreferencesKey("scrim_alpha")
    }

    val stateFlow: Flow<WallpaperState> = appContext.wallpaperDataStore.data.map { prefs ->
        val version = prefs[Keys.WALLPAPER_VERSION] ?: 0L
        val validVersion = if (version > 0L && wallpaperFile.exists()) version else 0L
        WallpaperState(
            version = validVersion,
            scrimAlpha = (prefs[Keys.SCRIM_ALPHA] ?: 0.42f).coerceIn(0f, 0.85f)
        )
    }

    /**
     * Decodes a picked image URI safely (downscaled, EXIF-rotated), saves it to
     * app-private storage, and updates the stored wallpaper version.
     */
    suspend fun saveWallpaperFromUri(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: error("Unable to open selected image.")

            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                error("Selected file is not a valid image.")
            }

            val sampleSize = calculateInSampleSize(
                boundsOpts.outWidth,
                boundsOpts.outHeight,
                MAX_DIMENSION_PX
            )
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: error("Unable to decode selected image.")

            val orientation = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val rotated = rotateBitmapIfNeeded(decoded, orientation)
            if (rotated !== decoded) decoded.recycle()

            val targetFile = wallpaperFile
            val tempFile = File(appContext.filesDir, "${WALLPAPER_FILE_NAME}.tmp")
            FileOutputStream(tempFile).use { out ->
                rotated.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            rotated.recycle()

            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            appContext.wallpaperDataStore.edit { prefs ->
                prefs[Keys.WALLPAPER_VERSION] = System.currentTimeMillis()
            }
            Unit
        }
    }

    suspend fun loadWallpaperBitmap(): Bitmap? = withContext(Dispatchers.IO) {
        val file = wallpaperFile
        if (!file.exists()) return@withContext null
        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    suspend fun updateScrimAlpha(alpha: Float) {
        appContext.wallpaperDataStore.edit { prefs ->
            prefs[Keys.SCRIM_ALPHA] = alpha.coerceIn(0f, 0.85f)
        }
    }

    suspend fun clearWallpaper() = withContext(Dispatchers.IO) {
        if (wallpaperFile.exists()) wallpaperFile.delete()
        appContext.wallpaperDataStore.edit { prefs ->
            prefs[Keys.WALLPAPER_VERSION] = 0L
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while (width / inSampleSize > maxDim * 2 || height / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        private const val WALLPAPER_FILE_NAME = "custom_wallpaper.jpg"
        private const val MAX_DIMENSION_PX = 1600
    }
}
