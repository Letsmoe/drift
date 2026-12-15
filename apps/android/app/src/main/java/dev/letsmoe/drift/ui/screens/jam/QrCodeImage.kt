package dev.letsmoe.drift.ui.screens.jam

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nayuki.qrcodegen.QrCode

private const val QUIET_ZONE_MODULES = 2

/** [text] as a QR code: dark modules on white with a quiet zone, which cameras need to read it. */
@Composable
fun QrCodeImage(text: String, size: Dp, modifier: Modifier = Modifier) {
    val code = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    val darkModules = remember(code) { darkModulesOf(code) }
    Canvas(modifier = modifier.size(size).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
        val cell = this.size.width / (code.size + 2 * QUIET_ZONE_MODULES)
        for ((column, row) in darkModules) {
            drawRect(
                color = Color.Black,
                topLeft = Offset((column + QUIET_ZONE_MODULES) * cell, (row + QUIET_ZONE_MODULES) * cell),
                // A hair wider than a cell, so rounding never leaves seams between modules.
                size = Size(cell + 0.5f, cell + 0.5f),
            )
        }
    }
}

private fun darkModulesOf(code: QrCode): List<Pair<Int, Int>> {
    val modules = mutableListOf<Pair<Int, Int>>()
    for (row in 0 until code.size) {
        for (column in 0 until code.size) {
            if (code.getModule(column, row)) {
                modules.add(Pair(column, row))
            }
        }
    }
    return modules
}
