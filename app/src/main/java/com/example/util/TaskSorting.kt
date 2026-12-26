package com.example.util

import com.example.model.ImportedTaskDraft
import com.example.model.TaskItem
import java.util.Calendar
import java.util.Locale

enum class DeadlineBucket(val priority: Int, val label: String) {
    OVERDUE(0, "OVERDUE"),
    TODAY(1, "TODAY"),
    UPCOMING(2, "UPCOMING")
}

object TaskSorting {

    fun normalizeName(title: String): String =
        title.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    fun bucketFor(deadlineEpochMs: Long, nowMs: Long = System.currentTimeMillis()): DeadlineBucket {
        if (deadlineEpochMs < nowMs) return DeadlineBucket.OVERDUE
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val taskCal = Calendar.getInstance().apply { timeInMillis = deadlineEpochMs }
        val sameDay = nowCal.get(Calendar.YEAR) == taskCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == taskCal.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) DeadlineBucket.TODAY else DeadlineBucket.UPCOMING
    }

    fun taskComparator(nowMs: Long = System.currentTimeMillis()): Comparator<TaskItem> =
        Comparator { a, b ->
            val bucketDiff = bucketFor(a.deadlineEpochMs, nowMs).priority -
                bucketFor(b.deadlineEpochMs, nowMs).priority
            if (bucketDiff != 0) return@Comparator bucketDiff
            val timeDiff = a.deadlineEpochMs.compareTo(b.deadlineEpochMs)
            if (timeDiff != 0) return@Comparator timeDiff
            a.createdAtMs.compareTo(b.createdAtMs)
        }

    fun draftComparator(nowMs: Long = System.currentTimeMillis()): Comparator<ImportedTaskDraft> =
        Comparator { a, b ->
            val bucketDiff = bucketFor(a.deadlineEpochMs, nowMs).priority -
                bucketFor(b.deadlineEpochMs, nowMs).priority
            if (bucketDiff != 0) return@Comparator bucketDiff
            a.deadlineEpochMs.compareTo(b.deadlineEpochMs)
        }

    /**
     * Deduplicates pending tasks by normalized task name, keeping the most urgent copy
     * (OVERDUE first, then earliest deadline), and returns them strictly sorted:
     * OVERDUE -> TODAY -> UPCOMING.
     */
    fun dedupeAndSortPending(
        tasks: List<TaskItem>,
        nowMs: Long = System.currentTimeMillis()
    ): List<TaskItem> {
        val sorted = tasks.sortedWith(taskComparator(nowMs))
        val seen = LinkedHashSet<String>()
        return sorted.filter { task ->
            val key = normalizeName(task.title)
            if (key.isEmpty()) false else seen.add(key)
        }
    }

    /**
     * Deduplicates imported Excel drafts by normalized task name and sorts them
     * OVERDUE -> TODAY -> UPCOMING.
     */
    fun dedupeAndSortDrafts(
        drafts: List<ImportedTaskDraft>,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<ImportedTaskDraft>, Int> {
        val sorted = drafts.sortedWith(draftComparator(nowMs))
        val seen = LinkedHashSet<String>()
        val unique = mutableListOf<ImportedTaskDraft>()
        var duplicateCount = 0
        for (draft in sorted) {
            val key = normalizeName(draft.title)
            if (key.isNotEmpty() && seen.add(key)) {
                unique.add(draft)
            } else {
                duplicateCount++
            }
        }
        return unique to duplicateCount
    }
}
