package com.pgrecap.app.ui.style

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.pgrecap.app.data.style.FillMode
import com.pgrecap.app.data.style.ProjectStyle
import com.pgrecap.app.data.style.SubtitleFontFamily
import androidx.compose.material3.Text as M3Text

fun Long.toComposeColor(): Color = Color(this.toInt())

/** The width and height the video takes inside the frame, before any offset. */
internal fun videoSizeInFrame(
    frameWidth: Float,
    frameHeight: Float,
    videoAspect: Float,
    fillMode: FillMode,
    zoom: Float
): Pair<Float, Float> {
    if (frameWidth <= 0f || frameHeight <= 0f || videoAspect <= 0f) return 0f to 0f
    val widthLed = frameWidth to frameWidth / videoAspect        // as wide as the frame
    val heightLed = frameHeight * videoAspect to frameHeight     // as tall as the frame
    val base = when (fillMode) {
        // FIT keeps the whole video visible, FILL covers the frame and crops.
        FillMode.FIT -> if (widthLed.second <= frameHeight) widthLed else heightLed
        FillMode.FILL -> if (widthLed.second >= frameHeight) widthLed else heightLed
    }
    return base.first * zoom to base.second * zoom
}

/**
 * What the finished frame will look like: the chosen aspect ratio, the video
 * positioned inside it, and a subtitle drawn in the chosen style.
 *
 * Drag with one finger to move the video, pinch with two to zoom.
 */
@Composable
fun StylePreview(
    style: ProjectStyle,
    player: ExoPlayer?,
    videoAspect: Float,
    sampleText: String,
    backdrop: Bitmap?,
    modifier: Modifier = Modifier,
    onPan: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    onZoom: (Float) -> Unit = {}
) {
    val frame = style.frame
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(frame.aspect.coerceIn(0.2f, 5f))
            .clip(RoundedCornerShape(14.dp))
            .background(frame.backgroundColor.toComposeColor())
            .clipToBounds()
            .pointerInput(frame.preset, frame.fillMode) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    if (pan.x != 0f || pan.y != 0f) {
                        onPan(pan.x / size.width, pan.y / size.height)
                    }
                    if (gestureZoom != 1f) onZoom(gestureZoom)
                }
            }
    ) {
        val frameW = maxWidth
        val frameH = maxHeight

        // Blurred backdrop: a tiny still frame stretched back up, which blurs it
        // on every Android version rather than only on Android 12 and newer.
        if (frame.blurredBackground && backdrop != null) {
            Image(
                bitmap = backdrop.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
        }

        val (vw, vh) = videoSizeInFrame(
            frameW.value, frameH.value, videoAspect, frame.fillMode, frame.zoom
        )

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (frame.offsetX * frameW.value).dp, y = (frame.offsetY * frameH.value).dp)
                .size(width = vw.dp.coerceAtLeast(1.dp), height = vh.dp.coerceAtLeast(1.dp))
        ) {
            if (player != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            // The box is already the video's own shape, so fill it.
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFF1E1E2E)))
            }
        }

        SubtitleOverlay(
            style = style,
            text = sampleText,
            frameWidth = frameW,
            frameHeight = frameH,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun SubtitleOverlay(
    style: ProjectStyle,
    text: String,
    frameWidth: Dp,
    frameHeight: Dp,
    modifier: Modifier = Modifier
) {
    val sub = style.subtitle
    val family = when (sub.fontFamily) {
        SubtitleFontFamily.SANS -> FontFamily.SansSerif
        SubtitleFontFamily.SERIF -> FontFamily.Serif
        SubtitleFontFamily.MONOSPACE -> FontFamily.Monospace
    }
    // The preview frame is smaller than the exported video, so scale the type
    // with the frame to keep the proportions honest.
    val scale = (frameWidth.value / 360f).coerceIn(0.5f, 2.5f)
    val size = (sub.fontSizeSp * scale).sp

    val base = TextStyle(
        fontSize = size,
        fontFamily = family,
        fontWeight = if (sub.bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        lineHeight = size * 1.5f,
        shadow = if (sub.shadow) Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 6f) else null
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = (frameWidth.value * sub.sideMarginPercent / 100f).dp,
                end = (frameWidth.value * sub.sideMarginPercent / 100f).dp,
                bottom = (frameHeight.value * sub.bottomMarginPercent / 100f).dp
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(sub.backgroundColor.toComposeColor())
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            if (sub.outlineWidth > 0f) {
                M3Text(
                    text = text,
                    style = base.copy(
                        color = sub.outlineColor.toComposeColor(),
                        drawStyle = Stroke(width = sub.outlineWidth * scale)
                    )
                )
            }
            M3Text(text = text, style = base.copy(color = sub.textColor.toComposeColor()))
        }
    }
}
