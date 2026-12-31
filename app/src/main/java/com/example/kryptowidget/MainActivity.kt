package com.example.kryptowidget

import android.app.Activity

import android.appwidget.AppWidgetManager

import android.content.Context

import android.content.Intent

import android.os.Bundle

import android.widget.*

import android.view.View

import androidx.appcompat.app.AppCompatActivity

import kotlinx.coroutines.CoroutineScope

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.launch

import kotlinx.coroutines.withContext

import org.json.JSONObject

import java.io.File

import java.net.HttpURLConnection

import java.net.URL

import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    companion object {

        // Hier wieder deine URL eintragen (egal ob mit oder ohne /simple/price am Ende)

        private const val COINGECKOAPIURL = "https://api.coingecko.com/api/v3/simple/price"

    }

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private data class CoinItem(

        val id: String,

        val name: String,

        val symbol: String,

        val imageUrl: String

    ) {

        override fun toString(): String = "$name (${symbol.uppercase()})"

    }

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        val privacyLink = findViewById<TextView>(R.id.privacyLink)

privacyLink.setOnClickListener {

    val intent = Intent(

        Intent.ACTION_VIEW,

        Uri.parse("https://annegretk.github.io/kryptowidget/")

    )

    startActivity(intent)

}

        setResult(Activity.RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(

            AppWidgetManager.EXTRA_APPWIDGET_ID,

            AppWidgetManager.INVALID_APPWIDGET_ID

        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val prefs = getSharedPreferences("KryptoPrefs", Context.MODE_PRIVATE)

        val currentText = findViewById<TextView>(R.id.current_selection_text)

        val searchInput = findViewById<EditText>(R.id.search_input)

        val searchButton = findViewById<Button>(R.id.search_button)

        val resultsList = findViewById<ListView>(R.id.results_list)

        val currencySpinner = findViewById<Spinner>(R.id.currency_spinner)
        val currencies = listOf("eur", "usd", "chf", "gbp", "jpy", "cad", "aud", "pln", "sek", "nok", "try", "btc", "eth")
        val currencyLabels = currencies.map { it.uppercase() }

        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, currencyLabels)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        currencySpinner.adapter = spinnerAdapter

        val savedCurrency = prefs.getString("selected_currency", "eur") ?: "eur"
        val startIndex = currencies.indexOf(savedCurrency).coerceAtLeast(0)
        currencySpinner.setSelection(startIndex, false)

        currencySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosen = currencies[position]
                if (prefs.getString("selected_currency", "eur") != chosen) {
                    prefs.edit().putString("selected_currency", chosen).apply()
                    val manager = AppWidgetManager.getInstance(this@MainActivity)
                    val ids = manager.getAppWidgetIds(android.content.ComponentName(this@MainActivity, KryptoWidgetProvider::class.java))
                    KryptoWidgetProvider.updateAllWidgets(this@MainActivity, manager, ids)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val savedName = prefs.getString("coin_name_$appWidgetId", "")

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

            if (query.length < 2) {

                Toast.makeText(this, "Bitte mindestens 2 Zeichen eingeben", Toast.LENGTH_SHORT).show()

                return@setOnClickListener

            }

            Toast.makeText(this, "Suche läuft...", Toast.LENGTH_SHORT).show()

            CoroutineScope(Dispatchers.IO).launch {

                try {

                    val encoded = URLEncoder.encode(query, "UTF-8")

                    val baseUrl = COINGECKOAPIURL.substringBefore("/simple").trimEnd('/')

                    val apiUrl = "$baseUrl/search?query=$encoded"

                    val jsonStr = fetchJsonFromUrl(apiUrl)

                    val coinsArray = JSONObject(jsonStr).getJSONArray("coins")

                    val tempList = mutableListOf<CoinItem>()

                    for (i in 0 until minOf(coinsArray.length(), 30)) {

                        val obj = coinsArray.getJSONObject(i)

                        tempList.add(

                            CoinItem(

                                id = obj.getString("id"),

                                name = obj.getString("name"),

                                symbol = obj.getString("symbol"),

                                imageUrl = obj.optString("large", obj.optString("thumb", ""))

                            )

                        )

                    }

                    withContext(Dispatchers.Main) {

                        coinResults.clear()

                        coinResults.addAll(tempList)

                        adapter.notifyDataSetChanged()

                        if (tempList.isEmpty()) {

                            Toast.makeText(this@MainActivity, "Keine Coins gefunden", Toast.LENGTH_SHORT).show()

                        }

                    }

                } catch (e: Exception) {

                    withContext(Dispatchers.Main) {

                        Toast.makeText(this@MainActivity, "Fehler: ${e.localizedMessage}", Toast.LENGTH_LONG).show()

                    }

                }

            }

        }

        resultsList.setOnItemClickListener { _, _, position, _ ->

            val selected = coinResults[position]

            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {

                File(cacheDir, "icon_$appWidgetId.png").delete()

                prefs.edit()

                    .putString("coin_id_$appWidgetId", selected.id)

                    .putString("coin_name_$appWidgetId", selected.name)

                    .putString("coin_symbol_$appWidgetId", selected.symbol)

                    .putString("coin_image_$appWidgetId", selected.imageUrl)

                    .apply()

                val appWidgetManager = AppWidgetManager.getInstance(this)

                KryptoWidgetProvider.updateAllWidgets(this, appWidgetManager, intArrayOf(appWidgetId))

                val resultValue = Intent().apply {

                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

                }

                setResult(Activity.RESULT_OK, resultValue)

                finish()

            } else {

                Toast.makeText(this, "Bitte über das Stiftsymbol eines Widgets öffnen.", Toast.LENGTH_LONG).show()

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

            throw Exception("HTTP-Code ${connection.responseCode}")

        }

        return connection.inputStream.bufferedReader().use { it.readText() }

    }

}
