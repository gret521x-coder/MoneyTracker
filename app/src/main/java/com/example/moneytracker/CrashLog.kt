// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import android.content.Context
import java.io.File
import java.util.Date

/**
 * Last-crash recorder. Android kills the process silently on uncaught
 * exceptions, so this saves the stack trace to a file (shown in Account)
 * before chaining to the previous handler. Small, best-effort, no PII.
 */
object CrashLog {
    internal const val NAME = "last_crash.txt"
    private const val MAX_CHARS = 4000

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(appCtx.filesDir, NAME).writeText(
                    "${Date()}\n${error::class.java.name}: ${error.message}\n" +
                        error.stackTraceToString().take(MAX_CHARS)
                )
            }
            prev?.uncaughtException(thread, error)
        }
    }

    /**
     * Records an ANR (main-thread stall) found by [AnrWatchdog]. Same file
     * shape as a crash so Account, the bell, and the crash inbox all work
     * unchanged — line 2 starts with "ANR" so readers can tell them apart.
     */
    fun recordAnr(context: Context, stack: String) {
        runCatching {
            File(context.filesDir, NAME).writeText(
                "${Date()}\nANR: main thread stalled 5s+\n" + stack.take(MAX_CHARS)
            )
        }
    }

    fun read(context: Context): String? {
        val f = File(context.filesDir, NAME)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, NAME).delete() }
    }
}
