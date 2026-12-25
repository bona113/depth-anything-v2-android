package com.udav2.mobile.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.DepthViewMode
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.UdavOrange

@Composable
fun DepthComparisonSlider(
    originalBitmap: Bitmap,
    depthBitmap: Bitmap?,
    grayscaleBitmap: Bitmap?,
    viewMode: DepthViewMode,
    colormapName: String,
    modifier: Modifier = Modifier
) {
    var sliderFraction by remember { mutableFloatStateOf(0.5f) }

    val origImage = remember(originalBitmap) { originalBitmap.asImageBitmap() }
    val depthImage = remember(depthBitmap) { depthBitmap?.asImageBitmap() }
    val grayImage = remember(grayscaleBitmap) { grayscaleBitmap?.asImageBitmap() }

    val aspect = remember(originalBitmap) {
        (originalBitmap.width.toFloat() / originalBitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(aspect, matchHeightConstraintsFirst = maxWidth / maxHeight > aspect)
                .fillMaxSize()
                .pointerInput(viewMode) {
                    if (viewMode == DepthViewMode.SLIDER) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val x = change.position.x.coerceIn(0f, size.width.toFloat())
                            sliderFraction = (x / size.width.toFloat()).coerceIn(0.02f, 0.98f)
                        }
                    }
                }
                .pointerInput(viewMode) {
                    if (viewMode == DepthViewMode.SLIDER) {
                        detectTapGestures { offset ->
                            sliderFraction = (offset.x / size.width.toFloat()).coerceIn(0.02f, 0.98f)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dstSize = IntSize(size.width.toInt(), size.height.toInt())

                when (viewMode) {
                    DepthViewMode.ORIGINAL -> {
                        drawImage(image = origImage, dstOffset = IntOffset.Zero, dstSize = dstSize)
                    }

                    DepthViewMode.DEPTH -> {
                        val img = depthImage ?: origImage
                        drawImage(image = img, dstOffset = IntOffset.Zero, dstSize = dstSize)
                    }

                    DepthViewMode.GRAYSCALE -> {
                        val img = grayImage ?: depthImage ?: origImage
                        drawImage(image = img, dstOffset = IntOffset.Zero, dstSize = dstSize)
                    }

                    DepthViewMode.SLIDER -> {
                        val rightImg = depthImage ?: origImage
                        val splitX = size.width * sliderFraction

                        // Draw depth on full canvas, then original clipped to left of splitX
                        drawImage(image = rightImg, dstOffset = IntOffset.Zero, dstSize = dstSize)
                        clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                            drawImage(image = origImage, dstOffset = IntOffset.Zero, dstSize = dstSize)
                        }

                        if (depthImage != null) {
                            // Vertical divider line with shadow
                            drawLine(
                                color = Color.Black.copy(alpha = 0.55f),
                                start = Offset(splitX, 0f),
                                end = Offset(splitX, size.height),
                                strokeWidth = 5.dp.toPx()
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(splitX, 0f),
                                end = Offset(splitX, size.height),
                                strokeWidth = 2.dp.toPx()
                            )

                            // Circular drag handle at vertical center
                            val cy = size.height / 2f
                            val radius = 18.dp.toPx()
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.45f),
                                radius = radius + 2.dp.toPx(),
                                center = Offset(splitX, cy)
                            )
                            drawCircle(
                                color = UdavOrange,
                                radius = radius,
                                center = Offset(splitX, cy)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = radius,
                                center = Offset(splitX, cy),
                                style = Stroke(width = 2.dp.toPx())
                            )

                            // Left & right chevrons inside handle
                            val chevOffset = 5.dp.toPx()
                            val chevSize = 4.5.dp.toPx()
                            val leftPath = Path().apply {
                                moveTo(splitX - chevOffset + 1.dp.toPx(), cy - chevSize)
                                lineTo(splitX - chevOffset - chevSize + 1.dp.toPx(), cy)
                                lineTo(splitX - chevOffset + 1.dp.toPx(), cy + chevSize)
                            }
                            val rightPath = Path().apply {
                                moveTo(splitX + chevOffset - 1.dp.toPx(), cy - chevSize)
                                lineTo(splitX + chevOffset + chevSize - 1.dp.toPx(), cy)
                                lineTo(splitX + chevOffset - 1.dp.toPx(), cy + chevSize)
                            }
                            drawPath(leftPath, Color.White, style = Stroke(width = 2.dp.toPx()))
                            drawPath(rightPath, Color.White, style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                }
            }

            // Corner badges
            if (viewMode == DepthViewMode.SLIDER && depthBitmap != null) {
                OverlayPill(
                    text = "ORIGINAL",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )
                OverlayPill(
                    text = colormapName,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                )
            } else {
                val badge = when (viewMode) {
                    DepthViewMode.ORIGINAL -> "ORIGINAL"
                    DepthViewMode.GRAYSCALE -> "8-BIT GRAYSCALE"
                    DepthViewMode.DEPTH -> colormapName
                    DepthViewMode.SLIDER -> "ORIGINAL"
                }
                OverlayPill(
                    text = badge,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlayPill(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
