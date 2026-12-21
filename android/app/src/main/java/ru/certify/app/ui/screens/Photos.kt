package ru.certify.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.certify.app.ui.AppState
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.T
import ru.certify.app.ui.userMessage
import androidx.compose.material3.Text
import java.io.ByteArrayOutputStream

class PhotoState(private val state: AppState, private val purpose: String, private val scope: CoroutineScope, private val context: Context) {
    val keys = mutableStateListOf<String>()
    val previews = mutableStateListOf<ImageBitmap>()
    var uploading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    lateinit var launch: () -> Unit

    fun clear() {
        keys.clear()
        previews.clear()
    }

    fun upload(uri: Uri) {
        scope.launch {
            uploading = true
            error = null
            try {
                val bitmap = withContext(Dispatchers.IO) { decode(context, uri) } ?: throw IllegalStateException("Не удалось прочитать изображение")
                val bytes = withContext(Dispatchers.IO) {
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                }
                val key = state.api.upload(purpose, "image/jpeg", bytes)
                keys.add(key)
                previews.add(bitmap.asImageBitmap())
            } catch (e: Exception) {
                error = e.userMessage()
            } finally {
                uploading = false
            }
        }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}

@Composable
fun rememberPhotoPicker(state: AppState, purpose: String): PhotoState {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val photos = remember { PhotoState(state, purpose, scope, context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) photos.upload(uri) }
    photos.launch = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    return photos
}

@Composable
fun PhotoAttachments(photos: PhotoState, label: String = "Прикрепить фото") {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (photos.previews.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.previews.forEach {
                    Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)))
                }
            }
        }
        if (photos.uploading) Text("Загружаем фото…", style = T.Secondary)
        ErrorText(photos.error)
        SecondaryButton(label, onClick = { photos.launch() }, enabled = !photos.uploading)
    }
}
