package com.techradar.app.ui

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techradar.app.data.image.DownloadedImage
import com.techradar.app.data.image.ImageSaver
import com.techradar.app.ui.components.NetworkImage
import kotlinx.coroutines.launch

/**
 * Full-screen article image. Pinch or double-tap to zoom, drag when zoomed, and save the
 * original bytes. Android 10+ writes to Pictures/TechRadar; older versions open the system
 * document picker, so no storage permission is required on any supported release.
 */
@Composable
fun ImageViewerDialog(
    url: String,
    strings: AppStrings,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember(url) { mutableStateOf(false) }
    var picking by remember(url) { mutableStateOf(false) }
    var pendingDocument by remember(url) { mutableStateOf<DownloadedImage?>(null) }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/*"),
    ) { uri ->
        val image = pendingDocument
        pendingDocument = null
        picking = false
        if (uri != null && image != null) {
            saving = true
            scope.launch {
                val saved = ImageSaver.writeToDocument(context, uri, image.bytes)
                saving = false
                Toast.makeText(
                    context,
                    if (saved) {
                        strings.p("تم حفظ الصورة", "Image saved")
                    } else {
                        strings.p("تعذّر حفظ الصورة", "Couldn't save the image")
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun saveImage() {
        if (saving || picking) return
        saving = true
        scope.launch {
            val image = ImageSaver.download(url)
            if (image == null) {
                saving = false
                Toast.makeText(
                    context,
                    strings.p("تعذّر تنزيل الصورة", "Couldn't download the image"),
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            val name = ImageSaver.fileName(image.mimeType, url)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val saved = ImageSaver.saveToGallery(context, image, name)
                saving = false
                Toast.makeText(
                    context,
                    if (saved) {
                        strings.p("تم حفظ الصورة في المعرض", "Image saved to your gallery")
                    } else {
                        strings.p("تعذّر حفظ الصورة", "Couldn't save the image")
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                saving = false
                picking = true
                pendingDocument = image
                documentLauncher.launch(name)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Box(modifier = Modifier.fillMaxSize()) {
                ZoomableArticleImage(
                    url = url,
                    contentDescription = strings.p("صورة الخبر", "Story image"),
                )
                Text(
                    text = strings.p(
                        "استخدم إصبعين للتكبير أو اضغط مرتين",
                        "Pinch or double-tap to zoom",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(24.dp)),
                ) {
                    IconButton(onClick = ::saveImage, enabled = !saving && !picking) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = strings.p("حفظ الصورة", "Save image"),
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = strings.p("إغلاق", "Close"),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableArticleImage(url: String, contentDescription: String) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    fun clamped(candidate: Offset, currentScale: Float): Offset {
        val maxX = (viewport.width * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (viewport.height * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewport = it }
            .pointerInput(url) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 5f)
                    scale = next
                    offset = if (next <= 1f) Offset.Zero else clamped(offset + pan, next)
                }
            }
            .pointerInput(url) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    },
                )
            },
    ) {
        NetworkImage(
            url = url,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentDescription = contentDescription,
            maxPx = 3200,
            contentScale = ContentScale.Fit,
        )
    }
}
