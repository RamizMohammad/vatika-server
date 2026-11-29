package `in`.loopax.ramiz.eventflow.core.format

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Indian money format, same rules as the API's inr(): 1850000 -> ₹18,50,000; paise only when not zero.
 * The API sends amounts as strings ("18500.00"); use [parse] to read them.
 */
object Money {
    const val RUPEE = "₹"

    fun parse(value: String?): BigDecimal = value?.trim()?.takeIf { it.isNotEmpty() }?.let {
        runCatching { BigDecimal(it) }.getOrNull()
    } ?: BigDecimal.ZERO

    fun inr(amount: BigDecimal, symbol: String = RUPEE): String {
        val a = amount.setScale(2, RoundingMode.HALF_UP)
        val sign = if (a.signum() < 0) "-" else ""
        val plain = a.abs().toPlainString()
        val whole = plain.substringBefore('.')
        val paise = plain.substringAfter('.', "00")
        return sign + symbol + group(whole) + if (paise != "00") ".$paise" else ""
    }

    fun inr(value: String?): String = inr(parse(value))
    fun inr(value: Long): String = inr(BigDecimal.valueOf(value))

    /** Short form for tight places: ₹18.5L, ₹1.2Cr, ₹45,000 under one lakh. */
    fun compact(amount: BigDecimal): String {
        val abs = amount.abs()
        val sign = if (amount.signum() < 0) "-" else ""
        val crore = BigDecimal(10_000_000)
        val lakh = BigDecimal(100_000)
        return when {
            abs >= crore -> sign + RUPEE + trim(abs.divide(crore, 1, RoundingMode.HALF_UP)) + "Cr"
            abs >= lakh -> sign + RUPEE + trim(abs.divide(lakh, 1, RoundingMode.HALF_UP)) + "L"
            else -> inr(amount.setScale(0, RoundingMode.HALF_UP))
        }
    }

    /** 1234567 -> 12,34,567 (no rupee sign): counts, guests. */
    fun count(n: Long): String = (if (n < 0) "-" else "") + group(kotlin.math.abs(n).toString())

    private fun group(whole: String): String {
        if (whole.length <= 3) return whole
        val tail = whole.takeLast(3)
        var head = whole.dropLast(3)
        val parts = ArrayList<String>()
        while (head.length > 2) {
            parts.add(0, head.takeLast(2))
            head = head.dropLast(2)
        }
        if (head.isNotEmpty()) parts.add(0, head)
        return (parts + tail).joinToString(",")
    }

    private fun trim(d: BigDecimal): String = d.stripTrailingZeros().toPlainString()
}
