package com.peppeosmio.lockate.ui.screens.join_anonymous_group

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.ServerUrl
import com.peppeosmio.lockate.service.invite.LinkInvitePreview
import com.peppeosmio.lockate.ui.composables.ErrorDialog
import com.peppeosmio.lockate.ui.composables.FormField
import com.peppeosmio.lockate.ui.composables.InfoCard
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun JoinAnonymousGroupScreen(
    link: String?,
    navigateBack: () -> Unit,
    navigateToHome: () -> Unit,
    navigateToAddServer: (NewServerInvite) -> Unit,
    viewModel: JoinAnonymousGroupViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(link) { viewModel.load(link) }
    LaunchedEffect(true) {
        viewModel.snackbarEvents.collect { message ->
            if (message.errorInfo != null) {
                viewModel.showErrorDialog(message)
            } else {
                snackbarHostState.showSnackbar(message = message.text, withDismissAction = true)
            }
        }
    }
    LaunchedEffect(true) { viewModel.navigateHomeEvents.collect { navigateToHome() } }
    LaunchedEffect(true) { viewModel.addServerEvents.collect { navigateToAddServer(it) } }

    state.dialogError?.let { ErrorDialog(it, onDismiss = viewModel::hideErrorDialog) }

    // Google's scanner: its own screen, so the app needs no camera permission
    fun scan() {
        val options =
            GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { barcode -> barcode.rawValue?.let(viewModel::onLinkText) }
            .addOnFailureListener { viewModel.onScanFailed() }
    }

    fun paste() {
        scope.launch {
            val text =
                clipboard
                    .getClipEntry()
                    ?.clipData
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
            if (text.isNullOrBlank()) viewModel.onPasteFailed() else viewModel.onLinkText(text)
        }
    }

    when (state.stage) {
        JoinStage.Joining -> {
            BackHandler { viewModel.cancelJoin() }
            Joining(state.preview?.groupName.orEmpty(), onCancel = viewModel::cancelJoin)
        }
        JoinStage.Confirming ->
            Confirm(
                state = state,
                preview = state.preview!!,
                snackbarHostState = snackbarHostState,
                navigateBack = navigateBack,
                viewModel = viewModel,
            )
        else ->
            PasteOrScan(
                state = state,
                snackbarHostState = snackbarHostState,
                navigateBack = navigateBack,
                onPaste = ::paste,
                onScan = ::scan,
            )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasteOrScan(
    state: JoinAnonymousGroupState,
    snackbarHostState: SnackbarHostState,
    navigateBack: () -> Unit,
    onPaste: () -> Unit,
    onScan: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Join a group") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Ask someone in the group for an invite link and tap it. If it doesn't open " +
                    "Lockate, copy their message and paste it here. If you're together, scan " +
                    "the QR code on their phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.linkGone) LinkGoneCard()
            val busy = state.stage == JoinStage.Reading
            Button(modifier = Modifier.fillMaxWidth(), onClick = onPaste, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                    Text("Reading the invite…")
                } else {
                    Icon(
                        painterResource(R.drawable.outline_content_copy_24),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Paste link")
                }
            }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onScan, enabled = !busy) {
                Icon(
                    painterResource(R.drawable.baseline_qr_code_scanner_24),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Scan QR code")
            }
            ExampleCard()
        }
    }
}

@Composable
private fun LinkGoneCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("This link doesn't work anymore", style = MaterialTheme.typography.titleSmall)
            Text(
                "Links last an hour and work once: this one has expired, was already used, or " +
                    "was revoked. Ask for a new link.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ExampleCard() {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "What an invite looks like",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    "Join my group on Lockate: https://join.lockate.org/#server=lockate.example.org&s=Kq3vT0…",
                    modifier = Modifier.padding(12.dp),
                    style =
                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Confirm(
    state: JoinAnonymousGroupState,
    preview: LinkInvitePreview,
    snackbarHostState: SnackbarHostState,
    navigateBack: () -> Unit,
    viewModel: JoinAnonymousGroupViewModel,
) {
    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        // the scaffold already pads for the navigation bar, which the keyboard covers
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MemberAvatar(name = preview.groupName, memberId = preview.groupId, size = 72.dp)
            Text(
                buildAnnotatedString {
                    append("Join ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(preview.groupName) }
                    append("?")
                },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                "${preview.inviterName} invited you · on " +
                    (ServerUrl.host(preview.server) ?: preview.server),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            FormField(
                value = state.memberNameText,
                onValueChange = viewModel::setUserNameText,
                label = "Your name in this group",
                supportingText = "The others see this name. Only the group can read it.",
                errorText = state.memberNameError,
            )
            InfoCard(
                icon = Icons.Outlined.LocationOn,
                text =
                    "Once you join, the members of ${preview.groupName} see where you are " +
                        "whenever you share your location with them.",
            )
            Button(modifier = Modifier.fillMaxWidth(), onClick = viewModel::join) {
                Text("Join ${preview.groupName}")
            }
            TextButton(onClick = navigateBack) { Text("Not now") }
        }
    }
}

/** The phone is joining: a full screen with a way out */
@Composable
private fun Joining(groupName: String, onCancel: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            IconButton(modifier = Modifier.padding(4.dp), onClick = onCancel) {
                Icon(Icons.Default.Close, contentDescription = "Cancel joining")
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.size(48.dp))
                CircularProgressIndicator(modifier = Modifier.size(56.dp), strokeWidth = 5.dp)
                Spacer(Modifier.size(32.dp))
                Text(
                    "Joining $groupName",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
            }
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}
