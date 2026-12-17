package com.nexobot.app.routines

import com.nexobot.app.data.AppDatabase
import com.nexobot.app.model.Routine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RoutineScheduler(
    private val db: AppDatabase,
    private val onDue: (Routine) -> Unit
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            while (isActive) {
                try {
                    checkDue()
                } catch (_: Throwable) {
                }
                delay(30_000L)
            }
        }
    }

    private suspend fun checkDue() {
        val now = System.currentTimeMillis()
        val routines = withContext(Dispatchers.IO) { db.loadRoutines() }
        for (routine in routines) {
            if (!routine.enabled || routine.intervalMinutes <= 0) continue
            val intervalMs = routine.intervalMinutes * 60_000L
            val next = routine.nextRun
            if (next == null) {
                val scheduled = now + intervalMs
                withContext(Dispatchers.IO) { db.saveRoutine(routine.copy(nextRun = scheduled)) }
            } else if (next <= now) {
                val updated = routine.copy(lastRun = now, nextRun = now + intervalMs)
                withContext(Dispatchers.IO) { db.saveRoutine(updated) }
                withContext(Dispatchers.Main) { onDue(updated) }
            }
        }
    }
}
