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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
    val resources = LocalResources.current
    val now by
        produceState(Clock.System.now()) {
            while (true) {
                delay(15.seconds)
                value = Clock.System.now()
            }
        }

    LaunchedEffect(anonymousGroupInternalId) { viewModel.load(anonymousGroupInternalId) }
    LaunchedEffect(true) {
        viewModel.snackbarEvents.collect {
            snackbarHostState.showSnackbar(it.text.resolve(context))
        }
    }

    val linkCopied = stringResource(R.string.groups_invite_link_copied)

    fun copyLink(link: String) {
        coroutineScope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("invite link", link)))
            snackbarHostState.showSnackbar(linkCopied)
        }
    }

    fun shareLink(link: String) {
        val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    resources.getString(R.string.groups_invite_message, link),
                )
            }
        context.startActivity(Intent.createChooser(sendIntent, null))
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.groupName?.let { stringResource(R.string.groups_invite_title, it) }
                            ?: stringResource(R.string.groups_invite_title_plain)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.common_close),
                        )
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
                    Text(
                        stringResource(R.string.groups_invite_creating),
                        style = MaterialTheme.typography.bodyLarge,
                    )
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
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        errorInfo.title.asString(),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        errorInfo.body.asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = viewModel::createLink) {
                        Text(stringResource(R.string.common_try_again))
                    }
                    TextButton(onClick = viewModel::dismissFailure) {
                        Text(stringResource(R.string.common_back))
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateLink(onCreate: () -> Unit) {
    Text(
        stringResource(R.string.groups_invite_create_intro),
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
        Text(
            stringResource(R.string.groups_invite_create),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun LinkReady(url: String, expiresAt: Instant, onCopy: () -> Unit, onShare: () -> Unit) {
    Text(
        stringResource(R.string.groups_invite_send_prompt),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    LinkBox(url)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onShare) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.groups_invite_share),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        FilledTonalButton(onClick = onCopy) {
            Icon(
                painterResource(R.drawable.outline_content_copy_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.groups_invite_copy),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            stringResource(R.string.groups_invite_or_scan),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.weight(1f))
    }
    QrCode(
        text = url,
        description = stringResource(R.string.groups_invite_qr_description),
        size = 144.dp,
    )
    val at =
        java.time.Instant.ofEpochMilli(expiresAt.toEpochMilliseconds())
            .atZone(ZoneId.systemDefault())
    Text(
        pluralStringResource(
            R.plurals.groups_invite_expires_at,
            at.hour,
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(at),
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoCard(
        icon = ImageVector.vectorResource(R.drawable.baseline_shield_24),
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(stringResource(R.string.groups_invite_warning_bold))
                }
                append(" ")
                append(stringResource(R.string.groups_invite_warning))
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
        Text(
            stringResource(R.string.groups_invite_open_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            pluralStringResource(R.plurals.groups_invite_open_count, invites.size, invites.size),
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
                    headlineContent = { Text(invite.madeBy.asString()) },
                    supportingContent = { Text(expiresInText(invite.expiresAt - now).asString()) },
                    trailingContent = {
                        TextButton(onClick = { onRevoke(invite.lookupId) }) {
                            Text(stringResource(R.string.groups_invite_revoke))
                        }
                    },
                )
            }
        }
    }
}
