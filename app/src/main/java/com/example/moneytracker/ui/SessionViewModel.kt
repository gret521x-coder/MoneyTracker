// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneytracker.sync.FamilySync
import com.example.moneytracker.tracking.AlarmPlayer
import com.example.moneytracker.sync.FirebaseStatus
import com.example.moneytracker.sync.googleSignInClient
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class SessionViewModel(application: Application) : AndroidViewModel(application) {
    val configured: Boolean = FirebaseStatus.isConfigured(application)

    private val _user = MutableStateFlow<FirebaseUser?>(null)
    val user: StateFlow<FirebaseUser?> = _user.asStateFlow()

    val familyId = FamilySync.familyId
    val syncStatus = FamilySync.status

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    // Lets the user keep using the app offline while Firebase setup
    // (Google provider) is still unfinished.
    private val _offlineSkipped = MutableStateFlow(false)
    val offlineSkipped: StateFlow<Boolean> = _offlineSkipped.asStateFlow()

    init {
        FamilySync.init(application)
        // The tracker may have died with the process — revive it if left on.
        FamilySync.resumeSharingIfEnabled(application)
        AlarmPlayer.recoverUnrestoredVolume(application)
        viewModelScope.launch {
            FamilySync.incomingAlarm.collect { alarm ->
                if (alarm != null) {
                    AlarmPlayer.start(application, alarm.id, alarm.fromName, alarm.sound)
                } else {
                    // Alarm doc gone (sender stopped it / timeout) — kill any sound.
                    AlarmPlayer.stop(application, silent = true)
                }
            }
        }
        if (configured) {
            runCatching { Firebase.auth }.getOrNull()?.addAuthStateListener { auth ->
                _user.value = auth.currentUser
                val u = auth.currentUser
                if (u != null) {
                    FamilySync.setOwner(u.displayName ?: u.email ?: "Family")
                    // A different account must join explicitly — never inherit
                    // the previous account's saved family.
                    if (!FamilySync.onAuthChanged(u.uid) && FamilySync.hasFamily()) FamilySync.start()
                } else {
                    FamilySync.stop()
                }
            }
        }
    }

    fun signInWithGoogle(idToken: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            runCatching {
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(idToken, null)
                ).await()
            }.onFailure {
                _error.value = it.message ?: "Sign-in failed"
            }
            _busy.value = false
        }
    }

    fun createFamily() {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            runCatching { FamilySync.createFamily() }
                .onSuccess { _notice.value = "Family created: $it — share the code!" }
                .onFailure { _error.value = it.message ?: "Could not create family" }
            _busy.value = false
        }
    }

    fun joinFamily(code: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            runCatching { FamilySync.joinFamily(code) }
                .onSuccess { _notice.value = "Joined family $it ✓" }
                .onFailure { _error.value = it.message ?: "Could not join family" }
            _busy.value = false
        }
    }

    fun signOut() {
        FamilySync.setSharing(getApplication(), false)
        FamilySync.stop()
        _user.value = null
        _offlineSkipped.value = false
        runCatching { Firebase.auth.signOut() }
        runCatching { googleSignInClient(getApplication())?.signOut() }
    }

    fun leaveFamily() {
        FamilySync.leaveFamily()
    }

    fun skipOffline() {
        _offlineSkipped.value = true
    }

    fun unskip() {
        _offlineSkipped.value = false
    }

    fun showError(message: String) {
        _error.value = message
    }

    fun clearError() {
        _error.value = null
    }

    fun clearNotice() {
        _notice.value = null
    }
}
