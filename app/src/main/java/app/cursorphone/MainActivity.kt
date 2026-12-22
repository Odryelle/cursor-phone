package app.cursorphone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.cursorphone.ui.AboutScreen
import app.cursorphone.ui.AppViewModel
import app.cursorphone.ui.AuthScreen
import app.cursorphone.ui.ChatListScreen
import app.cursorphone.ui.ChatScreen
import app.cursorphone.ui.CursorPhoneTheme
import app.cursorphone.work.ReplyNotifier
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* FGS всё равно стартует; без разрешения статус в шторке может не показаться */ }

    private var pendingChatId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        maybeAskNotifications()
        pendingChatId = intent?.getStringExtra(ReplyNotifier.EXTRA_CHAT_ID)
        setContent {
            CursorPhoneTheme {
                val vm: AppViewModel = viewModel()
                val auth by vm.auth.collectAsStateWithLifecycle()
                val chats by vm.chatsState.collectAsStateWithLifecycle()
                val chat by vm.chat.collectAsStateWithLifecycle()
                val nav = rememberNavController()
                val start = if (auth.hasKey) "chats" else "auth"
                val deepLinkChatId = pendingChatId

                LaunchedEffect(Unit) {
                    vm.openUrl.collectLatest { url ->
                        runCatching {
                            startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }

                LaunchedEffect(auth.hasKey, deepLinkChatId) {
                    val id = deepLinkChatId
                    if (auth.hasKey && !id.isNullOrBlank()) {
                        nav.navigate("chat/$id") {
                            launchSingleTop = true
                        }
                        pendingChatId = null
                    }
                }

                NavHost(navController = nav, startDestination = start) {
                    composable("auth") {
                        AuthScreen(state = auth, onSave = vm::saveAndCheckKey)
                        LaunchedEffect(auth.hasKey) {
                            if (auth.hasKey) {
                                nav.navigate("chats") {
                                    popUpTo("auth") { inclusive = true }
                                }
                            }
                        }
                    }
                    composable("chats") {
                        LaunchedEffect(Unit) { vm.refreshChatsTop() }
                        ChatListScreen(
                            auth = auth,
                            state = chats,
                            onRefresh = vm::refreshChats,
                            onLoadMore = vm::loadMoreChats,
                            onLoadAll = vm::loadAllChats,
                            onOpen = { id -> nav.navigate("chat/$id") },
                            onNew = {
                                vm.openNewChat()
                                nav.navigate("chat/new")
                            },
                            onAbout = { nav.navigate("about") },
                            onLogout = {
                                vm.logout()
                                nav.navigate("auth") {
                                    popUpTo("chats") { inclusive = true }
                                }
                            },
                        )
                    }
                    composable("about") {
                        AboutScreen(onBack = { nav.popBackStack() })
                    }
                    composable(
                        route = "chat/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        LaunchedEffect(id) {
                            if (id == "new") {
                                vm.openNewChat()
                            } else {
                                vm.openChat(id)
                            }
                        }
                        val onCreated: (String) -> Unit = { createdId ->
                            nav.navigate("chat/$createdId") {
                                popUpTo("chats")
                                launchSingleTop = true
                            }
                        }
                        ChatScreen(
                            state = chat,
                            onBack = { nav.popBackStack() },
                            onSend = { text, attachments ->
                                vm.send(text, attachments, onCreated)
                            },
                            onDownload = vm::downloadArtifact,
                            onRetry = { messageId -> vm.retry(messageId, onCreated) },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingChatId = intent.getStringExtra(ReplyNotifier.EXTRA_CHAT_ID)
    }

    override fun onStart() {
        super.onStart()
        AppForeground.isForeground = true
    }

    override fun onStop() {
        AppForeground.isForeground = false
        super.onStop()
    }

    private fun maybeAskNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
