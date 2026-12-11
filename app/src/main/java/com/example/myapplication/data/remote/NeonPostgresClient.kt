package com.example.myapplication.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

data class NeonStatement(
    val sql: String,
    val params: List<Any?> = emptyList()
)

data class NeonRow(private val json: JSONObject) {
    fun hasNonNull(column: String): Boolean = json.has(column) && !json.isNull(column)

    fun getString(column: String, default: String = ""): String {
        if (!hasNonNull(column)) return default
        return json.optString(column, default)
    }

    fun getDouble(column: String, default: Double = 0.0): Double {
        if (!hasNonNull(column)) return default
        return when (val raw = json.opt(column)) {
            is Number -> raw.toDouble()
            is String -> raw.toDoubleOrNull() ?: default
            null -> default
            else -> default
        }
    }

    fun getLong(column: String, default: Long = 0L): Long {
        if (!hasNonNull(column)) return default
        return when (val raw = json.opt(column)) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong() ?: default
            null -> default
            else -> default
        }
    }

    fun getInt(column: String, default: Int = 0): Int = getLong(column, default.toLong()).toInt()

    fun getBoolean(column: String, default: Boolean = false): Boolean {
        if (!hasNonNull(column)) return default
        return when (val raw = json.opt(column)) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> when (raw.trim().lowercase()) {
                "true", "t", "1", "yes", "y" -> true
                "false", "f", "0", "no", "n" -> false
                else -> default
            }
            null -> default
            else -> default
        }
    }
}

data class NeonQueryResult(
    val command: String,
    val rowCount: Int,
    val rows: List<NeonRow>
)

data class NeonServerStats(
    val databaseName: String,
    val host: String,
    val productsCount: Int,
    val inventoryCount: Int,
    val customersCount: Int,
    val invoicesCount: Int,
    val suppliersCount: Int,
    val expensesCount: Int
)

class NeonPostgresClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()
) {

    suspend fun executeQuery(
        connectionString: String,
        sql: String,
        params: List<Any?> = emptyList()
    ): NeonQueryResult = withContext(Dispatchers.IO) {
        val (endpointUrl, normalizedConn) = resolveEndpoint(connectionString)
        val payload = JSONObject().apply {
            put("query", sql)
            put("params", params.toJsonArray())
        }
        val responseBody = executePost(endpointUrl, normalizedConn, payload.toString())
        parseSingleResult(JSONObject(responseBody))
    }

    suspend fun executeTransaction(
        connectionString: String,
        statements: List<NeonStatement>
    ): List<NeonQueryResult> = withContext(Dispatchers.IO) {
        if (statements.isEmpty()) return@withContext emptyList()
        val (endpointUrl, normalizedConn) = resolveEndpoint(connectionString)
        val queriesArray = JSONArray()
        statements.forEach { stmt ->
            queriesArray.put(
                JSONObject().apply {
                    put("query", stmt.sql)
                    put("params", stmt.params.toJsonArray())
                }
            )
        }
        val payload = JSONObject().apply {
            put("queries", queriesArray)
        }
        val responseBody = executePost(endpointUrl, normalizedConn, payload.toString())
        val root = JSONObject(responseBody)
        val resultsArray = root.optJSONArray("results") ?: JSONArray()
        buildList {
            for (i in 0 until resultsArray.length()) {
                add(parseSingleResult(resultsArray.getJSONObject(i)))
            }
        }
    }

    suspend fun testConnection(connectionString: String): Result<NeonServerStats> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (endpointUrl, _) = resolveEndpoint(connectionString)
                val host = URI(endpointUrl).host ?: "neon.tech"
                val result = executeQuery(
                    connectionString = connectionString,
                    sql = """
                        SELECT
                            current_database() AS db_name,
                            (SELECT COUNT(*) FROM products) AS products_count,
                            (SELECT COUNT(*) FROM inventory) AS inventory_count,
                            (SELECT COUNT(*) FROM customers) AS customers_count,
                            (SELECT COUNT(*) FROM invoices) AS invoices_count,
                            (SELECT COUNT(*) FROM suppliers) AS suppliers_count,
                            (SELECT COUNT(*) FROM expenses) AS expenses_count
                    """.trimIndent()
                )
                val row = result.rows.firstOrNull()
                    ?: throw IOException("Empty response from Neon database server.")
                NeonServerStats(
                    databaseName = row.getString("db_name", "neondb"),
                    host = host,
                    productsCount = row.getInt("products_count"),
                    inventoryCount = row.getInt("inventory_count"),
                    customersCount = row.getInt("customers_count"),
                    invoicesCount = row.getInt("invoices_count"),
                    suppliersCount = row.getInt("suppliers_count"),
                    expensesCount = row.getInt("expenses_count")
                )
            }
        }

    private fun executePost(endpointUrl: String, connectionString: String, jsonBody: String): String {
        val request = Request.Builder()
            .url(endpointUrl)
            .header("Neon-Connection-String", connectionString)
            .header("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val bodyText = response.body.string()
            if (!response.isSuccessful) {
                val detail = extractServerError(bodyText, response.code)
                throw IOException(detail)
            }
            return bodyText
        }
    }

    private fun parseSingleResult(json: JSONObject): NeonQueryResult {
        val rowsJson = json.optJSONArray("rows") ?: JSONArray()
        val rows = buildList {
            for (i in 0 until rowsJson.length()) {
                val item = rowsJson.optJSONObject(i)
                if (item != null) add(NeonRow(item))
            }
        }
        return NeonQueryResult(
            command = json.optString("command", ""),
            rowCount = json.optInt("rowCount", rows.size),
            rows = rows
        )
    }

    private fun extractServerError(bodyText: String, httpCode: Int): String {
        if (httpCode == 402) {
            return "Neon database compute quota exceeded (HTTP 402). Check Neon Console billing/plan."
        }
        return try {
            val json = JSONObject(bodyText)
            val msg = json.optString("message").ifBlank { json.optString("error") }
            if (msg.isNotBlank()) "Neon DB error ($httpCode): $msg" else "Neon DB error (HTTP $httpCode)"
        } catch (_: Exception) {
            "Neon DB error (HTTP $httpCode): ${bodyText.take(200)}"
        }
    }

    private fun resolveEndpoint(rawConnectionString: String): Pair<String, String> {
        val trimmed = rawConnectionString.trim()
        require(trimmed.isNotBlank()) { "Database URL is empty." }
        require(trimmed.startsWith("postgres://") || trimmed.startsWith("postgresql://")) {
            "Database URL must start with postgresql://"
        }

        val afterAt = trimmed.substringAfterLast("@", "")
        val hostPart = afterAt.substringBefore("/").substringBefore("?").substringBefore(":")
        require(hostPart.isNotBlank()) { "Could not parse host from Database URL." }

        // Neon HTTP /sql proxy handles TLS over HTTPS; stripping channel_binding avoids proxy query rejection
        val normalizedConn = if ("?" in trimmed) {
            val base = trimmed.substringBefore("?")
            val queryParams = trimmed.substringAfter("?")
                .split("&")
                .filter { param ->
                    param.isNotBlank() && !param.startsWith("channel_binding=", ignoreCase = true)
                }
            if (queryParams.isEmpty()) "$base?sslmode=require" else "$base?${queryParams.joinToString("&")}"
        } else {
            "$trimmed?sslmode=require"
        }

        return "https://$hostPart/sql" to normalizedConn
    }

    private fun List<Any?>.toJsonArray(): JSONArray {
        val arr = JSONArray()
        forEach { value ->
            when (value) {
                null -> arr.put(JSONObject.NULL)
                is Number, is Boolean, is String -> arr.put(value)
                else -> arr.put(value.toString())
            }
        }
        return arr
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
