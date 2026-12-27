package com.nanu.chat.signalpoc.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Renders a QR code for [payload] as crisp Compose rectangles (no Bitmap). */
@Composable
fun QrCodeCanvas(payload: String, modifier: Modifier = Modifier) {
    val matrix = remember(payload) {
        runCatching { QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0) }.getOrNull()
    }
    if (matrix == null) {
        Box(modifier.background(Color.White))
        return
    }
    Canvas(modifier.background(Color.White).padding(12.dp)) {
        val count = matrix.width
        if (count <= 0) return@Canvas
        val cell = size.width / count
        for (y in 0 until count) {
            for (x in 0 until count) {
                if (matrix.get(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cell, y * cell),
                        size = Size(cell + 0.5f, cell + 0.5f)
                    )
                }
            }
        }
    }
}
