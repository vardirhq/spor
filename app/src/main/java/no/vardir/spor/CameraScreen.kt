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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
internal fun ColumnScope.CameraScreen(vm: WorkModel, project: Project, onExit: () -> Unit) {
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
        JournalNavigation("Timeline", title = "Capture", onBack = onExit)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Camera access", style = MaterialTheme.typography.displaySmall)
            Text("Allow Spor to take photos for ${project.name}.", style = MaterialTheme.typography.bodyLarge)
            Button(onClick = { request.launch(Manifest.permission.CAMERA) }, shape = MaterialTheme.shapes.medium) {
                Text("Allow camera")
            }
        }
        return
    }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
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
    Surface(
        Modifier.fillMaxWidth().weight(1f), color = Color(0xFF101713), contentColor = Color.White
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onExit, enabled = !capturing && !vm.busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = JournalLime)
                ) { Text("Cancel") }
                Text(project.name, Modifier.weight(1f).padding(start = 8.dp),
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium)
            }
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp)
                    .clip(MaterialTheme.shapes.large).background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                val unavailable = cameraError
                if (unavailable != null) {
                    Text(unavailable, Modifier.padding(24.dp), color = Color.White)
                } else if (capture == null) {
                    CircularProgressIndicator(color = JournalLime)
                }
            }
            val takePhoto: () -> Unit = capturePhoto@{
                val ic = capture ?: return@capturePhoto
                var temporary: File? = null
                try {
                    val staging = vm.stagingFile().also { temporary = it }
                    capturing = true
                    previewView.display?.let { ic.targetRotation = it.rotation }
                    ic.takePicture(ImageCapture.OutputFileOptions.Builder(staging).build(), executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                capturing = false
                                vm.savePhoto(project.id, staging) { exit() }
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
            Column(
                Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val saving = capturing || vm.busy
                val ready = capture != null && !saving
                IconButton(
                    onClick = takePhoto,
                    enabled = ready,
                    modifier = Modifier.size(72.dp)
                        .semantics { contentDescription = "Take photo" }
                        .border(2.dp, if (ready) JournalLime else JournalMist, CircleShape)
                ) {
                    if (saving) {
                        CircularProgressIndicator(Modifier.size(31.dp), color = JournalLime)
                    } else {
                        Box(
                            Modifier.size(55.dp).clip(CircleShape)
                                .background(if (ready) JournalLime else Color(0xFF63716A)),
                            contentAlignment = Alignment.Center
                        ) {
                            CameraGlyph(JournalGreen)
                        }
                    }
                }
                Text(if (saving) "Saving…" else "Take photo",
                    color = JournalMist, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
