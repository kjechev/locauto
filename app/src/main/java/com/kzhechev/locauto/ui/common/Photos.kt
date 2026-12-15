package com.kzhechev.locauto.ui.common

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.kzhechev.locauto.R
import java.io.File

/** Camera and gallery buttons. The camera is the system app, so no permission is needed. */
@Composable
fun PhotoButtons(newCameraTarget: () -> Uri, onPicked: (List<Uri>) -> Unit, onNoCamera: () -> Unit, multiple: Boolean = true) {
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = target
        if (taken && uri != null) onPicked(listOf(uri))
        target = null
    }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(listOf(uri))
    }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) onPicked(uris)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val uri = newCameraTarget()
                target = uri
                try {
                    camera.launch(uri)
                } catch (_: android.content.ActivityNotFoundException) {
                    onNoCamera()
                }
            },
        ) {
            Icon(Icons.Filled.PhotoCamera, null, Modifier.padding(end = 8.dp).size(18.dp))
            Text(stringResource(R.string.take_photo))
        }
        OutlinedButton(
            onClick = {
                val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                if (multiple) many.launch(request) else one.launch(request)
            },
        ) {
            Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.padding(end = 8.dp).size(18.dp))
            Text(stringResource(R.string.choose_photo))
        }
    }
}

@Composable
fun PhotoThumbnail(file: File, description: String, onRemove: (() -> Unit)?, modifier: Modifier = Modifier) {
    var full by rememberSaveable { mutableStateOf(false) }
    Box(modifier.size(96.dp)) {
        Surface(shape = androidx.compose.material3.MaterialTheme.shapes.small) {
            AsyncImage(
                file, description,
                Modifier.fillMaxSize().clickable { full = true },
                contentScale = ContentScale.Crop,
            )
        }
        if (onRemove != null) {
            FilledTonalIconButton(onRemove, Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Filled.Close, stringResource(R.string.remove_photo))
            }
        }
    }
    if (full) {
        Dialog({ full = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(color = Color.Black) {
                AsyncImage(
                    file, description,
                    Modifier.fillMaxSize().clickable(onClickLabel = stringResource(R.string.close)) { full = false },
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}
