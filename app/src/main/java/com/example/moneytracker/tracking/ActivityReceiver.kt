package com.example.moneytracker.tracking

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.moneytracker.sync.FamilySync
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives activity updates (driving, walking, still…) and publishes the
 * most probable one to the family cloud.
 */
class ActivityReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val result = runCatching { ActivityRecognitionResult.extractResult(intent) }.getOrNull()
            ?: return
        FamilySync.noteActivityResult()
        val activity = result.mostProbableActivity ?: return
        if (activity.confidence < 50) return
        val label = when (activity.type) {
            DetectedActivity.IN_VEHICLE -> "driving"
            DetectedActivity.ON_BICYCLE -> "cycling"
            DetectedActivity.ON_FOOT, DetectedActivity.WALKING -> "walking"
            DetectedActivity.RUNNING -> "running"
            DetectedActivity.STILL -> "still"
            else -> return
        }
        val pending = goAsync()
        scope.launch {
            try {
                FamilySync.init(context.applicationContext as Application)
                FamilySync.publishActivity(label, FamilySync.deviceBattery(context))
                FamilySync.setMoving(context, label != "still")
            } finally {
                pending.finish()
            }
        }
    }
}
