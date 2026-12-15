package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.firebase.SignalingRepository
import com.example.ui.AppScreen
import com.example.ui.BeamSwitchViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.ReceiverScreen
import com.example.ui.screens.SenderFilesScreen
import com.example.ui.screens.SenderPairScreen
import com.example.ui.screens.TransferScreen
import com.example.ui.theme.BeamSwitchTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BeamSwitchRoot()
        }
    }
}

@Composable
fun BeamSwitchRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        BeamSwitchTheme(darkTheme = true) {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedAppContent(
                currentUserId = uid,
                onSignedOut = { currentUser = Firebase.auth.currentUser }
            )
        }
    }
}

@Composable
private fun AuthenticatedAppContent(
    currentUserId: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: BeamSwitchViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                BeamSwitchViewModel(
                    appContext = app.applicationContext,
                    repository = SignalingRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()

    BeamSwitchTheme(darkTheme = uiState.isDarkTheme) {
        AnimatedContent(
            targetState = uiState.currentScreen,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
            },
            label = "screen_transition"
        ) { screen ->
            when (screen) {
                AppScreen.HOME -> HomeScreen(
                    deviceName = uiState.localDeviceName,
                    isDarkTheme = uiState.isDarkTheme,
                    onToggleTheme = viewModel::toggleTheme,
                    onSendClick = viewModel::startSenderRole,
                    onReceiveClick = viewModel::startReceiverRole,
                    onHistoryClick = viewModel::openHistory,
                    onSignOutClick = {
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = onSignedOut
                        )
                    }
                )

                AppScreen.SENDER_FILES -> SenderFilesScreen(
                    uiState = uiState,
                    onAddFiles = viewModel::addPickedFiles,
                    onOpenContactsPicker = viewModel::openContactsPicker,
                    onLoadPhoneContacts = viewModel::loadPhoneContacts,
                    onContactsPermissionDenied = viewModel::onContactsPermissionDenied,
                    onImportVcfFiles = viewModel::importVcfContacts,
                    onToggleContact = viewModel::toggleContactSelection,
                    onToggleSelectAllContacts = viewModel::toggleSelectAllContacts,
                    onConfirmContacts = viewModel::confirmSelectedContacts,
                    onCloseContactsPicker = viewModel::closeContactsPicker,
                    onRemoveFile = viewModel::removeSelectedFile,
                    onClearAll = viewModel::clearSelectedFiles,
                    onContinueToPair = viewModel::proceedToSenderPairing,
                    onBack = viewModel::navigateBack
                )

                AppScreen.SENDER_PAIR -> SenderPairScreen(
                    uiState = uiState,
                    onCodeChanged = viewModel::updateSenderCodeInput,
                    onConnectClick = { viewModel.connectWithSixDigitCode() },
                    onScanQrClick = viewModel::openQrScanner,
                    onBack = viewModel::navigateBack
                )

                AppScreen.QR_SCANNER -> QrScannerScreen(
                    onQrDetected = viewModel::onQrScanned,
                    onBack = viewModel::navigateBack
                )

                AppScreen.RECEIVER_WAIT -> ReceiverScreen(
                    uiState = uiState,
                    onBack = viewModel::navigateBack
                )

                AppScreen.TRANSFER_ACTIVE -> TransferScreen(
                    uiState = uiState,
                    onCancelTransfer = viewModel::cancelActiveTransfer,
                    onDownloadFile = viewModel::downloadSingleFile,
                    onSaveAll = viewModel::saveAllReceivedFiles,
                    onOpenFile = viewModel::openReceivedFile,
                    onImportContacts = viewModel::downloadAndImportVcf,
                    onReturnHome = viewModel::returnHome
                )

                AppScreen.HISTORY -> HistoryScreen(
                    historyState = historyState,
                    onDeleteSession = viewModel::deleteSession,
                    onBack = viewModel::navigateBack
                )
            }
        }
    }
}
