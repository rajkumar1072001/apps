package com.example.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.NotificationLog
import com.example.data.ReminderItem
import com.example.data.SavePingRepository
import com.example.data.SavingsEntry
import com.example.data.UiState
import com.example.data.UserSettings
import com.example.receiver.ReminderScheduler
import com.example.service.SavePingNotificationListener
import com.example.service.SpeechHelper
import com.example.ui.auth.signOut
import com.example.ui.components.EmptyStateBlock
import com.example.ui.screens.AlertNoteSheet
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReminderEditorSheet
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SavingEntrySheet
import com.example.ui.screens.SavingsScreen
import com.example.ui.screens.SettingsSheet
import com.google.firebase.firestore.FirebaseFirestore

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavePingMainApp(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SavePingViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                SavePingViewModel(
                    repository = SavePingRepository(db),
                    currentUserId = currentUserId,
                    displayNameFallback = userDisplayName,
                    appContext = app,
                )
            }
        },
    )

    val speechHelper = remember(context) { SpeechHelper(context) }
    DisposableEffect(speechHelper) {
        onDispose { speechHelper.release() }
    }

    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val savingsState by viewModel.savingsState.collectAsStateWithLifecycle()
    val remindersState by viewModel.remindersState.collectAsStateWithLifecycle()
    val alertsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val speakingId by speechHelper.speakingId.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var listenerGranted by remember { mutableStateOf(SavePingNotificationListener.isPermissionGranted(context)) }
    var notificationPermGranted by remember { mutableStateOf(ReminderScheduler.hasNotificationPermission(context)) }

    // Modal sheet state
    var showSavingSheet by remember { mutableStateOf(false) }
    var editingSaving by remember { mutableStateOf<SavingsEntry?>(null) }
    var showReminderSheet by remember { mutableStateOf(false) }
    var editingReminder by remember { mutableStateOf<ReminderItem?>(null) }
    var showNoteSheet by remember { mutableStateOf(false) }
    var noteTargetAlert by remember { mutableStateOf<NotificationLog?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationPermGranted = granted
    }

    // Re-check permissions & drain offline alert queue when returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerGranted = SavePingNotificationListener.isPermissionGranted(context)
                notificationPermGranted = ReminderScheduler.hasNotificationPermission(context)
                viewModel.syncPendingAlerts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        ReminderScheduler.ensureChannels(context)
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val tabs = listOf(
        NavTab(stringResource(R.string.nav_home), Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
        NavTab(stringResource(R.string.nav_savings), Icons.Rounded.Savings, Icons.Outlined.Savings, "nav_savings"),
        NavTab(stringResource(R.string.nav_alerts), Icons.Rounded.Notifications, Icons.Outlined.Notifications, "nav_alerts"),
        NavTab(stringResource(R.string.nav_reminders), Icons.Rounded.Schedule, Icons.Outlined.Schedule, "nav_reminders"),
    )

    val settings = (settingsState as? UiState.Success)?.data
        ?: UserSettings(userId = currentUserId, displayName = userDisplayName)
    val savings = (savingsState as? UiState.Success)?.data.orEmpty()
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()
    val alerts = (alertsState as? UiState.Success)?.data.orEmpty()
    val sevenDayBars = remember(savings) { viewModel.buildSevenDayBars(savings) }

    val isLoading = settingsState is UiState.Loading || savingsState is UiState.Loading ||
        remindersState is UiState.Loading || alertsState is UiState.Loading
    val errorMessage = listOfNotNull(
        (settingsState as? UiState.Error)?.message,
        (savingsState as? UiState.Error)?.message,
        (remindersState as? UiState.Error)?.message,
        (alertsState as? UiState.Error)?.message,
    ).firstOrNull()

    val openListenerSettings = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }
    val requestNotifPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                context.startActivity(intent)
            }
        }
    }
    val readAlertAloud: (NotificationLog) -> Unit = { alert ->
        val spoken = buildString {
            append(alert.appName)
            append(". ")
            if (alert.title.isNotBlank()) append("${alert.title}. ")
            if (alert.body.isNotBlank()) append(alert.body)
            if (alert.userNote.isNotBlank()) append(". Note: ${alert.userNote}")
        }
        speechHelper.speak(alert.id, spoken, settings.speechLanguage)
        if (speakingId != alert.id) {
            viewModel.markReadAloud(alert)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        NavigationRailItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = {
                                Icon(
                                    imageVector = if (selectedTab == index) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag(tab.testTag),
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    CenterAlignedTopAppBar(
                        title = {
                            Text(
                                text = when (selectedTab) {
                                    0 -> stringResource(R.string.app_name)
                                    1 -> stringResource(R.string.nav_savings)
                                    2 -> "Notification Reader"
                                    else -> stringResource(R.string.nav_reminders)
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        actions = {
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.action_settings),
                                )
                            }
                        },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 3.dp,
                        ) {
                            tabs.forEachIndexed { index, tab ->
                                NavigationBarItem(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    icon = {
                                        Icon(
                                            imageVector = if (selectedTab == index) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    FloatingActionButton(
                        onClick = {
                            when (selectedTab) {
                                2 -> {
                                    noteTargetAlert = null
                                    showNoteSheet = true
                                }
                                3 -> {
                                    editingReminder = null
                                    showReminderSheet = true
                                }
                                else -> {
                                    editingSaving = null
                                    showSavingSheet = true
                                }
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("primary_fab"),
                    ) {
                        Icon(
                            imageVector = if (selectedTab == 2) Icons.Rounded.EditNote else Icons.Rounded.Add,
                            contentDescription = when (selectedTab) {
                                2 -> stringResource(R.string.action_add_note)
                                3 -> stringResource(R.string.action_add_reminder)
                                else -> stringResource(R.string.action_add_saving)
                            },
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp),
                    ) {
                        when {
                            isLoading -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            errorMessage != null -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EmptyStateBlock(
                                        title = "Couldn't sync data",
                                        subtitle = errorMessage,
                                    )
                                }
                            }
                            else -> {
                                when (selectedTab) {
                                    0 -> HomeScreen(
                                        settings = settings,
                                        savings = savings,
                                        reminders = reminders,
                                        alerts = alerts,
                                        sevenDayBars = sevenDayBars,
                                        speakingId = speakingId,
                                        onQuickSave = { viewModel.quickSave(it) },
                                        onOpenAddSaving = {
                                            editingSaving = null
                                            showSavingSheet = true
                                        },
                                        onNavigateTab = { selectedTab = it },
                                        onReadAloud = readAlertAloud,
                                        onWriteNote = {
                                            noteTargetAlert = it
                                            showNoteSheet = true
                                        },
                                        onLogAlertAmount = { viewModel.logAlertToSavings(it) },
                                        onMarkReminderDone = { viewModel.markReminderDone(it) },
                                    )
                                    1 -> SavingsScreen(
                                        settings = settings,
                                        entries = savings,
                                        sevenDayBars = sevenDayBars,
                                        onAddSaving = {
                                            editingSaving = null
                                            showSavingSheet = true
                                        },
                                        onEditSaving = {
                                            editingSaving = it
                                            showSavingSheet = true
                                        },
                                        onDeleteSaving = { viewModel.deleteEntry(it) },
                                    )
                                    2 -> AlertsScreen(
                                        settings = settings,
                                        alerts = alerts,
                                        listenerGranted = listenerGranted,
                                        speakingId = speakingId,
                                        onOpenListenerSettings = { openListenerSettings() },
                                        onToggleAutoRead = { viewModel.toggleAutoRead(it) },
                                        onSendTestNotification = {
                                            if (!notificationPermGranted) requestNotifPermission()
                                            viewModel.sendTestInteractiveNotification()
                                        },
                                        onReadAloud = readAlertAloud,
                                        onWriteNote = {
                                            noteTargetAlert = it
                                            showNoteSheet = true
                                        },
                                        onLogToSavings = { viewModel.logAlertToSavings(it) },
                                        onDeleteAlert = { viewModel.deleteAlert(it) },
                                        onAddManualNote = {
                                            noteTargetAlert = null
                                            showNoteSheet = true
                                        },
                                    )
                                    3 -> RemindersScreen(
                                        reminders = reminders,
                                        notificationPermissionGranted = notificationPermGranted,
                                        onRequestNotificationPermission = { requestNotifPermission() },
                                        onAddReminder = {
                                            editingReminder = null
                                            showReminderSheet = true
                                        },
                                        onEditReminder = {
                                            editingReminder = it
                                            showReminderSheet = true
                                        },
                                        onToggleReminder = { item, enabled ->
                                            viewModel.toggleReminder(item, enabled)
                                        },
                                        onRingNow = {
                                            if (!notificationPermGranted) requestNotifPermission()
                                            viewModel.ringReminderNow(it)
                                        },
                                        onMarkDone = { viewModel.markReminderDone(it) },
                                        onDeleteReminder = { viewModel.deleteReminder(it) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSavingSheet) {
        SavingEntrySheet(
            editing = editingSaving,
            currencySymbol = settings.currencySymbol,
            onDismiss = { showSavingSheet = false },
            onConfirm = { amount, category, note, dateKey ->
                viewModel.saveEntry(editingSaving?.id, amount, category, note, dateKey)
                showSavingSheet = false
            },
        )
    }

    if (showReminderSheet) {
        ReminderEditorSheet(
            editing = editingReminder,
            onDismiss = { showReminderSheet = false },
            onConfirm = { title, message, category, hour, minute, enabled, allowReply, daysMask ->
                viewModel.saveReminder(
                    editingReminder?.id, title, message, category, hour, minute, enabled, allowReply, daysMask,
                )
                showReminderSheet = false
            },
        )
    }

    if (showNoteSheet) {
        AlertNoteSheet(
            alert = noteTargetAlert,
            onDismiss = { showNoteSheet = false },
            onSaveExisting = { alert, note, sendReply ->
                viewModel.saveAlertNote(alert, note, sendReply)
                showNoteSheet = false
            },
            onCreateManual = { title, note, amt ->
                viewModel.addManualNote(title, note, amt)
                showNoteSheet = false
            },
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            settings = settings,
            userEmail = userEmail,
            onDismiss = { showSettingsSheet = false },
            onSave = { name, daily, monthly, sym, lang, autoRead, upiOnly ->
                viewModel.updateSettings(name, daily, monthly, sym, lang, autoRead, upiOnly)
                showSettingsSheet = false
            },
            onSignOut = {
                showSettingsSheet = false
                speechHelper.stop()
                signOut(credentialManager, scope)
            },
        )
    }
}
