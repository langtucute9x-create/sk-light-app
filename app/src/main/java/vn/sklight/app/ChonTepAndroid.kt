package vn.sklight.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Trình chọn tệp của Android. */
@Composable
fun ChonTepAndroid(xong: (String, ByteArray?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val m = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ten = try {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else uri.lastPathSegment ?: ""
                } ?: (uri.lastPathSegment ?: "")
            } catch (_: Exception) { uri.lastPathSegment ?: "" }
            xong(ten, try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null })
        }
    }
    return { try { m.launch(arrayOf("*/*")) } catch (_: Exception) { Notice.show(L.tr("Máy không có trình chọn file.")) } }
}
