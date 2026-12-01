package ru.mesh.expressive.ui.screens

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Reject past, ambiguous DST, nonexistent, or distant times before presenting an action. */
internal fun vipReminderInstant(text: String, zone: String, now: Instant): Instant? = runCatching {
    require(text.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}")))
    val local=LocalDateTime.parse(text)
    val offsets=ZoneId.of(zone).rules.getValidOffsets(local)
    require(offsets.size==1)
    local.toInstant(offsets.single()).also { require(it.isAfter(now) && !it.isAfter(now.plus(365,ChronoUnit.DAYS))) }
}.getOrNull()
