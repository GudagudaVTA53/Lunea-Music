package com.nghenhac.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.AppearanceSettings
import com.nghenhac.app.R
import com.nghenhac.app.ui.theme.FemmeSlot
import com.nghenhac.app.ui.theme.WidgetFrames
import com.nghenhac.app.ui.theme.femmeAnimationsFor
import com.nghenhac.app.ui.theme.widgetDance
import com.nghenhac.app.ui.theme.widgetFrames
import com.nghenhac.app.ui.MainActivity
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.createBitmap

/** Vẽ widget trình phát và gắn hành động cho các nút. */
object PlayerWidget {

    /** Cập nhật mọi widget đang đặt trên màn hình chính. */
    fun update(context: Context, state: WidgetState, artwork: Bitmap?) {
        state.save(context)
        // Đổi kiểu giao diện cũng gọi vào đây mà không kèm ảnh: cùng bài thì dùng lại ảnh đang có.
        val song = state.title to state.artist
        if (artwork != null || lastArtwork?.first != song) lastArtwork = artwork?.let { song to it }
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
        draw(context, manager, ids, state)
    }

    /** Vẽ lại các widget [ids], mỗi cái theo cỡ của nó. */
    fun draw(context: Context, manager: AppWidgetManager, ids: IntArray, state: WidgetState = WidgetState.load(context)) {
        val artwork = lastArtwork?.takeIf { it.first == state.title to state.artist }?.second
        // Các widget cùng cỡ dùng chung một bản vẽ.
        ids.groupBy { WidgetSize.of(manager.getAppWidgetOptions(it)) }.forEach { (size, same) ->
            manager.updateAppWidget(same.toIntArray(), buildViews(context, state, artwork, size))
        }
    }

    /** Bài đang hiện và ảnh bìa của nó. */
    private var lastArtwork: Pair<Pair<String, String>, Bitmap>? = null

    private fun buildViews(context: Context, state: WidgetState, artwork: Bitmap?, size: WidgetSize): RemoteViews {
        val appearance = AppearanceSettings(context)
        val femme = appearance.style == AppStyle.FEMME
        val views = RemoteViews(
            context.packageName,
            when (size.shape) {
                WidgetSize.Shape.ROW -> if (femme) R.layout.widget_player_femme else R.layout.widget_player
                WidgetSize.Shape.SQUARE -> if (femme) R.layout.widget_player_femme_small else R.layout.widget_player_small
                WidgetSize.Shape.LARGE -> if (femme) R.layout.widget_player_femme_large else R.layout.widget_player_large
            },
        )
        val openApp = openAppIntent(context)

        if (state.hasMedia) {
            views.setTextViewText(R.id.widget_title, state.title)
            views.setTextViewText(R.id.widget_artist, state.artist)
        } else {
            views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_idle_title))
            views.setTextViewText(R.id.widget_artist, context.getString(R.string.widget_idle_subtitle))
        }

        if (femme) showFemme(context, views, state, appearance)
        // Hàng ngang kiểu Femme không có chỗ cho ảnh bìa.
        if (!femme || size.shape != WidgetSize.Shape.ROW) {
            when {
                artwork == null -> views.setImageViewResource(
                    R.id.widget_artwork,
                    if (femme) R.drawable.widget_game_cover_none else R.drawable.ic_widget_cover,
                )
                femme -> views.setImageViewBitmap(R.id.widget_artwork, artwork)
                else -> views.setImageViewBitmap(R.id.widget_artwork, rounded(artwork))
            }
        }

        val play = when {
            femme -> if (state.isPlaying) R.drawable.ic_widget_game_pause else R.drawable.ic_widget_game_play
            else -> if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        }
        views.setImageViewResource(R.id.widget_play, play)

        // Widget bị kéo quá nhỏ thì bỏ bớt, giữ lại nút phát.
        val sides = if (size.hasSideButtons) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.widget_previous, sides)
        views.setViewVisibility(R.id.widget_next, sides)
        views.setViewVisibility(R.id.widget_title, if (size.hasText) View.VISIBLE else View.INVISIBLE)
        views.setViewVisibility(R.id.widget_artist, if (size.hasArtist) View.VISIBLE else View.GONE)

        views.setOnClickPendingIntent(R.id.widget_root, openApp)
        if (state.hasMedia) {
            views.setOnClickPendingIntent(R.id.widget_play, actionIntent(context, WidgetActionReceiver.ACTION_PLAY_PAUSE))
            views.setOnClickPendingIntent(R.id.widget_next, actionIntent(context, WidgetActionReceiver.ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.widget_previous, actionIntent(context, WidgetActionReceiver.ACTION_PREVIOUS))
        } else {
            // Chưa có bài nào trong hàng chờ: nút nào cũng mở app để chọn bài.
            views.setOnClickPendingIntent(R.id.widget_play, openApp)
            views.setOnClickPendingIntent(R.id.widget_next, openApp)
            views.setOnClickPendingIntent(R.id.widget_previous, openApp)
        }
        return views
    }

    /** Đặt các khung của hoạt cảnh đã gán cho trạng thái hiện tại. Tắt hiệu ứng thì chỉ để khung đầu. */
    private fun showFemme(context: Context, views: RemoteViews, state: WidgetState, appearance: AppearanceSettings) {
        val slot = when {
            !state.hasMedia -> FemmeSlot.IDLE
            state.isPlaying -> FemmeSlot.PLAYING
            else -> FemmeSlot.PAUSED
        }
        views.removeAllViews(R.id.widget_femme)
        val assigned = femmeAnimationsFor(slot, appearance.femmeAnimations)
        if (assigned.isEmpty()) return
        // Cùng bài, cùng trạng thái thì giữ nguyên, vì widget được vẽ lại nhiều lần cho một bài.
        val key = listOf(slot, state.title, state.artist, appearance.effectsEnabled, assigned)
        val (frames, interval) = shown?.takeIf { it.first == key }?.second ?: when {
            !appearance.effectsEnabled -> widgetFrames(assigned.first(), context.resources, 1)
            slot == FemmeSlot.PLAYING -> widgetDance(assigned, context.resources, MAX_FRAMES)
            else -> widgetFrames(assigned.random(), context.resources, MAX_FRAMES)
        }.also { shown = key to it }
        views.setInt(R.id.widget_femme, "setFlipInterval", interval)
        frames.forEach { frame ->
            val image = RemoteViews(context.packageName, R.layout.widget_femme_frame)
            image.setImageViewResource(R.id.widget_femme_image, frame)
            views.addView(R.id.widget_femme, image)
        }
    }

    /** Ảnh bìa vuông bo góc cho kiểu Tối giản. */
    private fun rounded(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        val output = createBitmap(side, side)
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply { setTranslate((side - source.width) / 2f, (side - source.height) / 2f) })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        Canvas(output).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), side * 0.1f, side * 0.1f, paint)
        return output
    }

    /** Hoạt cảnh đang hiện trên widget và lý do chọn nó. */
    private var shown: Pair<List<Any>, WidgetFrames>? = null

    /** Màn hình chính phải giữ mọi khung trong bộ nhớ nên hoạt cảnh dài được rút bớt khung. */
    private const val MAX_FRAMES = 36

    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun actionIntent(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, WidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
