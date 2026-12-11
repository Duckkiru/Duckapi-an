package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.AppRepository
import com.example.data.local.AppSettings
import com.example.data.local.SessionPreferences
import com.example.data.local.VietChatDatabase
import com.example.domain.TtsManager
import com.example.ui.admin.AdminScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.theme.VietChatTheme
import kotlinx.coroutines.launch

private const val ROUTE_CHAT = "chat"
private const val ROUTE_ADMIN = "admin"

class MainActivity : ComponentActivity() {
    private lateinit var repository: AppRepository
    private lateinit var ttsManager: TtsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val db = VietChatDatabase.getInstance(applicationContext)
        val prefs = SessionPreferences(applicationContext)
        repository = AppRepository(db, prefs)
        ttsManager = TtsManager(applicationContext)

        setContent {
            val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

            LaunchedEffect(Unit) {
                repository.ensureSeeded()
            }

            VietChatTheme(darkTheme = settings.darkMode) {
                val effectiveUserId = when {
                    !settings.signedInUserId.isNullOrBlank() -> settings.signedInUserId
                    !settings.explicitlySignedOut -> AppRepository.DIRECT_GUEST_USER_ID
                    else -> null
                }
                VietChatAppRoot(
                    signedInUserId = effectiveUserId,
                    repository = repository,
                    ttsManager = ttsManager
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::ttsManager.isInitialized) {
            ttsManager.shutdown()
        }
    }
}

@Composable
private fun VietChatAppRoot(
    signedInUserId: String?,
    repository: AppRepository,
    ttsManager: TtsManager
) {
    val scope = rememberCoroutineScope()

    if (signedInUserId.isNullOrBlank()) {
        AuthScreen(
            onEnterNoLoginMode = {
                scope.launch { repository.enterDirectNoLoginMode() }
            },
            onSignInAdmin = {
                scope.launch { repository.signInAs(AppRepository.ADMIN_USER_ID) }
            },
            onSignInStandardUser = {
                scope.launch { repository.signInAs(AppRepository.STANDARD_USER_ID) }
            }
        )
    } else {
        key(signedInUserId) {
            val navController = rememberNavController()
            val chatViewModel: ChatViewModel = viewModel(
                key = "chat_$signedInUserId",
                factory = ChatViewModel.factory(signedInUserId, repository, ttsManager)
            )

            NavHost(
                navController = navController,
                startDestination = ROUTE_CHAT
            ) {
                composable(ROUTE_CHAT) {
                    ChatScreen(
                        viewModel = chatViewModel,
                        onOpenAdmin = { navController.navigate(ROUTE_ADMIN) },
                        onSignOut = {
                            ttsManager.stop()
                            scope.launch { repository.signOut() }
                        }
                    )
                }

                composable(ROUTE_ADMIN) {
                    val adminViewModel: AdminViewModel = viewModel(
                        key = "admin_$signedInUserId",
                        factory = AdminViewModel.factory(signedInUserId, repository)
                    )
                    AdminScreen(
                        viewModel = adminViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
