package com.personalorganizer.data.repo

import com.personalorganizer.domain.reminders.ImportantDates
import com.personalorganizer.domain.reminders.Recurrence
import com.personalorganizer.domain.reminders.RecurrenceRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

fun brainReminderMarkerSource(repo: BrainReminderRepository): DayMarkerSource =
    DayMarkerSource { from, to ->
        combine(repo.observeReminders(), repo.observeDates()) { reminders, dates ->
            buildSet {
                for (r in reminders) {
                    val dueEpoch = r.nextDueEpochDay ?: continue
                    val due = LocalDate.ofEpochDay(dueEpoch)
                    if (!due.isBefore(from) && !due.isAfter(to)) {
                        add(due)
                    }
                    val effectiveFrom = if (due.isAfter(from)) due else from
                    if (!effectiveFrom.isAfter(to)) {
                        val rule = RecurrenceRule(r.repeat, LocalDate.ofEpochDay(r.anchorEpochDay))
                        addAll(Recurrence.occurrencesBetween(rule, effectiveFrom, to))
                    }
                }
                for (d in dates) {
                    val occ = ImportantDates.nextOccurrence(d.month, d.day, from)
                    if (!occ.isAfter(to)) {
                        add(occ)
                    }
                }
            }
        }
    }
