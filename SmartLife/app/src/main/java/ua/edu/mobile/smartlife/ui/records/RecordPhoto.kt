package ua.edu.mobile.smartlife.ui.records

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Фото запису зберігається у файлі з номером запису, тому базу даних змінювати не треба. */
fun recordPhotoFile(context: Context, recordId: Long): File =
    File(context.filesDir, "record_photos/$recordId.jpg")

/** Копіює вибране або зняте фото у файл запису. */
private fun savePhoto(context: Context, source: Uri, target: File) {
    target.parentFile?.mkdirs()
    context.contentResolver.openInputStream(source)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    }
}

/** Зменшена копія фото, щоб не витрачати пам'ять. */
private fun loadThumbnail(file: File): Bitmap? {
    if (!file.exists()) return null
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.setTargetSampleSize(4)
        }
    } else {
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
    }
}

@Composable
fun RecordPhoto(recordId: Long) {
    val context = LocalContext.current
    val photo = recordPhotoFile(context, recordId)
    // Тимчасовий файл, у який камера запише знімок
    val temp = File(context.cacheDir, "images/record_$recordId.jpg")
    val tempUri = {
        temp.parentFile?.mkdirs()
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", temp)
    }
    // Збільшуємо число, щоб перечитати мініатюру після нового фото
    var version by remember { mutableIntStateOf(0) }
    val thumbnail by produceState<Bitmap?>(null, recordId, version) {
        value = withContext(Dispatchers.IO) { runCatching { loadThumbnail(photo) }.getOrNull() }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            savePhoto(context, tempUri(), photo)
            version++
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) camera.launch(tempUri())
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            savePhoto(context, uri, photo)
            version++
        }
    }

    thumbnail?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "Фото запису",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(160.dp)
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Камера") }
        OutlinedButton(onClick = {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("Галерея") }
    }
}
