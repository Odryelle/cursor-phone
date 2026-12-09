package app.cursorphone.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.cursorphone.BuildConfig

private val SoftCard = RoundedCornerShape(22.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("О программе", "Справка", "Изменения")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("О программе", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(title) },
                    )
                }
            }
            when (tab) {
                0 -> AboutTab()
                1 -> HelpTab()
                else -> ChangelogTab()
            }
        }
    }
}

@Composable
private fun AboutTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoCard {
                Text("Cursor Phone", fontWeight = FontWeight.SemiBold)
                Text(
                    "Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    AppDocs.SHORT_ABOUT,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item {
            val uriHandler = LocalUriHandler.current
            InfoCard {
                Text(AppDocs.ABOUT_AUTHOR_LABEL, fontWeight = FontWeight.SemiBold)
                Text(
                    AppDocs.ABOUT_AUTHOR_NAME,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clickable { uriHandler.openUri(AppDocs.ABOUT_AUTHOR_URL) },
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        item {
            InfoCard {
                Text("Вход", fontWeight = FontWeight.SemiBold)
                Text(
                    AppDocs.ABOUT_LOGIN,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun HelpTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(AppDocs.helpSections) { (title, body) ->
            if (title == "VPN") {
                VpnHelpCard()
            } else {
                InfoCard {
                    Text(title, fontWeight = FontWeight.SemiBold)
                    Text(
                        body,
                        modifier = Modifier.padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun VpnHelpCard() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    InfoCard {
        Text("VPN", fontWeight = FontWeight.SemiBold)
        Text(
            AppDocs.vpnHelpBefore,
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AppDocs.vpnHosts.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            clipboard.setText(AnnotatedString(item.host))
                            Toast
                                .makeText(context, "Скопировано: ${item.host}", Toast.LENGTH_SHORT)
                                .show()
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.host,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(item.host))
                            Toast
                                .makeText(context, "Скопировано: ${item.host}", Toast.LENGTH_SHORT)
                                .show()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Копировать ${item.host}",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        Text(
            AppDocs.vpnHelpAfter,
            modifier = Modifier.padding(top = 10.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ChangelogTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(AppDocs.changelog) { entry ->
            InfoCard {
                Text(
                    "${entry.version} · ${entry.date}",
                    fontWeight = FontWeight.SemiBold,
                )
                ChangeBlock("Добавлено", entry.added)
                ChangeBlock("Исправлено", entry.fixed)
                ChangeBlock("Изменено", entry.changed)
            }
        }
    }
}

@Composable
private fun ChangeBlock(title: String, lines: List<String>) {
    if (lines.isEmpty()) return
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
    lines.forEach { line ->
        Text("• $line", modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SoftCard,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = { content() },
        )
    }
}
