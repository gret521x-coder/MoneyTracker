// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * System share-sheet inbox (v2.84, multi-photo v2.94): MainActivity stashes
 * ACTION_SEND text / image URIs here; MoneyTrackerApp flips to the AI tab
 * and AiScreen consumes. Holds up to 5 images per share.
 */
object SharedInbox {
    data class Share(val text: String?, val imageUris: List<String> = emptyList())

    private val _pending = MutableStateFlow<Share?>(null)
    val pending: StateFlow<Share?> = _pending.asStateFlow()

    fun offer(text: String?, imageUri: String?) {
        _pending.value = Share(text, if (imageUri == null) emptyList() else listOf(imageUri))
    }

    fun offerMultiple(text: String?, imageUris: List<String>) {
        _pending.value = Share(text, imageUris.take(5))
    }

    fun consume(): Share? {
        val s = _pending.value
        _pending.value = null
        return s
    }
}
