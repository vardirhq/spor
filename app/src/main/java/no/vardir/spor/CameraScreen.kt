package no.vardir.spor

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
fun ColumnScope.CameraScreen(vm: WorkModel, projectId: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val exit by rememberUpdatedState(onExit)
    BackHandler { if (!capturing && !vm.busy) exit() }
    if (!granted) {
        Text("Spor needs camera access to capture photos directly into this project.")
        Button(onClick = { request.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        TextButton(onClick = onExit) { Text("Back to project") }
        return
    }
    val previewView = remember(context) { PreviewView(context) }
    DisposableEffect(owner, previewView) {
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var preview: Preview? = null
        var imageCapture: ImageCapture? = null
        future.addListener({
            if (!disposed) {
                try {
                    val p = future.get()
                    provider = p
                    val pv = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    preview = pv
                    val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    imageCapture = ic
                    val selector = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                        CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    p.bindToLifecycle(owner, selector, pv, ic)
                    capture = ic
                } catch (e: Exception) { cameraError = e.message ?: "Camera unavailable." }
            }
        }, executor)
        onDispose {
            disposed = true
            val pv = preview
            val ic = imageCapture
            if (pv != null && ic != null) provider?.unbind(pv, ic)
            capture = null
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth().weight(1f))
    cameraError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(
        enabled = capture != null && !capturing && !vm.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 4.dp),
        onClick = {
            val ic = capture ?: return@Button
            var temporary: File? = null
            try {
                val staging = vm.stagingFile().also { temporary = it }
                capturing = true
                previewView.display?.let { ic.targetRotation = it.rotation }
                ic.takePicture(ImageCapture.OutputFileOptions.Builder(staging).build(), executor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            capturing = false
                            vm.savePhoto(projectId, staging) { exit() }
                        }
                        override fun onError(exception: ImageCaptureException) {
                            staging.delete()
                            capturing = false
                            vm.fail(exception.message ?: "Capture failed. Please try again.")
                        }
                    })
            } catch (e: Exception) {
                temporary?.delete()
                capturing = false
                vm.fail(e.message ?: "Could not capture photo.")
            }
        }
    ) { Text(if (capturing || vm.busy) "Saving…" else "Take photo") }
    TextButton(onClick = onExit, enabled = !capturing && !vm.busy,
        modifier = Modifier.fillMaxWidth()) { Text("Back to project") }
}
