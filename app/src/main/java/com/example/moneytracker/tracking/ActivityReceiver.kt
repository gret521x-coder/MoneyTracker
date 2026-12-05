// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.moneytracker.sync.FamilySync
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives activity updates (driving, walking, still…) and publishes the
 * most probable one to the family cloud.
 *
 * Two feeds share this receiver:
 * - Poll results (every 30 s): confidence-gated — motion labels pass at 30+
 *   (transitions always report low confidence; dropping them costs a full
 *   cycle), "still" needs 50+ (a false still drops the GPS profile to ECO).
 * - Transition events (ENTER/EXIT vehicle/foot/still): fire within seconds
 *   of a real change — the fast path. ENTER publishes immediately;
 *   EXIT STILL flips the GPS profile to LIVE without waiting for a label.
 */
class ActivityReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        // Transition events first: they're the latency-critical fast path.
        runCatching { ActivityTransitionResult.extractResult(intent) }.getOrNull()?.let { result ->
            handleTransitions(context, result)
            return
        }
        val result = runCatching { ActivityRecognitionResult.extractResult(intent) }.getOrNull()
            ?: return
        FamilySync.noteActivityResult()
        val activity = result.mostProbableActivity ?: return
        val label = when (activity.type) {
            DetectedActivity.IN_VEHICLE -> "driving"
            // No cycling label: PH bikes/trikes/e-bikes are traffic (v2.79).
            DetectedActivity.ON_BICYCLE -> "driving"
            DetectedActivity.ON_FOOT, DetectedActivity.WALKING -> "walking"
            DetectedActivity.RUNNING -> "running"
            DetectedActivity.STILL -> "still"
            else -> return
        }
        // Asymmetric gate: bias toward motion. A false "driving" just pins
        // LIVE briefly (minor battery); a false "still" freezes the pin.
        val bar = if (label == "still") 50 else 30
        if (activity.confidence < bar) return
        val pending = goAsync()
        scope.launch {
            try {
                FamilySync.init(context.applicationContext as Application)
                FamilySync.noteArLabel(label)
                FamilySync.publishActivity(label, FamilySync.deviceBattery(context))
                FamilySync.setMoving(context, label != "still")
            } finally {
                pending.finish()
            }
        }
    }

    private fun handleTransitions(context: Context, result: ActivityTransitionResult) {
        var enterLabel: String? = null
        var exitedStill = false
        for (event in result.transitionEvents) {
            val label = when (event.activityType) {
                DetectedActivity.IN_VEHICLE -> "driving"
                // No cycling label: PH bikes/trikes/e-bikes are traffic (v2.79).
                DetectedActivity.ON_BICYCLE -> "driving"
                DetectedActivity.ON_FOOT, DetectedActivity.WALKING -> "walking"
                DetectedActivity.RUNNING -> "running"
                DetectedActivity.STILL -> "still"
                else -> continue
            }
            if (event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
                enterLabel = label
            } else if (label == "still") {
                exitedStill = true
            }
        }
        if (enterLabel == null && !exitedStill) return
        val arrived = enterLabel
        val pending = goAsync()
        scope.launch {
            try {
                FamilySync.init(context.applicationContext as Application)
                if (arrived != null) {
                    FamilySync.noteArLabel(arrived)
                    FamilySync.publishActivity(arrived, FamilySync.deviceBattery(context))
                    // Transitions are high-signal events: flip immediately.
                    FamilySync.setMoving(context, arrived != "still", immediate = true)
                } else {
                    // Left STILL but no ENTER yet: motion started — go LIVE
                    // now, the label follows from GPS speed within seconds.
                    FamilySync.noteActivityResult()
                    FamilySync.setMoving(context, true, immediate = true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
