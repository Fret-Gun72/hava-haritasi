package com.example.havaharitasi.widget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import android.widget.Toast
import com.example.havaharitasi.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

data class Sehir(val ad: String, val alt: String, val lat: Double, val lon: Double)

object SehirDeposu {
    private const val PREF = "hava_widget"

    fun oku(context: Context): Sehir {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return Sehir(
            p.getString("ad", "Petrolkent") ?: "Petrolkent",
            p.getString("alt", "Batman") ?: "Batman",
            p.getString("lat", null)?.toDoubleOrNull() ?: 37.8812,
            p.getString("lon", null)?.toDoubleOrNull() ?: 41.1351
        )
    }

    fun yaz(context: Context, s: Sehir) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("ad", s.ad)
            .putString("alt", s.alt)
            .putString("lat", s.lat.toString())
            .putString("lon", s.lon.toString())
            .apply()
    }
}

class MainActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val sonuclar = mutableListOf<Sehir>()
    private val etiketler = mutableListOf<String>()
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var baslik: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()

        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }

        baslik = TextView(this).apply {
            textSize = 18f
            text = "Widget konumu: ${SehirDeposu.oku(this@MainActivity).ad}"
        }

        val kutu = EditText(this).apply {
            hint = "Şehir veya ilçe ara"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }

        val araBtn = Button(this).apply { text = "Ara" }
        val haritaBtn = Button(this).apply { text = "Haritayı aç" }

        val liste = ListView(this)
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, etiketler)
        liste.adapter = adapter

        kok.addView(baslik)
        kok.addView(kutu)
        kok.addView(araBtn)
        kok.addView(
            liste,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        kok.addView(haritaBtn)
        setContentView(kok)

        araBtn.setOnClickListener { ara(kutu.text.toString()) }
        kutu.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                ara(kutu.text.toString()); true
            } else false
        }
        liste.setOnItemClickListener { _, _, pos, _ -> sec(sonuclar[pos]) }
        haritaBtn.setOnClickListener {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://fretgun521-svg.github.io/hava-haritasi/")
                )
            )
        }
    }

    private fun ara(sorgu: String) {
        val q = sorgu.trim()
        if (q.length < 2) return
        executor.execute {
            val bulunan = mutableListOf<Sehir>()
            try {
                val url = "https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=${URLEncoder.encode(q, "UTF-8")}&count=10&language=tr&format=json"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONObject(body).optJSONArray("results")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val alt = listOf(o.optString("admin1"), o.optString("country"))
                                .filter { it.isNotBlank() }.joinToString(", ")
                            bulunan.add(
                                Sehir(
                                    o.optString("name"), alt,
                                    o.optDouble("latitude"), o.optDouble("longitude")
                                )
                            )
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            runOnUiThread {
                sonuclar.clear(); sonuclar.addAll(bulunan)
                etiketler.clear()
                etiketler.addAll(bulunan.map {
                    if (it.alt.isBlank()) it.ad else "${it.ad} (${it.alt})"
                })
                adapter.notifyDataSetChanged()
                if (bulunan.isEmpty()) {
                    Toast.makeText(this, "Sonuç bulunamadı", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun sec(s: Sehir) {
        SehirDeposu.yaz(this, s)
        baslik.text = "Widget konumu: ${s.ad}"
        val mgr = AppWidgetManager.getInstance(this)
        val ids = mgr.getAppWidgetIds(ComponentName(this, HavaWidgetProvider::class.java))
        sendBroadcast(Intent(this, HavaWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        })
        Toast.makeText(this, "${s.ad} seçildi", Toast.LENGTH_SHORT).show()
        finish()
    }
}

class HavaWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_YENILE = "com.example.havaharitasi.widget.ACTION_YENILE"
        private val executor = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())

        private fun apiUrl(s: Sehir) =
            "https://api.open-meteo.com/v1/forecast?latitude=${s.lat}&longitude=${s.lon}" +
                "&current=temperature_2m,weather_code,is_day&timezone=auto"
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            try {
                ilkGorunum(context, appWidgetManager, id)
                veriyiCekVeGuncelle(context, appWidgetManager, id)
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
                    ilkGorunum(context, mgr, id)
                    veriyiCekVeGuncelle(context, mgr, id)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun zamanEtiketi(): String = try {
        "${SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())} ↻"
    } catch (_: Exception) {
        "↻"
    }

    private fun tiklamalariBagla(context: Context, views: RemoteViews, appWidgetId: Int) {
        val sehirPending = PendingIntent.getActivity(
            context, appWidgetId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, sehirPending)

        val yenilePending = PendingIntent.getBroadcast(
            context, appWidgetId + 1000,
            Intent(context, HavaWidgetProvider::class.java).apply { action = ACTION_YENILE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_yenile, yenilePending)
    }

    private fun ilkGorunum(context: Context, mgr: AppWidgetManager, appWidgetId: Int) {
        val s = SehirDeposu.oku(context)
        val views = RemoteViews(context.packageName, R.layout.widget_hava)
        views.setTextViewText(R.id.tv_ikon, "☁️")
        views.setTextViewText(R.id.tv_sicaklik, "--°")
        views.setTextViewText(R.id.tv_konum, "📍 ${s.ad}")
        views.setTextViewText(R.id.tv_detay, zamanEtiketi())
        views.setTextViewText(R.id.tv_durum, "Yükleniyor")
        views.setTextViewText(R.id.tv_alt_konum, s.alt)
        tiklamalariBagla(context, views, appWidgetId)
        mgr.updateAppWidget(appWidgetId, views)
    }

    private fun veriyiCekVeGuncelle(context: Context, mgr: AppWidgetManager, appWidgetId: Int) {
        val sehir = SehirDeposu.oku(context)
        executor.execute {
            var sicaklik = "--°"
            var durum = "Bağlantı yok"
            var ikon = "☁️"
            var detay = "Güncellenemedi ↻"

            try {
                val conn = (URL(apiUrl(sehir)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val cur = JSONObject(body).optJSONObject("current")
                    val temp = cur?.optDouble("temperature_2m", Double.NaN) ?: Double.NaN
                    val kod = cur?.optInt("weather_code", -1) ?: -1
                    val gunduz = (cur?.optInt("is_day", 1) ?: 1) == 1
                    if (!temp.isNaN()) {
                        sicaklik = "${Math.round(temp)}°"
                        val (d, i) = havaKoduBilgisi(kod, gunduz)
                        durum = d
                        ikon = i
                        detay = zamanEtiketi()
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            mainHandler.post {
                try {
                    val views = RemoteViews(context.packageName, R.layout.widget_hava)
                    views.setTextViewText(R.id.tv_ikon, ikon)
                    views.setTextViewText(R.id.tv_sicaklik, sicaklik)
                    views.setTextViewText(R.id.tv_konum, "📍 ${sehir.ad}")
                    views.setTextViewText(R.id.tv_detay, detay)
                    views.setTextViewText(R.id.tv_durum, durum)
                    views.setTextViewText(R.id.tv_alt_konum, sehir.alt)
                    tiklamalariBagla(context, views, appWidgetId)
                    mgr.updateAppWidget(appWidgetId, views)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun havaKoduBilgisi(code: Int, gunduz: Boolean): Pair<String, String> = when (code) {
        0 -> "Açık" to (if (gunduz) "☀️" else "🌙")
        1, 2 -> "Parçalı Bulutlu" to (if (gunduz) "⛅" else "☁️🌙")
        3 -> "Kapalı" to "☁️"
        45, 48 -> "Sisli" to "🌫️"
        51, 53, 55, 56, 57 -> "Çiseleme" to "🌦️"
        61, 63, 65, 66, 67 -> "Yağmurlu" to "🌧️"
        71, 73, 75, 77, 85, 86 -> "Karlı" to "❄️"
        80, 81, 82 -> "Sağanak" to "🌦️"
        95, 96, 99 -> "Gökgürültülü" to "⛈️"
        else -> "Güncel" to "☁️"
    }
}
