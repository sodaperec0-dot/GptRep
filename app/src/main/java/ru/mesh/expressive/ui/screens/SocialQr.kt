package ru.mesh.expressive.ui.screens

import android.content.Context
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
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.BarcodeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val friendQr = Regex("remesh:friend:([0-9a-f]{12})")

@Composable
internal fun SocialQr(id: String) {
    val code = remember(id) { QRCodeWriter().encode("remesh:friend:$id", BarcodeFormat.QR_CODE, 1, 1) }
    Canvas(Modifier.size(208.dp).semantics { contentDescription = "QR-код профиля ReMesh" }) {
        drawRect(Color.White)
        val cell = kotlin.math.floor(size.width / code.width)
        val offset = (size.width - code.width * cell) / 2f
        for (y in 0 until code.height) for (x in 0 until code.width) {
            if (code[x, y]) drawRect(Color.Black, Offset(offset + x * cell, offset + y * cell), Size(cell, cell))
        }
    }
}

internal suspend fun readSocialQr(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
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
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val source = RGBLuminanceSource(image.width, image.height, pixels)
        val value = runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text }
            .getOrNull().orEmpty()
        friendQr.matchEntire(value)?.groupValues?.get(1) ?: error("На изображении нет QR-кода профиля ReMesh")
    } finally {
        image.recycle()
    }
}
