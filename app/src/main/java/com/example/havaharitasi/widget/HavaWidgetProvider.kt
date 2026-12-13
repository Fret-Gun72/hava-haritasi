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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class HavaWidgetProvider : AppWidgetProvider() {

    companion object {
        private const val ACTION_YENILE = "com.example.havaharitasi.widget.ACTION_YENILE"
        private const val HARITA_URL = "https://fretgun521-svg.github.io/hava-haritasi/"
        private const val API_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=37.8812&longitude=41.1351&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=Europe%2FIstanbul"

        private val executor = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            tiklamalariBagla(context, appWidgetManager, appWidgetId)
            veriyiCekVeGuncelle(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_YENILE) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HavaWidgetProvider::class.java))
            for (id in ids) {
                tiklamalariBagla(context, mgr, id)
                veriyiCekVeGuncelle(context, mgr, id)
            }
        }
    }

    private fun tiklamalariBagla(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_hava)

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
            var sicaklikMetni = "--°"
            var durumMetni = "Bağlantı yok"
            var detayMetni = "Nem --% · Rüzgar -- km/s"

            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                }

                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val current = JSONObject(body).getJSONObject("current")

                    val temp = current.optDouble("temperature_2m", Double.NaN)
                    val nem = current.optInt("relative_humidity_2m", -1)
                    val ruzgar = current.optDouble("wind_speed_10m", Double.NaN)
                    val kod = current.optInt("weather_code", -1)

                    if (!temp.isNaN()) sicaklikMetni = "${temp.toInt()}°"
                    durumMetni = havaKoduMetni(kod)
                    val nemStr = if (nem >= 0) "$nem%" else "--%"
                    val ruzgarStr = if (!ruzgar.isNaN()) "${ruzgar.toInt()} km/s" else "-- km/s"
                    detayMetni = "Nem $nemStr · Rüzgar $ruzgarStr"
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            val saat = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            mainHandler.post {
                val views = RemoteViews(context.packageName, R.layout.widget_hava)
                views.setTextViewText(R.id.tv_sicaklik, sicaklikMetni)
                views.setTextViewText(R.id.tv_durum, durumMetni)
                views.setTextViewText(R.id.tv_detay, detayMetni)
                views.setTextViewText(R.id.tv_saat, "Güncelleme: $saat")
                tiklamalariBagla(context, appWidgetManager, appWidgetId)
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }

    private fun havaKoduMetni(code: Int): String = when (code) {
        0 -> "Açık"
        1, 2 -> "Parçalı Bulutlu"
        3 -> "Kapalı"
        45, 48 -> "Sisli"
        51, 53, 55, 61, 63, 65 -> "Yağmurlu"
        71, 73, 75, 77 -> "Karlı"
        80, 81, 82 -> "Sağanak"
        95, 96, 99 -> "Gökgürültülü"
        else -> "Güncel"
    }
}
