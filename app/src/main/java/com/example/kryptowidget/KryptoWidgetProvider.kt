package com.example.kryptowidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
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
            val coinId = prefs.getString("coin_id", "bitcoin") ?: "bitcoin"
            val coinSymbol = prefs.getString("coin_symbol", "BTC") ?: "BTC"
            val coinName = prefs.getString("coin_name", "Bitcoin") ?: "Bitcoin"

            val views = RemoteViews(context.packageName, R.layout.widget_layout)
            views.setTextViewText(R.id.widget_ticker, coinSymbol.uppercase())
            views.setTextViewText(R.id.widget_name, coinName)

            // Tippen auf das Widget aktualisiert den Kurs sofort
            val refreshIntent = Intent(context, KryptoWidgetProvider::class.java).apply {
                action = "ACTION_REFRESH_WIDGET"
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, refreshIntent,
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

                    val formattedPrice = formatPrice(price)
                    views.setTextViewText(R.id.widget_price, formattedPrice)

                    val imgStream = URL(imageUrl).openStream()
                    val bitmap = BitmapFactory.decodeStream(imgStream)
                    if (bitmap != null) {
                        views.setImageViewBitmap(R.id.widget_coin_icon, bitmap)
                    }

                    appWidgetManager.updateAppWidget(appWidgetId, views)
                } catch (e: Exception) {
                    views.setTextViewText(R.id.widget_price, "Fehler")
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            }
        }

        private fun formatPrice(price: Double): String {
            val nf = NumberFormat.getCurrencyInstance(Locale.GERMANY)
            return when {
                price >= 1000 -> {
                    nf.maximumFractionDigits = 2
                    nf.format(price)
                }
                price >= 1 -> {
                    nf.minimumFractionDigits = 2
                    nf.maximumFractionDigits = 4
                    nf.format(price)
                }
                price >= 0.0001 -> {
                    nf.minimumFractionDigits = 4
                    nf.maximumFractionDigits = 6
                    nf.format(price)
                }
                else -> String.format(Locale.GERMANY, "%.10f €", price).trimEnd('0').trimEnd(',')
            }
        }
    }
}

