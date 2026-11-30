package com.example.khata.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Today
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun endOfDay(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = startOfDay(ms); add(Calendar.DAY_OF_YEAR, 1)
}.timeInMillis - 1

// তারিখ-বাছাইকারী UTC মধ্যরাতে তারিখ দেয়; স্থানীয় দিনের শুরু/শেষে বদলাই
private fun utcDayToLocalStart(utcMs: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMs }
    return Calendar.getInstance().apply {
        clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

private fun localToUtcDay(localMs: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = localMs }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** তারিখ অনুযায়ী ফিল্টার: 0 সব সময়, 1 আজ, 2 গত ৭ দিন, 3 এই মাস, 4 নিজের বাছা সময় */
@Stable
class DateFilter(preset: Int = 0, from: Long = 0L, to: Long = 0L) {
    var preset by mutableIntStateOf(preset)
    var from by mutableLongStateOf(from)    // বাছা সময়ের শুরু (স্থানীয় দিনের শুরু)
    var to by mutableLongStateOf(to)        // বাছা সময়ের শেষ (স্থানীয় দিনের শেষ)

    private fun range(): LongRange? {
        val now = System.currentTimeMillis()
        return when (preset) {
            1 -> startOfDay(now)..endOfDay(now)
            2 -> startOfDay(now - 6 * 24 * 60 * 60 * 1000L)..endOfDay(now)
            3 -> Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis.let { startOfDay(it)..endOfDay(now) }
            4 -> if (from > 0 && to > 0) from..to else null
            else -> null
        }
    }

    fun matches(ms: Long): Boolean = range()?.let { ms in it } ?: true

    fun label(): String = when (preset) {
        1 -> "আজ"
        2 -> "গত ৭ দিন"
        3 -> "এই মাস"
        4 -> if (from > 0 && to > 0) {
            val f = SimpleDateFormat("d MMM yyyy", Locale("bn"))
            "${f.format(Date(from))} – ${f.format(Date(to))}"
        } else "সব সময়"
        else -> "সব সময়"
    }

    companion object {
        val Saver = listSaver<DateFilter, Long>(
            save = { listOf(it.preset.toLong(), it.from, it.to) },
            restore = { DateFilter(it[0].toInt(), it[1], it[2]) }
        )
    }
}

@Composable
fun rememberDateFilter(initialPreset: Int = 0): DateFilter =
    rememberSaveable(saver = DateFilter.Saver) { DateFilter(initialPreset) }

/** তারিখ ফিল্টারের ড্রপডাউন: সব সময় · আজ · গত ৭ দিন · এই মাস · তারিখ বাছুন */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateFilterBar(f: DateFilter, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(false) }
    val names = listOf("সব সময়", "আজ", "গত ৭ দিন", "এই মাস")
    val icons = listOf(Icons.Default.History, Icons.Default.Today, Icons.Default.DateRange, Icons.Default.CalendarMonth)

    FilterButton(
        label = f.label(),
        icon = Icons.Default.CalendarMonth,
        active = f.preset != 0,
        modifier = modifier
    ) { close ->
        names.forEachIndexed { i, n ->
            FilterMenuItem(n, icons[i], f.preset == i) { f.preset = i; close() }
        }
        HorizontalDivider()
        FilterMenuItem(
            if (f.preset == 4) f.label() else "তারিখ বাছুন",
            Icons.Default.Event, f.preset == 4
        ) { close(); picking = true }
    }

    if (picking) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = f.from.takeIf { it > 0 && f.preset == 4 }?.let { localToUtcDay(it) },
            initialSelectedEndDateMillis = f.to.takeIf { it > 0 && f.preset == 4 }?.let { localToUtcDay(it) }
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val s = state.selectedStartDateMillis!!
                        val e = state.selectedEndDateMillis ?: s     // শুধু একদিন বাছলে সেই দিনটাই
                        f.from = utcDayToLocalStart(s)
                        f.to = endOfDay(utcDayToLocalStart(e))
                        f.preset = 4
                        picking = false
                    }
                ) { Text("ঠিক আছে") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("বাতিল") } }
        ) {
            DateRangePicker(state, Modifier.height(480.dp))
        }
    }
}
