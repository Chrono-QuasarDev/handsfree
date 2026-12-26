package com.handsfree.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.handsfree.MainActivity
import com.handsfree.R

/**
 * Zero-bloat home-screen quick-launch widget giving 1-tap access to
 * Telecel Flexi Data pre-flight, silent *124# airtime balance, and MTN data balance.
 */
class HandsfreeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (widgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_handsfree).apply {
                setOnClickPendingIntent(
                    R.id.widget_btn_flexi,
                    buildActionIntent(context, WidgetAction.OPEN_TELECEL_FLEXI, requestCode = 101),
                )
                setOnClickPendingIntent(
                    R.id.widget_btn_balance,
                    buildActionIntent(context, WidgetAction.CHECK_AIRTIME_BALANCE, requestCode = 102),
                )
                setOnClickPendingIntent(
                    R.id.widget_btn_mtn_data,
                    buildActionIntent(context, WidgetAction.OPEN_MTN_DATA_BALANCE, requestCode = 103),
                )
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun buildActionIntent(
        context: Context,
        action: WidgetAction,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WidgetActionRouter.EXTRA_WIDGET_ACTION, action.rawValue)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
