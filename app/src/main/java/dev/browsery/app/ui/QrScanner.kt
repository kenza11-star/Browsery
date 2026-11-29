package dev.browsery.app.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dev.browsery.app.otp.QrDecode
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Pratinjau kamera belakang yang membaca QR di perangkat. [onText] dipanggil sekali (di thread utama). */
@Composable
fun QrScanner(modifier: Modifier = Modifier, onText: (String) -> Unit) {
    val ctx = LocalContext.current
    val owner = ctx.findActivity() as? LifecycleOwner
    val executor = remember { Executors.newSingleThreadExecutor() }
    val finished = remember { AtomicBoolean(false) }
    val holder = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.unbindAll()
            executor.shutdown()
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            val view = PreviewView(c)
            val future = ProcessCameraProvider.getInstance(c)
            future.addListener(
                {
                    try {
                        val provider = future.get()
                        holder[0] = provider
                        val preview = Preview.Builder().build()
                        preview.setSurfaceProvider(view.surfaceProvider)
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(executor) { img ->
                            try {
                                if (!finished.get()) {
                                    val plane = img.planes[0]
                                    val buf = plane.buffer
                                    val bytes = ByteArray(buf.remaining())
                                    buf.get(bytes)
                                    val text = QrDecode.fromYPlane(bytes, plane.rowStride, img.width, img.height)
                                    if (text != null && finished.compareAndSet(false, true)) view.post { onText(text) }
                                }
                            } finally {
                                img.close()
                            }
                        }
                        provider.unbindAll()
                        if (owner != null) provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    } catch (e: Exception) {
                        // kamera tidak tersedia: pengguna tetap bisa memakai "Dari gambar" atau kunci manual
                    }
                },
                ContextCompat.getMainExecutor(c),
            )
            view
        },
    )
}
