package com.example.myapplication.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object BillingFormatUtils {

    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )

    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    fun formatBillDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd-MM-yyyy", Locale.US)
        return sdf.format(Date(timestamp))
    }

    fun formatIndianAmount(amount: Double): String {
        val negative = amount < 0
        val formatted = String.format(Locale.US, "%.2f", abs(amount))
        val parts = formatted.split(".")
        val intPart = parts[0]
        val decPart = parts.getOrElse(1) { "00" }

        val grouped = if (intPart.length <= 3) {
            intPart
        } else {
            val lastThree = intPart.takeLast(3)
            val remaining = intPart.dropLast(3)
            val sb = StringBuilder()
            var i = remaining.length
            while (i > 0) {
                val start = maxOf(0, i - 2)
                if (sb.isNotEmpty()) sb.insert(0, ",")
                sb.insert(0, remaining.substring(start, i))
                i = start
            }
            "$sb,$lastThree"
        }
        return if (negative) "-$grouped.$decPart" else "$grouped.$decPart"
    }

    fun formatIndianCurrency(amount: Double): String = "₹ ${formatIndianAmount(amount)}"

    fun formatQuantity(qty: Double): String =
        if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty)

    fun formatRatePercent(rate: Double): String =
        if (rate % 1.0 == 0.0) "${rate.toInt()}%" else "${String.format(Locale.US, "%.1f", rate)}%"

    fun uniformGstRate(rates: List<Double>): Double? {
        val distinct = rates.distinct()
        return if (distinct.size == 1) distinct.first() else null
    }

    fun toRupeesInWords(amount: Double): String {
        val totalPaise = (abs(amount) * 100.0).roundToLong()
        val rupees = totalPaise / 100L
        val paise = (totalPaise % 100L).toInt()

        val rupeeWords = if (rupees == 0L) "Zero" else convertIndianNumber(rupees)
        return if (paise > 0) {
            val paiseWords = convertBelowThousand(paise)
            "Rupees $rupeeWords and $paiseWords Paise Only"
        } else {
            "Rupees $rupeeWords Only"
        }
    }

    private fun convertIndianNumber(number: Long): String {
        var n = number
        val parts = mutableListOf<String>()

        val crores = (n / 10_000_000L).toInt()
        if (crores > 0) {
            parts.add("${convertBelowThousand(crores)} Crore")
            n %= 10_000_000L
        }

        val lakhs = (n / 100_000L).toInt()
        if (lakhs > 0) {
            parts.add("${convertBelowThousand(lakhs)} Lakh")
            n %= 100_000L
        }

        val thousands = (n / 1_000L).toInt()
        if (thousands > 0) {
            parts.add("${convertBelowThousand(thousands)} Thousand")
            n %= 1_000L
        }

        if (n > 0) {
            parts.add(convertBelowThousand(n.toInt()))
        }

        return parts.joinToString(" ").trim()
    }

    private fun convertBelowThousand(n: Int): String {
        if (n == 0) return ""
        val parts = mutableListOf<String>()
        val hundreds = n / 100
        val rem = n % 100
        if (hundreds > 0) {
            parts.add("${ONES[hundreds]} Hundred")
        }
        if (rem > 0) {
            if (rem < 20) {
                parts.add(ONES[rem])
            } else {
                val tenWord = TENS[rem / 10]
                val oneWord = ONES[rem % 10]
                parts.add(if (oneWord.isEmpty()) tenWord else "$tenWord $oneWord")
            }
        }
        return parts.joinToString(" ")
    }
}
