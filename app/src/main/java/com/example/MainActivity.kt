package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiAssistantRepository
import com.example.data.GoogleCalendarAuditClient
import com.example.data.HolidayPreferencesRepository
import com.example.data.TaskRepository
import com.example.data.WebhookPreferencesRepository
import com.example.data.local.KaryaDatabase
import com.example.firebase.configureAppCheck
import com.example.ui.KaryaDashboardScreen
import com.example.ui.KaryaViewModel
import com.example.ui.theme.KaryaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModels, or Firebase AI calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            KaryaTheme {
                StandaloneKaryaApp()
            }
        }
    }
}

@Composable
private fun StandaloneKaryaApp() {
    val viewModel: KaryaViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = KaryaDatabase.getInstance(app)
                KaryaViewModel(
                    taskRepository = TaskRepository(database.taskDao(), app),
                    aiRepository = AiAssistantRepository(),
                    webhookPrefsRepository = WebhookPreferencesRepository(app),
                    holidayPrefsRepository = HolidayPreferencesRepository(app),
                    calendarAuditClient = GoogleCalendarAuditClient()
                )
            }
        }
    )

    KaryaDashboardScreen(viewModel = viewModel)
}
