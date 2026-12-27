package com.example.kryptowidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private data class CoinItem(val id: String, val name: String, val symbol: String) {
        override fun toString(): String = "$name (${symbol.uppercase()})"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Falls der Nutzer abbricht, bevor ein Coin gewählt wurde
        setResult(Activity.RESULT_CANCELED)

        // Widget-ID auslesen (kommt vom Homescreen oder dem Stiftsymbol)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val prefs = getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE)
        val currentText = findViewById<TextView>(R.id.current_selection_text)
        val searchInput = findViewById<EditText>(R.id.search_input)
        val searchButton = findViewById<Button>(R.id.search_button)
        val resultsList = findViewById<ListView>(R.id.results_list)

        val savedName = prefs.getString("coin_name_$appWidgetId", "Noch kein Coin gewählt")
        val savedSymbol = prefs.getString("coin_symbol_$appWidgetId", "")
        currentText.text = if (savedSymbol.isNullOrEmpty()) {
            "Bitte Coin für dieses Widget wählen"
        } else {
            "Aktuell gewählt: $savedName (${savedSymbol.uppercase()})"
        }

        val coinResults = mutableListOf<CoinItem>()
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, coinResults)
        resultsList.adapter = adapter

        searchButton.setOnClickListener {
            val query = searchInput.text.toString().trim()
            if (query.length < 2) return@setOnClickListener

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    val jsonStr = URL("https://coingecko.com").readText()
                    val coinsArray = JSONObject(jsonStr).getJSONArray("coins")

                    val tempList = mutableListOf<CoinItem>()
                    for (i in 0 until minOf(coinsArray.length(), 30)) {
                        val obj = coinsArray.getJSONObject(i)
                        tempList.add(
                            CoinItem(
                                id = obj.getString("id"),
                                name = obj.getString("name"),
                                symbol = obj.getString("symbol")
                            )
                        )
                    }

                    withContext(Dispatchers.Main) {
                        coinResults.clear()
                        coinResults.addAll(tempList)
                        adapter.notifyDataSetChanged()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@MainActivity, "Suchfehler: API-Limit oder kein Internet", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        resultsList.setOnItemClickListener { _, _, position, _ ->
            val selected = coinResults[position]

            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                prefs.edit()
                    .putString("coin_id_$appWidgetId", selected.id)
                    .putString("coin_name_$appWidgetId", selected.name)
                    .putString("coin_symbol_$appWidgetId", selected.symbol)
                    .apply()

                val appWidgetManager = AppWidgetManager.getInstance(this)
                KryptoWidgetProvider.updateWidgetData(this, appWidgetManager, appWidgetId)

                val resultValue = Intent().apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                }
                setResult(Activity.RESULT_OK, resultValue)
                finish()
            } else {
                Toast.makeText(this, "Bitte öffne die Auswahl über ein Widget auf dem Homescreen.", Toast.LENGTH_LONG).show()
            }
        }
    }
}

