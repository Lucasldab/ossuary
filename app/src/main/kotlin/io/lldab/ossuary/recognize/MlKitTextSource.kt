package io.lldab.ossuary.recognize

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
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
            // Listeners run on ML Kit's thread, not main: the analyzer thread waits on them,
            // and main must never be part of that wait (leaving Scan would stall).
            client.process(input)
                .addOnSuccessListener(DIRECT) { cont.resume(it) }
                .addOnFailureListener(DIRECT) { cont.resumeWithException(it) }
                .addOnCanceledListener(DIRECT) { cont.cancel() }
        }
        return text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { TextLine(line.text, it.top.toFloat(), it.bottom.toFloat()) }
        }
    }

    override fun close() = client.close()

    private companion object {
        val DIRECT = Executor(Runnable::run)
    }
}
