package com.pgrecap.app.data.style

import kotlinx.serialization.Serializable

/**
 * The aspect ratios the specification lists.
 *
 * 2:2 and 4:4 reduce to the same 1:1 shape, so they are kept as separate
 * presets with their own pixel sizes rather than pretending the shape differs.
 */
@Serializable
enum class AspectPreset(
    val label: String,
    val widthRatio: Int,
    val heightRatio: Int,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val note: String
) {
    LANDSCAPE("16:9", 16, 9, 1920, 1080, "YouTube landscape"),
    PORTRAIT("9:16", 9, 16, 1080, 1920, "TikTok, Shorts, Reels"),
    SQUARE("1:1", 1, 1, 1080, 1080, "Square"),
    SQUARE_2("2:2", 1, 1, 1440, 1440, "Square, larger frame"),
    SQUARE_4("4:4", 1, 1, 2160, 2160, "Square, largest frame"),
    CUSTOM("Custom", 0, 0, 1080, 1080, "Your own width and height");

    /** Width divided by height. For CUSTOM the caller supplies the pixel size. */
    fun ratio(customWidth: Int = defaultWidth, customHeight: Int = defaultHeight): Float =
        if (this == CUSTOM) {
            if (customHeight <= 0) 1f else customWidth.toFloat() / customHeight
        } else {
            widthRatio.toFloat() / heightRatio
        }
}

/** Whether the video is letterboxed inside the frame or cropped to fill it. */
@Serializable
enum class FillMode { FIT, FILL }

@Serializable
data class FrameStyle(
    val preset: AspectPreset = AspectPreset.LANDSCAPE,
    val customWidth: Int = 1080,
    val customHeight: Int = 1080,
    val fillMode: FillMode = FillMode.FIT,
    /** 1.0 is untouched; the editor allows 0.5x to 3x. */
    val zoom: Float = 1f,
    /** How far the video is nudged inside the frame, as a fraction of the frame. */
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    /** ARGB. Shown wherever the video does not cover the frame. */
    val backgroundColor: Long = 0xFF000000,
    /** Fills the empty area with a blurred copy of the video instead of a flat colour. */
    val blurredBackground: Boolean = false
) {
    val aspect: Float get() = preset.ratio(customWidth, customHeight)

    val outputWidth: Int
        get() = if (preset == AspectPreset.CUSTOM) customWidth else preset.defaultWidth

    val outputHeight: Int
        get() = if (preset == AspectPreset.CUSTOM) customHeight else preset.defaultHeight
}

@Serializable
enum class SubtitleFontFamily { SANS, SERIF, MONOSPACE }

@Serializable
data class SubtitleStyle(
    val fontSizeSp: Float = 18f,
    val fontFamily: SubtitleFontFamily = SubtitleFontFamily.SANS,
    val bold: Boolean = true,
    val textColor: Long = 0xFFFFFFFF,
    /** Fully transparent (alpha 0) means no box behind the text. */
    val backgroundColor: Long = 0x99000000,
    val outlineColor: Long = 0xFF000000,
    /** 0 turns the outline off. */
    val outlineWidth: Float = 2f,
    val shadow: Boolean = true,
    /** Distance from the bottom of the frame, as a percentage of its height. */
    val bottomMarginPercent: Float = 8f,
    /** Side padding, as a percentage of the frame width. */
    val sideMarginPercent: Float = 6f
)

@Serializable
data class ProjectStyle(
    val frame: FrameStyle = FrameStyle(),
    val subtitle: SubtitleStyle = SubtitleStyle()
)
