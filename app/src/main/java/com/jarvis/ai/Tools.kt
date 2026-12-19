package com.jarvis.ai

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate

class Tools(private val ctx: Context, private val confirm: suspend (String) -> Boolean) {
    private val dao = AppDb.get(ctx).sales()

    fun today(): String = LocalDate.now().toString()

    val schema = JSONArray("""[
     {"name":"add_sale","description":"Save one fuel sale entry in the ledger. Asks the user to confirm.",
      "input_schema":{"type":"object","properties":{
        "date":{"type":"string","description":"YYYY-MM-DD, default today"},
        "fuel":{"type":"string","description":"petrol, diesel, etc."},
        "litres":{"type":"number"},"amount":{"type":"number","description":"Total rupees"}},
        "required":["fuel","amount"]}},
     {"name":"sales_summary","description":"Totals of litres and amount per fuel between two dates (inclusive).",
      "input_schema":{"type":"object","properties":{
        "from":{"type":"string","description":"YYYY-MM-DD"},"to":{"type":"string","description":"YYYY-MM-DD"}},
        "required":["from","to"]}},
     {"name":"export_csv","description":"Export the whole ledger as a CSV file (opens in Excel) into the Downloads folder.",
      "input_schema":{"type":"object","properties":{}}},
     {"name":"open_app","description":"Open an installed app by its name.",
      "input_schema":{"type":"object","properties":{"name":{"type":"string"}},"required":["name"]}},
     {"name":"youtube_search","description":"Search YouTube for a query.",
      "input_schema":{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}}
    ]""")

    suspend fun execute(name: String, i: JSONObject): String = when (name) {
        "add_sale" -> addSale(i)
        "sales_summary" -> summary(i.getString("from"), i.getString("to"))
        "export_csv" -> exportCsv()
        "open_app" -> openApp(i.getString("name"))
        "youtube_search" -> youtube(i.getString("query"))
        else -> "Unknown tool: $name"
    }

    private suspend fun addSale(i: JSONObject): String {
        val fuel = i.getString("fuel").lowercase()
        val litres = i.optDouble("litres", 0.0).let { if (it.isNaN()) 0.0 else it }
        val amount = i.getDouble("amount")
        val date = i.optString("date", "").ifBlank { today() }
        if (!confirm("Ye sale save karun?\n$date | $fuel | $litres L | ₹$amount")) return "User ne cancel kar diya."
        dao.insert(Sale(date = date, fuel = fuel, litres = litres, amount = amount))
        return "Saved: $date $fuel $litres L ₹$amount"
    }

    private suspend fun summary(from: String, to: String): String {
        val rows = dao.range(from, to)
        if (rows.isEmpty()) return "$from se $to tak koi entry nahi."
        val sb = StringBuilder("Summary $from to $to:\n")
        rows.groupBy { it.fuel }.forEach { (f, l) ->
            sb.append("$f: ${l.sumOf { it.litres }} L, ₹${l.sumOf { it.amount }}\n")
        }
        sb.append("Total: ₹${rows.sumOf { it.amount }}")
        return sb.toString()
    }

    private suspend fun exportCsv(): String = withContext(Dispatchers.IO) {
        val csv = StringBuilder("date,fuel,litres,amount\n")
        dao.all().forEach { csv.append("${it.date},${it.fuel},${it.litres},${it.amount}\n") }
        val fname = "jarvis_sales_${System.currentTimeMillis()}.csv"
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fname)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                ?: return@withContext "Export fail hua."
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(csv.toString().toByteArray()) }
            "Downloads folder mein save hua: $fname"
        } else {
            val f = java.io.File(ctx.getExternalFilesDir(null), fname)
            f.writeText(csv.toString())
            "Saved: ${f.absolutePath}"
        }
    }

    private fun openApp(name: String): String {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(main, 0)
            .firstOrNull { it.loadLabel(pm).toString().contains(name, ignoreCase = true) }
            ?: return "'$name' naam ka app nahi mila."
        val i = pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
            ?: return "App open nahi ho paaya."
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "${hit.loadLabel(pm)} khol diya."
    }

    private fun youtube(q: String): String {
        val u = Uri.parse("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))
        ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "YouTube par '$q' search khol diya."
    }
}
