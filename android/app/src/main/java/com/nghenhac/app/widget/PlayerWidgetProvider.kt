package com.nghenhac.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

/** Hệ thống gọi khi widget được thêm ra màn hình chính, đổi cỡ hoặc cần vẽ lại. */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) =
        PlayerWidget.draw(context, manager, appWidgetIds)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        PlayerWidget.draw(context, manager, intArrayOf(appWidgetId))
}
