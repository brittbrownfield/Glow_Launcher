package com.glowlauncher.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.pow
import kotlin.math.sqrt

/** Instant answers for the drawer search: math ("18% of 64", "(4+5)*2") and unit conversions ("5 mi to km"). */
object QuickAnswers {

    data class Answer(val expression: String, val result: String)

    fun answer(query: String): Answer? {
        val q = query.trim().lowercase()
        if (q.length < 3) return null
        return percentOf(q) ?: convert(q) ?: math(q)
    }

    // ---- "18% of 64", "20 percent of 50"
    private val percentOfRegex = Regex("""^([\d.,]+)\s*(%|percent)\s+of\s+([\d.,]+)$""")

    private fun percentOf(q: String): Answer? {
        val m = percentOfRegex.matchEntire(q) ?: return null
        val pct = num(m.groupValues[1]) ?: return null
        val base = num(m.groupValues[3]) ?: return null
        return Answer("${fmt(pct)}% of ${fmt(base)}", fmt(pct / 100.0 * base))
    }

    // ---- Unit conversion
    private data class Unit(val names: List<String>, val kind: String, val toBase: Double, val label: String)

    private val units = listOf(
        // length (base meter)
        Unit(listOf("mi", "mile", "miles"), "len", 1609.344, "mi"),
        Unit(listOf("km", "kms", "kilometer", "kilometers", "kilometre", "kilometres"), "len", 1000.0, "km"),
        Unit(listOf("m", "meter", "meters", "metre", "metres"), "len", 1.0, "m"),
        Unit(listOf("cm", "centimeter", "centimeters"), "len", 0.01, "cm"),
        Unit(listOf("mm", "millimeter", "millimeters"), "len", 0.001, "mm"),
        Unit(listOf("ft", "foot", "feet"), "len", 0.3048, "ft"),
        Unit(listOf("in", "inch", "inches"), "len", 0.0254, "in"),
        Unit(listOf("yd", "yard", "yards"), "len", 0.9144, "yd"),
        // mass (base kg)
        Unit(listOf("kg", "kgs", "kilo", "kilos", "kilogram", "kilograms"), "mass", 1.0, "kg"),
        Unit(listOf("g", "gram", "grams"), "mass", 0.001, "g"),
        Unit(listOf("lb", "lbs", "pound", "pounds"), "mass", 0.45359237, "lb"),
        Unit(listOf("oz", "ounce", "ounces"), "mass", 0.028349523125, "oz"),
        Unit(listOf("st", "stone"), "mass", 6.35029318, "st"),
        // volume (base liter)
        Unit(listOf("l", "liter", "liters", "litre", "litres"), "vol", 1.0, "L"),
        Unit(listOf("ml", "milliliter", "milliliters"), "vol", 0.001, "mL"),
        Unit(listOf("gal", "gallon", "gallons"), "vol", 3.785411784, "gal"),
        Unit(listOf("qt", "quart", "quarts"), "vol", 0.946352946, "qt"),
        Unit(listOf("cup", "cups"), "vol", 0.2365882365, "cups"),
        Unit(listOf("floz", "fl oz", "fluid ounce", "fluid ounces"), "vol", 0.0295735295625, "fl oz"),
        Unit(listOf("tbsp", "tablespoon", "tablespoons"), "vol", 0.01478676478125, "tbsp"),
        Unit(listOf("tsp", "teaspoon", "teaspoons"), "vol", 0.00492892159375, "tsp"),
        // speed (base m/s)
        Unit(listOf("mph"), "speed", 0.44704, "mph"),
        Unit(listOf("kmh", "km/h", "kph"), "speed", 1 / 3.6, "km/h"),
        // data (base byte)
        Unit(listOf("kb"), "data", 1e3, "KB"),
        Unit(listOf("mb"), "data", 1e6, "MB"),
        Unit(listOf("gb"), "data", 1e9, "GB"),
        Unit(listOf("tb"), "data", 1e12, "TB")
    )

    private val tempNames = mapOf(
        "f" to "F", "°f" to "F", "fahrenheit" to "F", "degf" to "F",
        "c" to "C", "°c" to "C", "celsius" to "C", "degc" to "C",
        "k" to "K", "kelvin" to "K"
    )

    private val convertRegex = Regex("""^(-?[\d.,]+)\s*([a-z°/ ]+?)\s+(?:to|in|into|as|=)\s+([a-z°/ ]+)$""")

    private fun findUnit(name: String): Unit? {
        val n = name.trim()
        return units.firstOrNull { n in it.names }
    }

    private fun convert(q: String): Answer? {
        val m = convertRegex.matchEntire(q) ?: return null
        val value = num(m.groupValues[1]) ?: return null
        val fromName = m.groupValues[2].trim()
        val toName = m.groupValues[3].trim()

        val tf = tempNames[fromName.replace(" ", "")]
        val tt = tempNames[toName.replace(" ", "")]
        if (tf != null && tt != null) {
            val celsius = when (tf) { "F" -> (value - 32) * 5 / 9; "K" -> value - 273.15; else -> value }
            val out = when (tt) { "F" -> celsius * 9 / 5 + 32; "K" -> celsius + 273.15; else -> celsius }
            val unit = { u: String -> if (u == "K") " K" else "°$u" }
            return Answer("${fmt(value)}${unit(tf)} to ${unit(tt).trim()}", "${fmt(out, 1)}${unit(tt)}")
        }

        val from = findUnit(fromName) ?: return null
        val to = findUnit(toName) ?: return null
        if (from.kind != to.kind) return null
        val out = value * from.toBase / to.toBase
        return Answer("${fmt(value)} ${from.label} to ${to.label}", "${fmt(out)} ${to.label}")
    }

    // ---- Arithmetic: + - * / ^ %, parentheses, sqrt
    private fun math(q: String): Answer? {
        val expr = q.replace("×", "*").replace("x", "*").replace("÷", "/").replace(",", "").replace(" ", "")
        if (!expr.any { it.isDigit() }) return null
        // Must contain an operator between numbers, so plain numbers and app names don't trigger it.
        if (!Regex("""[\d)%]\s*[-+*/^%]\s*[\d(.s]|sqrt""").containsMatchIn(expr)) return null
        if (!expr.all { it.isDigit() || it in "+-*/^%().sqrt" }) return null
        val v = runCatching { Parser(expr).parseAll() }.getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite()) return null
        return Answer(q.trim(), fmt(v))
    }

    private class Parser(val s: String) {
        var i = 0
        fun parseAll(): Double { val v = expr(); require(i == s.length); return v }
        fun expr(): Double {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r
            }
            return v
        }
        fun term(): Double {
            var v = power()
            while (i < s.length && (s[i] == '*' || s[i] == '/' || s[i] == '%')) {
                val op = s[i++]
                if (op == '%' && (i >= s.length || s[i] in "+-*/)")) { v /= 100.0; continue }
                val r = power()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }
        fun power(): Double {
            val b = unary()
            if (i < s.length && s[i] == '^') { i++; return b.pow(power()) }
            return b
        }
        fun unary(): Double {
            if (i < s.length && s[i] == '-') { i++; return -unary() }
            if (i < s.length && s[i] == '+') { i++; return unary() }
            return atom()
        }
        fun atom(): Double {
            if (s.startsWith("sqrt", i)) { i += 4; return sqrt(atom()) }
            if (i < s.length && s[i] == '(') {
                i++; val v = expr(); require(i < s.length && s[i] == ')'); i++; return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return s.substring(start, i).toDouble()
        }
    }

    private fun num(raw: String): Double? = raw.replace(",", "").toDoubleOrNull()

    fun fmt(v: Double, maxDecimals: Int = 4): String {
        val bd = BigDecimal(v).setScale(maxDecimals, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = bd.toPlainString()
        val intPart = plain.substringBefore('.')
        val dec = plain.substringAfter('.', "")
        val neg = intPart.startsWith("-")
        val digits = intPart.removePrefix("-")
        val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + (if (dec.isNotEmpty()) ".$dec" else "")
    }
}
