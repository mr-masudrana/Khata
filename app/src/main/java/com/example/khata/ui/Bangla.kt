package com.example.khata.ui

private val digits = charArrayOf('০','১','২','৩','৪','৫','৬','৭','৮','৯')

/** ভারতীয়/বাংলাদেশি গ্রুপিং: ১২,৩৪,৫৬৭ */
private fun Long.grouped(): String {
    val neg = this < 0
    val s = toString().removePrefix("-")
    if (s.length <= 3) return (if (neg) "-" else "") + s
    val parts = ArrayList<String>()
    var rest = s.dropLast(3)
    while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
    if (rest.isNotEmpty()) parts.add(0, rest)
    parts.add(s.takeLast(3))
    return (if (neg) "-" else "") + parts.joinToString(",")
}

fun Long.bn(): String = grouped().map { if (it.isDigit()) digits[it - '0'] else it }.joinToString("")
