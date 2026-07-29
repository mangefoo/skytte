package se.mindphaser.skytte.ui.images

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import se.mindphaser.skytte.R
import se.mindphaser.skytte.data.images.ImageManager
import java.io.File

/**
 * Photo attachments for an edit surface: a thumbnail strip with remove badges, gallery/camera
 * add buttons and a tap-to-view full-screen dialog. Images are persisted eagerly on add (entity
 * saves are fire-and-forget), so the caller must track ids reported via [onImageAdded] and delete
 * them if the edit is cancelled — see the orphan rule at each call site.
 */
@Composable
fun PhotoSection(
    photoIds: List<String>,
    onPhotoIdsChange: (List<String>) -> Unit,
    onImageAdded: (String) -> Unit,
    imageManager: ImageManager,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var processing by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }
    var viewingId by remember { mutableStateOf<String?>(null) }
    // The add coroutine outlives the composition frame; read the latest list when it finishes.
    val currentPhotoIds by rememberUpdatedState(photoIds)

    fun addUris(uris: List<Uri>, tempFile: File? = null) {
        if (uris.isEmpty()) {
            tempFile?.delete()
            return
        }
        scope.launch {
            processing = true
            showError = false
            val newIds = mutableListOf<String>()
            for (uri in uris) {
                val id = imageManager.addFromUri(uri)
                if (id != null) {
                    onImageAdded(id)
                    newIds += id
                } else {
                    showError = true
                }
            }
            if (newIds.isNotEmpty()) onPhotoIdsChange(currentPhotoIds + newIds)
            tempFile?.delete()
            processing = false
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris -> addUris(uris) }

    var cameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = cameraCapture ?: return@rememberLauncherForActivityResult
        cameraCapture = null
        if (success) addUris(listOf(capture.first), tempFile = capture.second)
        else capture.second.delete()
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.photos_label), style = MaterialTheme.typography.labelLarge)

        if (photoIds.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items = photoIds, key = { it }) { id ->
                    PhotoThumbnail(
                        id = id,
                        imageManager = imageManager,
                        onClick = { viewingId = id },
                        onRemove = { onPhotoIdsChange(photoIds - id) },
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !processing
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.add_photo_gallery), Modifier.padding(start = 6.dp))
            }
            OutlinedButton(
                onClick = {
                    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                    // Best-effort cleanup of temp files a crashed capture may have left behind.
                    dir.listFiles()?.forEach { it.delete() }
                    val file = File(dir, "capture-${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(
                        context, "${context.packageName}.fileprovider", file
                    )
                    cameraCapture = uri to file
                    cameraLauncher.launch(uri)
                },
                enabled = !processing
            ) {
                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.add_photo_camera), Modifier.padding(start = 6.dp))
            }
            if (processing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }

        if (showError) {
            Text(
                stringResource(R.string.photo_add_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    viewingId?.let { id ->
        FullScreenPhotoDialog(id = id, imageManager = imageManager, onDismiss = { viewingId = null })
    }
}

/** Small "has photos" indicator for list cards — count only, no blob loads while scrolling. */
@Composable
fun PhotoCountBadge(count: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Outlined.Image,
            contentDescription = stringResource(R.string.photos_label),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Text(
            "$count",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun PhotoThumbnail(
    id: String,
    imageManager: ImageManager,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, id) {
        value = imageManager.loadBitmap(id)
    }
    Box(Modifier.size(80.dp)) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClick)
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(22.dp)
                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.remove_photo),
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun FullScreenPhotoDialog(
    id: String,
    imageManager: ImageManager,
    onDismiss: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, id) {
        value = imageManager.loadBitmap(id)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss)
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.photo),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = Color.White
                )
            }
        }
    }
}
