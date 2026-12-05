// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.concurrent.thread

/**
 * ANR watchdog (v2.74). "App isn't responding" freezes throw no exception,
 * so CrashLog can't see them — this thread can. Every 2s it posts a tick
 * to the main looper; if main hasn't processed a tick for ~5s+, the main
 * stack is dumped to last_crash.txt, which the crash inbox then uploads
 * like any other report (bell shows "froze" instead of "crashed").
 * Pure observer: one report per stall, never kills anything, and every
 * step is best-effort so the watchdog itself can never crash the app.
 */
object AnrWatchdog {
    private const val INTERVAL_MS = 2000L
    private const val STALL_TICKS = 2 // ~4-6s of main silence = stalled

    @Volatile private var started = false
    @Volatile private var sent = 0
    @Volatile private var done = 0

    fun start(context: Context) {
        if (started) return
        started = true
        val appCtx = context.applicationContext
        val mainHandler = runCatching { Handler(Looper.getMainLooper()) }.getOrNull() ?: return
        thread(name = "AnrWatchdog", isDaemon = true) {
            runCatching {
                var reported = false
                while (true) {
                    val cur = ++sent
                    runCatching { mainHandler.post { done = cur } }
                    SystemClock.sleep(INTERVAL_MS)
                    if (done < cur - STALL_TICKS) {
                        if (!reported) {
                            reported = true
                            dumpMainStack(appCtx)
                        }
                    } else {
                        reported = false
                    }
                }
            }
        }
    }

    private fun dumpMainStack(appCtx: Context) {
        runCatching {
            val stack = Looper.getMainLooper().thread.stackTrace
                .take(40)
                .joinToString("\n") { "    at $it" }
            CrashLog.recordAnr(appCtx, stack)
        }
    }
}
