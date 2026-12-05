package io.lldab.ossuary.recognize

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit's bundled (offline) Latin text recogniser as a TextSource of CameraX frames.
 * Coordinates are in the upright image. The caller closes each ImageProxy only after
 * lines() returns, so callers must not cancel lines() while they still hold the frame:
 * the ML Kit Task reads the frame's pixels until it completes.
 */
class MlKitTextSource : TextSource<ImageProxy>, AutoCloseable {
    private val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    @OptIn(ExperimentalGetImage::class)
    override suspend fun lines(frame: ImageProxy): List<TextLine> {
        val media = frame.image ?: return emptyList()
        val input = InputImage.fromMediaImage(media, frame.imageInfo.rotationDegrees)
        val text: Text = suspendCancellableCoroutine { cont ->
            client.process(input)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
                .addOnCanceledListener { cont.cancel() }
        }
        val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { TextLine(line.text, it.top.toFloat(), it.bottom.toFloat()) }
        }
        if (io.lldab.ossuary.BuildConfig.DEBUG) {
            android.util.Log.d("OssuaryOcr", "${frame.width}x${frame.height} rot=${frame.imageInfo.rotationDegrees} " +
                lines.joinToString(" | ") { "${it.top.toInt()}:${it.text}" })
        }
        return lines
    }

    override fun close() = client.close()
}
