package com.example.kryptowidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

class KryptoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidgetData(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            prefs.remove("coin_id_$id")
            prefs.remove("coin_name_$id")
            prefs.remove("coin_symbol_$id")
        }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "ACTION_REFRESH_WIDGET") {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KryptoWidgetProvider::class.java))
            onUpdate(context, manager, ids)
        }
    }

    companion object {
        fun updateWidgetData(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE)
            // Jeder Widget-Instanz ihre eigene ID zuordnen
            val coinId = prefs.getString("coin_id_$appWidgetId", "bitcoin") ?: "bitcoin"

            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            // Tippen auf das Widget aktualisiert die Kurse
            val refreshIntent = Intent(context, KryptoWidgetProvider::class.java).apply {
                action = "ACTION_REFRESH_WIDGET"
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, appWidgetId, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val encodedId = URLEncoder.encode(coinId, "UTF-8")
                    val apiUrl = "https://coingecko.com"
                    val jsonStr = URL(apiUrl).readText()
                    val json = JSONObject(jsonStr)

                    val price = json.getJSONObject("market_data")
                        .getJSONObject("current_price")
                        .getDouble("eur")
                    val imageUrl = json.getJSONObject("image").getString("large")

                    views.setTextViewText(R.id.widget_price, formatCompactPrice(price))

                    val imgStream = URL(imageUrl).openStream()
                    val rawBitmap = BitmapFactory.decodeStream(imgStream)
                    if (rawBitmap != null) {
                        views.setImageViewBitmap(R.id.widget_coin_icon, getCircularBitmap(rawBitmap))
                    }

                    appWidgetManager.updateAppWidget(appWidgetId, views)
                } catch (e: Exception) {
                    views.setTextViewText(R.id.widget_price, "Fehler")
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            }
        }

        // Schneidet jedes Coin-Bild sauber kreisrund zu
        private fun getCircularBitmap(bitmap: Bitmap): Bitmap {
            val size = minOf(bitmap.width, bitmap.height)
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = Rect(0, 0, size, size)

            canvas.drawARGB(0, 0, 0, 0)
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(bitmap, rect, rect, paint)
            return output
        }

        // Kompakte Preisdarstellung, damit der Wert gut auf das 1x1-Icon passt
        private fun formatCompactPrice(price: Double): String {
            val nf = NumberFormat.getCurrencyInstance(Locale.GERMANY)
            return when {
                price >= 10000 -> {
                    nf.maximumFractionDigits = 0
                    nf.format(price)
                }
                price >= 100 -> {
                    nf.maximumFractionDigits = 1
                    nf.format(price)
                }
                price >= 1 -> {
                    nf.minimumFractionDigits = 2
                    nf.maximumFractionDigits = 2
                    nf.format(price)
                }
                price >= 0.001 -> {
                    nf.minimumFractionDigits = 3
                    nf.maximumFractionDigits = 4
                    nf.format(price)
                }
                else -> String.format(Locale.GERMANY, "%.6f €", price)
            }
        }
    }
}

