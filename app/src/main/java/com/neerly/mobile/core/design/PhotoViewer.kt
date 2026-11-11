package com.neerly.mobile.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import com.neerly.mobile.BuildConfig
import com.neerly.mobile.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient

/** The app's OkHttp client (bearer token + refresh) for Coil, so private media loads. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaHttpEntryPoint {
    fun okHttp(): OkHttpClient
}

@Composable
fun rememberAuthImageLoader(): ImageLoader {
    val ctx = LocalContext.current.applicationContext
    return remember(ctx) {
        val client = EntryPointAccessors.fromApplication(ctx, MediaHttpEntryPoint::class.java).okHttp()
        ImageLoader.Builder(ctx).okHttpClient(client).crossfade(true).build()
    }
}

/** URL of a stored photo (door/gate photo, documents) on our own media endpoint. */
fun mediaUrl(key: String): String = BuildConfig.API_BASE_URL.trimEnd('/') + "/api/v1/media/" + key.trimStart('/')

/**
 * Full-screen photo (the driver's gate/door photo from the timeline or the DeliveryFailed
 * card): pinch to zoom, drag when zoomed, double-tap-free close button, black backdrop.
 */
@Composable
fun MediaPhotoViewer(photoKey: String, onClose: () -> Unit) {
    val loader = rememberAuthImageLoader()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            SubcomposeAsyncImage(
                model = mediaUrl(photoKey), imageLoader = loader,
                contentDescription = stringResource(R.string.core_photo_viewer_desc),
                contentScale = ContentScale.Fit,
                loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) } },
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.core_photo_viewer_failed), color = Color.White, fontSize = 16.sp) } },
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp).size(48.dp)
                .background(Color.Black.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape)) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.core_photo_viewer_close), tint = Color.White)
            }
        }
    }
}
