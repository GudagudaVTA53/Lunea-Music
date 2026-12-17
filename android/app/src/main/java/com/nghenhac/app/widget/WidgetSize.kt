package com.nghenhac.app.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle

/** Cỡ một widget (dp), quyết định dùng bố cục nào và hiện những gì. */
data class WidgetSize(
    val shape: Shape,
    val hasSideButtons: Boolean,
    val hasText: Boolean,
    val hasArtist: Boolean,
) {
    /** ROW: một hàng (4x1). SQUARE: vuông nhỏ (2x2). LARGE: hai hàng trở lên (4x2). */
    enum class Shape { ROW, SQUARE, LARGE }

    companion object {
        fun of(options: Bundle): WidgetSize {
            // Máy để dọc: bề ngang là mức nhỏ nhất, bề cao là mức lớn nhất. Chưa có số đo thì coi như 4x1.
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 300
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 70
            val shape = when {
                height < 125 -> Shape.ROW
                width < 250 -> Shape.SQUARE
                else -> Shape.LARGE
            }
            return WidgetSize(
                shape = shape,
                hasSideButtons = if (shape == Shape.ROW) width >= 250 else width >= 150,
                hasText = shape != Shape.ROW || width >= 180,
                hasArtist = if (shape == Shape.SQUARE) height >= 165 else height >= 50,
            )
        }
    }
}
