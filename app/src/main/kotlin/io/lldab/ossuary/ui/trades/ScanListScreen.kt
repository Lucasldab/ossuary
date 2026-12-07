package io.lldab.ossuary.ui.trades

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.FromList
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.scan.CameraPreview
import io.lldab.ossuary.ui.theme.Background
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/** The camera, waiting for the QR code of a Pick list; [onMade] gets the Trade it became. */
@Composable
fun ScanListScreen(container: AppContainer, onMade: suspend (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    LaunchedEffect(Unit) { if (!hasCamera) askCamera.launch(Manifest.permission.CAMERA) }
    BackHandler(onBack = onBack)

    val codes = remember { MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST) }
    val analyzer = remember {
        ImageAnalysis.Analyzer { frame ->
            frame.use {
                val plane = it.planes[0]
                val luma = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
                readQr(luma, it.width, it.height, plane.rowStride)?.let(codes::tryEmit)
            }
        }
    }
    var message by remember { mutableStateOf("Point the camera at the list's QR code") }
    LaunchedEffect(Unit) {
        // one code at a time; the same code again (the next frame) is not read twice
        var last: String? = null
        codes.collect { text ->
            if (text == last) return@collect
            last = text
            when (val r = container.collection.tradeFromList(text)) {
                is FromList.Made -> onMade(r.trade)
                FromList.NotAList -> message = "That code is not a card list"
                is FromList.NothingFree -> message = nothingFreeText(r.left)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (hasCamera) CameraPreview(analyzer, Modifier.fillMaxSize())
        else Text("No camera permission: share the list's link to Ossuary instead.", Modifier.align(Alignment.Center).padding(16.dp), color = OnSurfaceMuted)
        Column(Modifier.fillMaxWidth().background(Background.copy(alpha = 0.85f)).padding(8.dp)) {
            TextButton(onClick = onBack) { OneLine("← Trades") }
            if (hasCamera) Text(message, Modifier.padding(horizontal = 12.dp))
        }
    }
}
