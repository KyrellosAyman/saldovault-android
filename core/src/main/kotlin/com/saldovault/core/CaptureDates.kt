package com.saldovault.core

import java.time.*

data class CaptureDateHint(val date:LocalDate?,val issues:Set<String>)
object CaptureDates {
    val datePattern=Regex("(?<!\\d)(?:\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}/\\d{1,2}/\\d{4})(?!\\d)")
    // Normalization produces space-separated tokens. Explicit boundaries work across JVM and Android.
    private val tomorrow=Regex("(?:^| )(?:tomorrow|[وف]?(?:بكره|بكرة|غدا))(?= |$)")
    fun resolve(text:String,reference:Instant,zone:ZoneId=ZoneId.of("Africa/Cairo")):CaptureDateHint {
        var normalized=CategoryResolver.normalize(text);val today=reference.atZone(zone).toLocalDate();val dates=mutableSetOf<LocalDate>();val issues=mutableSetOf<String>()
        datePattern.findAll(Digits.normalize(text)).forEach { m->
            val date=runCatching { val n=m.value.split('-','/').map(String::toInt);if(n[0]>31)LocalDate.of(n[0],n[1],n[2])else LocalDate.of(n[2],n[1],n[0]) }.getOrNull()
            if(date==null)issues+="invalid_payment_date"else dates+=date
        }
        val beforeYesterday=Regex("day before yesterday|اول امبارح|اول امس")
        if(beforeYesterday.containsMatchIn(normalized)){dates+=today.minusDays(2);normalized=normalized.replace(beforeYesterday,"")}
        if(Regex("\\b(?:yesterday)\\b|امبارح|امس|البارحة").containsMatchIn(normalized))dates+=today.minusDays(1)
        if(Regex("\\b(?:today)\\b|النهارده|النهاردة|اليوم").containsMatchIn(normalized))dates+=today
        if(tomorrow.containsMatchIn(normalized))dates+=today.plusDays(1)
        if(dates.size>1)issues+="multiple_payment_dates_require_review"
        if(dates.any { it>today })issues+="future_payment_date"
        if(Regex("\\b(?:last (?:week|month|monday|tuesday|wednesday|thursday|friday|saturday|sunday)|days? ago)\\b|الاسبوع اللي فات|الشهر اللي فات|من يومين|من تلات ايام").containsMatchIn(normalized))issues+="relative_payment_date_requires_review"
        return CaptureDateHint(dates.singleOrNull(),issues)
    }
    fun at(date:LocalDate,reference:Instant,zone:ZoneId=ZoneId.of("Africa/Cairo"))=if(date==reference.atZone(zone).toLocalDate())reference else date.atTime(12,0).atZone(zone).toInstant()
}
