package app.notesphere.ui.canvas

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/** Bounded, async image cache for image notes. Decodes down-sampled bitmaps (never full-resolution photos). */
class ImageStore(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
    private val cache = object : LruCache<String, ImageBitmap>(20 * 1024 * 1024) { override fun sizeOf(key: String, v: ImageBitmap) = v.width * v.height * 4 }
    private val loading = ConcurrentHashMap.newKeySet<String>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    /** Bumped when an image arrives so the canvas redraws (read inside draw). */
    var version by mutableIntStateOf(0); private set
    val sizeBytes get() = cache.size()

    fun peek(uri: String): ImageBitmap? = cache.get(uri)
    fun hasFailed(uri: String) = uri in failed

    fun request(uri: String, maxPx: Int = 640) {
        if (cache.get(uri) != null || uri in failed || !loading.add(uri)) return
        scope.launch {
            try {
                val u = Uri.parse(uri)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
                if (o.outWidth <= 0) { failed.add(uri); return@launch }
                var s = 1; while (o.outWidth / (s * 2) >= maxPx || o.outHeight / (s * 2) >= maxPx) s *= 2
                val bmp = context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
                if (bmp == null) failed.add(uri) else { cache.put(uri, bmp.asImageBitmap()); withContext(Dispatchers.Main) { version++ } }
            } catch (e: Exception) { failed.add(uri) } finally { loading.remove(uri) }
        }
    }
    fun trim() = cache.evictAll()
    fun forget(uri: String) { cache.remove(uri); failed.remove(uri) }
}
