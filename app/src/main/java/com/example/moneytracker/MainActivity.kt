package com.example.moneytracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.moneytracker.ui.AuthGate
import com.example.moneytracker.ui.MoneyTrackerApp
import com.example.moneytracker.ui.SessionViewModel
import com.example.moneytracker.ui.theme.MoneyTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoneyTrackerTheme {
                val session: SessionViewModel = viewModel()
                AuthGate(session = session) {
                    MoneyTrackerApp(session = session)
                }
            }
        }
    }
}
