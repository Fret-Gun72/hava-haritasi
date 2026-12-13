package com.example.havaharitasi.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import com.example.havaharitasi.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class HavaWidgetProvider : AppWidgetProvider() {

    companion object {
        private const val ACTION_YENILE = "com.example.havaharitasi.widget.ACTION_YENILE"
        private const val HARITA_URL = "https://fretgun521-svg.github.io/hava-haritasi/"
        private const val API_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=37.8812&longitude=41.1351&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=Europe%2FIstanbul&forecast_days=1"

        private val executor = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            try {
                varsayilanVeTiklamalariGoster(context, appWidgetManager, appWidgetId)
                veriyiCekVeGuncelle(context, appWidgetManager, appWidgetId)
            } catch (_: Exception) {
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            super.onReceive(context, intent)
            if (intent.action == ACTION_YENILE) {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, HavaWidgetProvider::class.java))
                for (id in ids) {
                    varsayilanVeTiklamalariGoster(context, mgr, id)
                    veriyiCekVeGuncelle(context, mgr, id)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun varsayilanVeTiklamalariGoster(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_hava)
        views.setTextViewText(R.id.tv_konum, "Petrolkent Mahallesi")
        views.setTextViewText(R.id.tv_alt_konum, "📍 Semt · Batman Merkez")
        views.setTextViewText(R.id.tv_sicaklik, "4°")
        views.setTextViewText(R.id.tv_durum, "Sisli")
        views.setTextViewText(R.id.tv_detay, "En düşük 3° · En yüksek 8°")
        views.setTextViewText(R.id.tv_ikon, "☁️")

        val haritaIntent = Intent(Intent.ACTION_VIEW, Uri.parse(HARITA_URL))
        val haritaPending = PendingIntent.getActivity(
            context,
            appWidgetId,
            haritaIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, haritaPending)

        val yenileIntent = Intent(context, HavaWidgetProvider::class.java).apply {
            action = ACTION_YENILE
        }
        val yenilePending = PendingIntent.getBroadcast(
            context,
            appWidgetId + 1000,
            yenileIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_yenile, yenilePending)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun veriyiCekVeGuncelle(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        executor.execute {
            var sicaklikMetni = "4°"
            var durumMetni = "Sisli"
            var ikonMetni = "☁️"
            var detayMetni = "En düşük 3° · En yüksek 8°"

            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                }

                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val current = json.optJSONObject("current")
                    val daily = json.optJSONObject("daily")

                    val temp = current?.optDouble("temperature_2m", Double.NaN) ?: Double.NaN
                    val kod = current?.optInt("weather_code", -1) ?: -1

                    val minArr = daily?.optJSONArray("temperature_2m_min")
                    val maxArr = daily?.optJSONArray("temperature_2m_max")
                    val minTemp = if (minArr != null && minArr.length() > 0) minArr.optDouble(0, Double.NaN) else Double.NaN
                    val maxTemp = if (maxArr != null && maxArr.length() > 0) maxArr.optDouble(0, Double.NaN) else Double.NaN

                    if (!temp.isNaN()) sicaklikMetni = "${temp.toInt()}°"
                    val (durum, ikon) = havaKoduBilgisi(kod)
                    durumMetni = durum
                    ikonMetni = ikon

                    if (!minTemp.isNaN() && !maxTemp.isNaN()) {
                        detayMetni = "En düşük ${minTemp.toInt()}° · En yüksek ${maxTemp.toInt()}°"
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            mainHandler.post {
                try {
                    val views = RemoteViews(context.packageName, R.layout.widget_hava)
                    views.setTextViewText(R.id.tv_sicaklik, sicaklikMetni)
                    views.setTextViewText(R.id.tv_durum, durumMetni)
                    views.setTextViewText(R.id.tv_detay, detayMetni)
                    views.setTextViewText(R.id.tv_ikon, ikonMetni)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun havaKoduBilgisi(code: Int): Pair<String, String> = when (code) {
        0 -> "Açık" to "☀️"
        1, 2 -> "Parçalı Bulutlu" to "⛅"
        3 -> "Kapalı" to "☁️"
        45, 48 -> "Sisli" to "☁️"
        51, 53, 55, 61, 63, 65 -> "Yağmurlu" to "🌧️"
        71, 73, 75, 77 -> "Karlı" to "❄️"
        80, 81, 82 -> "Sağanak" to "🌦️"
        95, 96, 99 -> "Gökgürültülü" to "⛈️"
        else -> "Güncel" to "☁️"
    }
}
