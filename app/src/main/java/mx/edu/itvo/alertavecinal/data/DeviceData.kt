package mx.edu.itvo.alertavecinal.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import mx.edu.itvo.alertavecinal.domain.Coordinates
import mx.edu.itvo.alertavecinal.domain.LocationTracker
import mx.edu.itvo.alertavecinal.domain.PhotoRepository
import java.io.File

class GpsTracker(private val client: FusedLocationProviderClient) : LocationTracker {
    @SuppressLint("MissingPermission")
    override suspend fun currentLocation(): Coordinates {
        val cancellation = CancellationTokenSource()
        val location = try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancellation.token).await()
        } finally {
            cancellation.cancel()
        } ?: error("No pude obtener tu ubicación. Activa la ubicación e inténtalo nuevamente.")
        return Coordinates(location.latitude, location.longitude)
    }
}

class PhotoFiles(private val context: Context, private val cloud: FirebaseServices) : PhotoRepository {
    override fun createCameraDestination(): String {
        val folder = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File.createTempFile("camera-", ".jpg", folder)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
    }

    override suspend fun compress(source: String): String = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source)
        val resolver = context.contentResolver
        val bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val maxDimension = maxOf(info.size.width, info.size.height)
                if (maxDimension > 1280) {
                    decoder.setTargetSize(
                        (info.size.width * 1280L / maxDimension).toInt().coerceAtLeast(1),
                        (info.size.height * 1280L / maxDimension).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1280) inSampleSize *= 2
            }
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("No pude leer la fotografía.")
        }
        val folder = File(context.filesDir, "outbox").apply { mkdirs() }
        val file = File.createTempFile("photo-", ".jpg", folder)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 75, it)) }
            file.absolutePath
        } catch (error: Exception) {
            file.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
    }

    override suspend fun discardDraft(path: String) {
        withContext(Dispatchers.IO) { File(path).delete() }
    }

    override suspend fun preview(photo: String, queued: Boolean): String? = withContext(Dispatchers.IO) {
        if (queued) return@withContext File(photo).takeIf { it.isFile }?.absolutePath
        val cache = File(context.cacheDir, "evidence").apply { mkdirs() }
        val target = File(cache, photo.substringAfterLast('/'))
        if (!target.isFile || target.length() == 0L) {
            val temporary = File.createTempFile("download-", ".tmp", cache)
            try {
                cloud.storage.reference.child(photo).getFile(temporary).await()
                check(temporary.renameTo(target))
            } finally {
                temporary.delete()
            }
        }
        target.absolutePath
    }
}
