package com.peppeosmio.lockate.ui.screens.invite

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.ui.composables.InfoCard
import com.peppeosmio.lockate.ui.composables.QrCode
import com.peppeosmio.lockate.ui.composables.SmallCircularProgressIndicator
import com.peppeosmio.lockate.utils.ErrorInfo
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteScreen(
    anonymousGroupInternalId: Long,
    navigateBack: () -> Unit,
    viewModel: InviteViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val now by
        produceState(Clock.System.now()) {
            while (true) {
                delay(15.seconds)
                value = Clock.System.now()
            }
        }

    LaunchedEffect(anonymousGroupInternalId) { viewModel.load(anonymousGroupInternalId) }
    LaunchedEffect(true) {
        viewModel.snackbarEvents.collect { snackbarHostState.showSnackbar(it.text) }
    }

    fun copyLink(link: String) {
        coroutineScope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("invite link", link)))
            snackbarHostState.showSnackbar("Link copied to clipboard")
        }
    }

    fun shareLink(link: String) {
        val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Join my group on Lockate: $link")
            }
        context.startActivity(Intent.createChooser(sendIntent, null))
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(state.groupName?.let { "Invite to $it" } ?: "Invite") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val phase = state.phase) {
                InvitePhase.Idle -> {
                    CreateLink(onCreate = viewModel::createLink)
                    if (state.openInvites.isNotEmpty()) {
                        OpenInvites(state.openInvites, now, onRevoke = viewModel::revoke)
                    }
                }

                InvitePhase.Creating -> {
                    SmallCircularProgressIndicator()
                    Text("Creating the link", style = MaterialTheme.typography.bodyLarge)
                }

                is InvitePhase.Ready -> {
                    val url = phase.link.toUrl()
                    LinkReady(
                        url = url,
                        expiresAt = phase.expiresAt,
                        onCopy = { copyLink(url) },
                        onShare = { shareLink(url) },
                    )
                }

                is InvitePhase.Failed -> {
                    val errorInfo = ErrorInfo.fromException(phase.exception)
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        errorInfo.title,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        errorInfo.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = viewModel::createLink) { Text("Try again") }
                    TextButton(onClick = viewModel::dismissFailure) { Text("Back") }
                }
            }
        }
    }
}

@Composable
private fun CreateLink(onCreate: () -> Unit) {
    Text(
        "Create a link and send it to the person you want to invite. They can use it within an " +
            "hour, even if your phone is off.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(modifier = Modifier.fillMaxWidth(), onClick = onCreate) {
        Icon(
            painterResource(R.drawable.baseline_link_24),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Text("Create link", modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun LinkReady(url: String, expiresAt: Instant, onCopy: () -> Unit, onShare: () -> Unit) {
    Text(
        "Send this link to the person you're inviting",
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    LinkBox(url)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onShare) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Share", modifier = Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(onClick = onCopy) {
            Icon(
                painterResource(R.drawable.outline_content_copy_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text("Copy", modifier = Modifier.padding(start = 8.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            "or let them scan it",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.weight(1f))
    }
    QrCode(text = url, description = "QR code of the invite link", size = 144.dp)
    val at =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
            .format(java.time.Instant.ofEpochMilli(expiresAt.toEpochMilliseconds()))
    Text(
        "Expires in an hour, at $at",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoCard(
        icon = ImageVector.vectorResource(R.drawable.baseline_shield_24),
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append("Whoever gets this link can join. ")
                }
                append("Send it only to the person you're inviting")
            },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The link in a tonal box, with the secret in the accent colour: it is the part that matters */
@Composable
private fun LinkBox(url: String) {
    val secretStart = url.indexOf("&s=")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(
            text =
                buildAnnotatedString {
                    append(url.substring(0, secretStart))
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                        append(url.substring(secretStart))
                    }
                },
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun OpenInvites(invites: List<OpenInvite>, now: Instant, onRevoke: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Open invites", style = MaterialTheme.typography.titleSmall)
        Text(
            "${invites.size} not used yet",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column {
            invites.forEachIndexed { index, invite ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(invite.madeBy) },
                    supportingContent = { Text(expiresInText(invite.expiresAt - now)) },
                    trailingContent = {
                        TextButton(onClick = { onRevoke(invite.lookupId) }) { Text("Revoke") }
                    },
                )
            }
        }
    }
}
