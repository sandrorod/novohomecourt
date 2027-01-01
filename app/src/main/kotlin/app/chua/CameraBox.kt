package app.chua

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.util.Rational
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chua.core.Frame
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/** Rotação atual da tela; percebe até a virada de 180°, que o Android não avisa como mudança de orientação. */
@Composable fun rememberRotation(): Int {
    val ctx = LocalContext.current
    val dm = remember { ctx.getSystemService(DisplayManager::class.java) }
    fun now() = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    var r by remember { mutableIntStateOf(now()) }
    DisposableEffect(Unit) {
        val l = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) { r = now() }
        }
        dm.registerDisplayListener(l, null); onDispose { dm.unregisterDisplayListener(l) }
    }
    return r
}

/**
 * Câmera ao vivo. Prévia e análise usam o mesmo recorte 16:9, então uma fração da imagem
 * analisada é a mesma fração da tela. [onFrame] roda numa thread própria, um quadro por vez.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable fun CameraBox(front: Boolean, zoom: Float, rotation: Int, onZoomMax: (Float) -> Unit, onError: (String) -> Unit, /** Distância focal em fração do lado maior da imagem, quando o aparelho informa. */ onLens: (Float) -> Unit = {}, /** Recebe antes a imagem no tamanho original, na linha da câmera. */ raw: ((List<FrameMaker.Plane>, android.graphics.Rect, Int, Long) -> Unit)? = null, /** Para ver o corpo: a lente mais aberta que houver e, deitado, a imagem inteira do sensor (4:3), que pega mais altura. */ body: Boolean = false, /** Só gravar: a imagem vai para o vídeo e nada é analisado. */ film: androidx.camera.video.VideoCapture<androidx.camera.video.Recorder>? = null, onFrame: (Frame) -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val frame by rememberUpdatedState(onFrame)
    AndroidView({ view }, Modifier.fillMaxSize())
    DisposableEffect(front, rotation) {
        // Uma thread copia o quadro da câmera e outra analisa: juntas, muitos celulares não chegariam a 30 por segundo.
        val exec = Executors.newSingleThreadExecutor(); val work = Executors.newSingleThreadExecutor(); val waiting = AtomicInteger(); var gone = false; var provider: ProcessCameraProvider? = null; var mine = emptyList<androidx.camera.core.UseCase>()
        val fut = ProcessCameraProvider.getInstance(ctx)
        fut.addListener({
            if (gone) return@addListener
            try {
                val p = fut.get(); provider = p
                val sel = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val pick = if (p.hasCamera(sel)) sel else if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val tall = rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180; val full = body && !tall
                fun res(w: Int, h: Int) = ResolutionSelector.Builder().setAspectRatioStrategy(if (full) AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(w, h), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
                val pv = Preview.Builder().setResolutionSelector(res(if (full) 960 else 1280, 720)).setTargetRotation(rotation)
                runCatching { val info = Camera2CameraInfo.from(p.getCameraInfo(pick)); val mm = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull(); val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                    if (mm != null && sensor != null) (mm / maxOf(sensor.width, sensor.height)).takeIf { it in .5f..1.3f }?.let(onLens) }
                // Bola de basquete precisa de 30 quadros por segundo; no automático, ginásio escuro cai para 15.
                val ranges = Camera2CameraInfo.from(p.getCameraInfo(pick)).getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                if (ranges?.contains(Range(30, 30)) == true) Camera2Interop.Extender(pv).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(30, 30))
                val preview = pv.build().also { it.surfaceProvider = view.surfaceProvider }
                val an = ImageAnalysis.Builder().setResolutionSelector(res(if (full) 960 else 1280, 720)).setTargetRotation(rotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                var last = 0L
                an.setAnalyzer(exec) { img ->
                    val f = try {
                        val t = img.imageInfo.timestamp / 1_000_000
                        if (t - last < 25) null else { last = t; val p = img.planes.map { FrameMaker.Plane(it.buffer, it.rowStride, it.pixelStride) }; if (!gone) runCatching { raw?.invoke(p, img.cropRect, img.imageInfo.rotationDegrees, t) }; FrameMaker.from(p, img.cropRect, img.imageInfo.rotationDegrees, t) }
                    } finally { img.close() }
                    if (f != null && !gone && waiting.get() < 4) { waiting.incrementAndGet(); try { work.execute { try { if (!gone) frame(f) } finally { waiting.decrementAndGet() } } } catch (_: RejectedExecutionException) { } }
                }
                val port = ViewPort.Builder(if (tall) Rational(9, 16) else if (full) Rational(4, 3) else Rational(16, 9), rotation).build()
                film?.targetRotation = rotation; val second: androidx.camera.core.UseCase = film ?: an; p.unbindAll(); mine = listOf(preview, second)
                camera = p.bindToLifecycle(owner, pick, UseCaseGroup.Builder().setViewPort(port).addUseCase(preview).addUseCase(second).build())
                onZoomMax(camera!!.cameraInfo.zoomState.value?.maxZoomRatio?.coerceAtMost(5f) ?: 1f)
            } catch (t: Throwable) { onError("Não consegui abrir a câmera. Feche outros apps que a estejam usando e tente de novo.") }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { gone = true; provider?.unbind(*mine.toTypedArray()); camera = null; exec.shutdown(); work.shutdown() }
    }
    LaunchedEffect(camera, zoom) { camera?.let { c -> c.cameraControl.setZoomRatio(if (body) (c.cameraInfo.zoomState.value?.minZoomRatio ?: 1f).coerceAtMost(1f) else zoom) } }
}
