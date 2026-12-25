package com.udav2.mobile.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.SculptBrushMode
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal

@Composable
fun SculptCanvas(
    shadedBitmap: Bitmap,
    brushMode: SculptBrushMode,
    brushRadiusNorm: Float,
    onBrushStroke: (normX: Float, normY: Float, isStrokeStart: Boolean) -> Unit,
    onStrokeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val img = remember(shadedBitmap) { shadedBitmap.asImageBitmap() }
    val aspect = remember(shadedBitmap) {
        (shadedBitmap.width.toFloat() / shadedBitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
    }

    var cursorPos by remember { mutableStateOf<Offset?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurface)
            .border(1.5.dp, UdavOrange.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(aspect, matchHeightConstraintsFirst = maxWidth / maxHeight > aspect)
                .fillMaxSize()
                .pointerInput(brushMode) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        cursorPos = offset
                        onBrushStroke(nx, ny, true)
                        onStrokeFinished()
                    }
                }
                .pointerInput(brushMode) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            cursorPos = offset
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            onBrushStroke(nx, ny, true)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val offset = change.position
                            cursorPos = offset
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            onBrushStroke(nx, ny, false)
                        },
                        onDragEnd = {
                            cursorPos = null
                            onStrokeFinished()
                        },
                        onDragCancel = {
                            cursorPos = null
                            onStrokeFinished()
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dstSize = IntSize(size.width.toInt(), size.height.toInt())
                drawImage(image = img, dstOffset = IntOffset.Zero, dstSize = dstSize)

                cursorPos?.let { pos ->
                    val rPx = brushRadiusNorm * minOf(size.width, size.height)
                    val ringColor = when (brushMode) {
                        SculptBrushMode.RAISE -> UdavTeal
                        SculptBrushMode.LOWER -> UdavOrange
                        SculptBrushMode.SMOOTH -> Color(0xFF60A5FA)
                        SculptBrushMode.FLATTEN -> Color(0xFFFACC15)
                        SculptBrushMode.NONE -> Color.White
                    }
                    drawCircle(
                        color = ringColor.copy(alpha = 0.22f),
                        radius = rPx,
                        center = pos
                    )
                    drawCircle(
                        color = ringColor,
                        radius = rPx,
                        center = pos,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            Text(
                text = "SCULPT MODE • ${brushMode.label.uppercase()} • DRAW WITH FINGER",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(UdavOrange.copy(alpha = 0.85f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
