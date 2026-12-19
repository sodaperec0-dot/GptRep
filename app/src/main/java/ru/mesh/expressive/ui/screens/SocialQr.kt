package ru.mesh.expressive.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.mesh.expressive.shared.ReMeshCredential
import java.io.File

private val friendQr = Regex("remesh:friend:([0-9a-f]{12})")

internal object AccountTransferQrCodec {
    private const val PREFIX = "remesh:key:"

    fun encode(invite: String): String {
        val token = ReMeshCredential.parse(invite)
            ?: throw IllegalArgumentException("Некорректный ключ ReMesh ID")
        return "$PREFIX$token"
    }

    fun decodeToInvite(raw: String): String? {
        val cleaned = raw.trim().removePrefix(PREFIX)
        val token = ReMeshCredential.parse(cleaned) ?: return null
        return ReMeshCredential.invite(token)
    }
}

@Composable
internal fun SocialQr(id: String) {
    val code = remember(id) { QRCodeWriter().encode("remesh:friend:$id", BarcodeFormat.QR_CODE, 1, 1) }
    QrMatrixCanvas(code, "QR-код профиля ReMesh", 208)
}

@Composable
internal fun AccountTransferQr(invite: String) {
    val payload = remember(invite) { AccountTransferQrCodec.encode(invite) }
    val code = remember(payload) { QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 1, 1) }
    QrMatrixCanvas(code, "QR-код переноса аккаунта ReMesh Social", 224)
}

@Composable
private fun QrMatrixCanvas(code: com.google.zxing.common.BitMatrix, label: String, sizeDp: Int) {
    Canvas(Modifier.size(sizeDp.dp).semantics { contentDescription = label }) {
        drawRect(Color.White)
        val pad = size.width * 0.06f
        val inner = size.width - pad * 2f
        val cell = kotlin.math.floor(inner / code.width)
        val offset = (size.width - code.width * cell) / 2f
        for (y in 0 until code.height) for (x in 0 until code.width) {
            if (code[x, y]) drawRect(Color.Black, Offset(offset + x * cell, offset + y * cell), Size(cell, cell))
        }
    }
}

internal fun createQrCaptureUri(context: Context): Uri {
    val file = File(context.cacheDir, "qr_capture.jpg")
    if (file.exists()) file.delete()
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun decodeQrTextFromBitmap(image: Bitmap): String? {
    val pixels = IntArray(image.width * image.height)
    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    val source = RGBLuminanceSource(image.width, image.height, pixels)
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    return runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text }.getOrNull()
}

private suspend fun decodeQrTextFromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Не удалось открыть изображение" }
    val options = BitmapFactory.Options()
    val dimension = maxOf(bounds.outWidth, bounds.outHeight)
    while (dimension / options.inSampleSize.coerceAtLeast(1) > 2048) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val image = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: error("Не удалось открыть QR-код")
    try {
        decodeQrTextFromBitmap(image).orEmpty()
    } finally {
        image.recycle()
    }
}

internal suspend fun readSocialQr(context: Context, uri: Uri): String {
    val value = decodeQrTextFromUri(context, uri)
    return friendQr.matchEntire(value)?.groupValues?.get(1)
        ?: error("На изображении нет QR-кода профиля ReMesh")
}

internal suspend fun readAccountTransferQr(context: Context, uri: Uri): String {
    val value = decodeQrTextFromUri(context, uri)
    return AccountTransferQrCodec.decodeToInvite(value)
        ?: error("На изображении нет QR-кода входа ReMesh Social")
}
