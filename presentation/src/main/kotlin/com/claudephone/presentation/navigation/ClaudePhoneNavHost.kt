package com.claudephone.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.claudephone.presentation.screen.chat.ChatScreen
import com.claudephone.presentation.screen.conversations.ConversationListScreen
import com.claudephone.presentation.screen.settings.SettingsScreen

@Composable
fun ClaudePhoneNavHost(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = ConversationList
    ) {
        composable<ConversationList> {
            ConversationListScreen(
                onNavigateToChat = { id ->
                    navController.navigate(Chat(conversationId = id))
                },
                onNavigateToSettings = {
                    navController.navigate(Settings)
                }
            )
        }

        composable<Chat> { backStackEntry ->
            val route = backStackEntry.toRoute<Chat>()
            ChatScreen(
                conversationId = route.conversationId,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<Settings> {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
