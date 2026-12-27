package com.example.kryptowidget

import android.app.PendingIntent

import android.appwidget.AppWidgetManager

import android.appwidget.AppWidgetProvider

import android.content.ComponentName

import android.content.Context

import android.content.Intent

import android.graphics.*

import android.util.TypedValue

import android.widget.RemoteViews

import kotlinx.coroutines.CoroutineScope

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.launch

import org.json.JSONObject

import java.io.File

import java.io.FileOutputStream

import java.net.HttpURLConnection

import java.net.URL

import java.net.URLEncoder

import java.text.NumberFormat

import java.util.Locale

class KryptoWidgetProvider : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle?
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateAllWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {

        val prefs = context.getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE).edit()

        for (id in appWidgetIds) {

            prefs.remove("coin_id_$id")

            prefs.remove("coin_name_$id")

            prefs.remove("coin_symbol_$id")

            prefs.remove("coin_image_$id")

            File(context.cacheDir, "icon_$id.png").delete()

        }

        prefs.apply()

    }

    override fun onReceive(context: Context, intent: Intent) {

        super.onReceive(context, intent)

        if (intent.action == "ACTION_REFRESH_WIDGET") {

            val manager = AppWidgetManager.getInstance(context)

            val ids = manager.getAppWidgetIds(ComponentName(context, KryptoWidgetProvider::class.java))

            updateAllWidgets(context, manager, ids)

        }

    }

    companion object {

        // Hier wieder deine URL eintragen (egal ob mit oder ohne /simple/price am Ende)

        private const val COINGECKOAPIURL = "https://api.coingecko.com/api/v3/simple/price"

        fun updateAllWidgets(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {

            if (appWidgetIds.isEmpty()) return

            val prefs = context.getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE)

            val widgetCoinMap = mutableMapOf<Int, String>()

            for (id in appWidgetIds) {

                val coinId = prefs.getString("coin_id_$id", "bitcoin") ?: "bitcoin"

                widgetCoinMap[id] = coinId

                val views = RemoteViews(context.packageName, R.layout.widget_layout)

                val options = appWidgetManager.getAppWidgetOptions(id)
                        val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 60)
                        val dynamicTextSizeSp = (minWidthDp * 0.20f).coerceIn(11f, 32f)
                        views.setTextViewTextSize(R.id.widget_price, TypedValue.COMPLEX_UNIT_SP, dynamicTextSizeSp)

                val refreshIntent = Intent(context, KryptoWidgetProvider::class.java).apply {

                    action = "ACTION_REFRESH_WIDGET"

                }

                val pendingIntent = PendingIntent.getBroadcast(

                    context, id, refreshIntent,

                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

                )

                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                val cachedIcon = File(context.cacheDir, "icon_$id.png")

                if (cachedIcon.exists()) {

                    val bmp = BitmapFactory.decodeFile(cachedIcon.absolutePath)

                    if (bmp != null) views.setImageViewBitmap(R.id.widget_coin_icon, bmp)

                }

                appWidgetManager.updateAppWidget(id, views)

            }

            // Sammelt alle ausgewählten Coins für eine einzige API-Anfrage

            val currency = prefs.getString("selected_currency", "eur") ?: "eur"
            val uniqueIds = widgetCoinMap.values.distinct().joinToString(",")

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val encodedIds = URLEncoder.encode(uniqueIds, "UTF-8")
                    val baseUrl = COINGECKOAPIURL.substringBefore("/simple").trimEnd('/')
                    val apiUrl = "$baseUrl/simple/price?ids=$encodedIds&vs_currencies=$currency"
                    val jsonStr = fetchJsonFromUrl(apiUrl)
                    val rootJson = JSONObject(jsonStr)

                    for ((id, coinId) in widgetCoinMap) {
                        val views = RemoteViews(context.packageName, R.layout.widget_layout)

                        val options = appWidgetManager.getAppWidgetOptions(id)
                        val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 60)
                        val dynamicTextSizeSp = (minWidthDp * 0.20f).coerceIn(11f, 32f)
                        views.setTextViewTextSize(R.id.widget_price, TypedValue.COMPLEX_UNIT_SP, dynamicTextSizeSp)

                        val refreshIntent = Intent(context, KryptoWidgetProvider::class.java).apply {
                            action = "ACTION_REFRESH_WIDGET"
                        }
                        val pendingIntent = PendingIntent.getBroadcast(
                            context, id, refreshIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                        if (rootJson.has(coinId) && rootJson.getJSONObject(coinId).has(currency)) {
                            val price = rootJson.getJSONObject(coinId).getDouble(currency)
                            views.setTextViewText(R.id.widget_price, formatCompactPrice(price, currency))
                        } else {
                            views.setTextViewText(R.id.widget_price, "N/A")
                        }

                        val cachedIcon = File(context.cacheDir, "icon_$id.png")
                        if (cachedIcon.exists()) {
                            val bmp = BitmapFactory.decodeFile(cachedIcon.absolutePath)
                            if (bmp != null) views.setImageViewBitmap(R.id.widget_coin_icon, bmp)
                        } else {
                            val imageUrl = prefs.getString("coin_image_$id", "") ?: ""
                            if (imageUrl.isNotEmpty()) {
                                val rawBitmap = downloadBitmap(imageUrl)
                                if (rawBitmap != null) {
                                    val circleBmp = getCircularBitmap(rawBitmap)
                                    FileOutputStream(cachedIcon).use { out ->
                                        circleBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    }
                                    views.setImageViewBitmap(R.id.widget_coin_icon, circleBmp)
                                }
                            }
                        }

                        appWidgetManager.updateAppWidget(id, views)
                    }
                } catch (e: Exception) {
                    for (id in appWidgetIds) {
                        val views = RemoteViews(context.packageName, R.layout.widget_layout)
                        val msg = e.message ?: "Err"
                        views.setTextViewText(R.id.widget_price, msg.take(12))
                        appWidgetManager.updateAppWidget(id, views)
                    }
                }
            }
        }



        private fun fetchJsonFromUrl(urlString: String): String {

            val url = URL(urlString)

            val connection = url.openConnection() as HttpURLConnection

            connection.requestMethod = "GET"

            connection.setRequestProperty("User-Agent", "KryptoWidgetAndroidApp/1.0")

            connection.setRequestProperty("Accept", "application/json")

            connection.connectTimeout = 10000

            connection.readTimeout = 10000

            if (connection.responseCode != 200) {

                throw Exception("HTTP ${connection.responseCode}")

            }

            return connection.inputStream.bufferedReader().use { it.readText() }

        }

        private fun downloadBitmap(urlString: String): Bitmap? {

            return try {

                val connection = URL(urlString).openConnection() as HttpURLConnection

                connection.setRequestProperty("User-Agent", "KryptoWidgetAndroidApp/1.0")

                connection.connectTimeout = 10000

                connection.readTimeout = 10000

                BitmapFactory.decodeStream(connection.inputStream)

            } catch (e: Exception) {

                null

            }

        }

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

        private fun formatCompactPrice(price: Double, currencyCode: String): String {
            val symbol = when (currencyCode.lowercase()) {
                "eur" -> "€"
                "usd" -> "$"
                "gbp" -> "£"
                "chf" -> "CHF"
                "jpy" -> "¥"
                "btc" -> "₿"
                "eth" -> "Ξ"
                else -> currencyCode.uppercase()
            }
            val nf = NumberFormat.getNumberInstance(Locale.GERMANY)
            val numberStr = when {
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
                else -> String.format(Locale.GERMANY, "%.6f", price)
            }
            return "$numberStr $symbol"
        }

    }

}
