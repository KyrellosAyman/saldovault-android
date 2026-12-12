package com.saldovault.app

import com.saldovault.core.Digits
import java.time.LocalDate
import java.time.ZoneOffset

internal val walletTabs = setOf("home", "stats", "accounts", "more")

internal fun visitPage(path: List<String>, page: String): List<String> = when {
    page in walletTabs -> listOf(page)
    page in path -> path.take(path.indexOf(page) + 1)
    else -> path + page
}

internal fun previousPage(path: List<String>) = if (path.size > 1) path.dropLast(1) else listOf("home")

// The Material calendar transports calendar days as UTC midnight, independent of the wallet's zone.
internal fun pickerMillis(value: String): Long? =
    runCatching { LocalDate.parse(Digits.normalize(value.trim())) }.getOrNull()
        ?.takeIf { it.year in 1900..2100 }?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()

internal fun pickerDay(millis: Long) = java.time.Instant.ofEpochMilli(millis)
    .atZone(ZoneOffset.UTC).toLocalDate().toString()

internal fun matchingChoices(options: List<Pair<String, String>>, query: String): List<Pair<String, String>> {
    val terms = Digits.normalize(query.trim()).split(Regex("\\s+")).filter(String::isNotEmpty)
    if (terms.isEmpty()) return options
    return options.filter { (_, label) ->
        val normalized = Digits.normalize(label)
        terms.all { normalized.contains(it, ignoreCase = true) }
    }
}
