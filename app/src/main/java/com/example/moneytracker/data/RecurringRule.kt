// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Personal monthly auto-post rule (v2.94, this phone only): sahod,
 * subscriptions, allowances. Posted instances sync as normal transactions;
 * the rule itself never leaves the device. Day 29-31 clamps to short months.
 */
@Entity(tableName = "recurring_rules")
data class RecurringRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCentavos: Long,
    val type: String,
    val category: String,
    val note: String = "",
    val dayOfMonth: Int,
    val lastPostedMonth: Int = 0,
    val enabled: Boolean = true
)
