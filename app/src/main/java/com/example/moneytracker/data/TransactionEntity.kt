// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountCentavos: Long,
    val type: String,
    val category: String,
    val epochDay: Long,
    val note: String,
    // Family sync fields (added in DB v2, blank/zero = not synced yet)
    val remoteId: String = "",
    val updatedAt: Long = 0L,
    val owner: String = ""
)
