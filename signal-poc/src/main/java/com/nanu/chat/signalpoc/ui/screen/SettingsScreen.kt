package com.nanu.chat.signalpoc.ui.screen

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.BuildConfig
import com.nanu.chat.signalpoc.data.AvatarStore
import com.nanu.chat.signalpoc.net.DeviceInfo
import com.nanu.chat.signalpoc.ui.component.BottomTab
import com.nanu.chat.signalpoc.ui.component.ChangePasswordDialog
import com.nanu.chat.signalpoc.ui.component.FullScreenAvatar
import com.nanu.chat.signalpoc.ui.component.NanuBottomBar
import com.nanu.chat.signalpoc.ui.component.OpenBackupDocument
import com.nanu.chat.signalpoc.ui.component.QrCodeCanvas
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.component.WallpaperPickerDialog
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.ChatTheme
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import kotlinx.coroutines.delay
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import com.nanu.chat.signalpoc.ui.theme.WaAccent
import com.nanu.chat.signalpoc.ui.util.loadAvatarBytes
import com.nanu.chat.signalpoc.ui.util.restartApp
import com.nanu.chat.signalpoc.ui.vm.SettingsEvent
import com.nanu.chat.signalpoc.ui.vm.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings tab, laid out like WhatsApp's: a tappable profile header followed by
 * grouped rows (Privacy, Chats, Notifications, Storage and data, About). Every
 * row keeps the existing behaviour; only the presentation changed.
 */
/** Top-level settings categories, mirroring WhatsApp's menu → sub-menu layout. */
private enum class SettingsSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    Account("Account", "Security, profile and server", Icons.Filled.Person),
    Devices("Linked devices", "Manage devices signed in to your account", Icons.Filled.Devices),
    Privacy("Privacy", "Read receipts, online status", Icons.Filled.Lock),
    Chats("Chats", "Theme, wallpaper and backup", Icons.Filled.Palette),
    Notifications("Notifications", "Message tone and alerts", Icons.Filled.Notifications),
    Storage("Storage and data", "Auto-download and backups", Icons.Filled.Storage),
    About("About", "Version, licenses and encryption", Icons.Filled.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    avatars: AvatarStore,
    onOpenChats: () -> Unit,
    onOpenCalls: () -> Unit,
    onSignedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signedOut by viewModel.signedOut.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val wallpaper by viewModel.wallpaper.collectAsStateWithLifecycle()
    val customWallpaper by viewModel.customWallpaper.collectAsStateWithLifecycle()
    val wallpaperAmoled by viewModel.wallpaperAmoled.collectAsStateWithLifecycle()
    val chatTheme by viewModel.chatTheme.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showWallpaperPicker by remember { mutableStateOf(false) }
    var showAvatar by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showChatThemePicker by remember { mutableStateOf(false) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showAutoDownloadPicker by remember { mutableStateOf(false) }
    var showAppLockTimeout by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // Which sub-page is open, or null for the top-level menu.
    var openSection by remember { mutableStateOf<SettingsSection?>(null) }
    var legalOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = openSection != null && !legalOpen) { openSection = null }
    BackHandler(enabled = legalOpen) { legalOpen = false }
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val devicesLoading by viewModel.devicesLoading.collectAsStateWithLifecycle()
    val pairing by viewModel.pairing.collectAsStateWithLifecycle()
    var pendingRemoveDevice by remember { mutableStateOf<DeviceInfo?>(null) }
    var showPairingDialog by remember { mutableStateOf(false) }
    LaunchedEffect(openSection) {
        if (openSection == SettingsSection.Devices) viewModel.loadDevices()
    }

    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    val notificationTone by viewModel.notificationTone.collectAsStateWithLifecycle()

    // The system ringtone picker is the only reliable way to reach the built-in
    // notification sounds; the chosen URI is applied to a tone-derived channel.
    val ringtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) {
            return@rememberLauncherForActivityResult
        }
        val picked = result.data
            ?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        viewModel.setNotificationTone(picked?.toString())
    }

    val openTonePicker: () -> Unit = {
        val current = notificationTone
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Notification tone")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        }
        runCatching { ringtonePicker.launch(intent) }.onFailure {
            Toast.makeText(
                context,
                "This device has no ringtone picker",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var restorePassword by remember { mutableStateOf("") }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { loadAvatarBytes(context, uri) }
            if (bytes == null) {
                Toast.makeText(context, "Could not read that image", Toast.LENGTH_SHORT).show()
            } else {
                viewModel.setAvatar(bytes)
            }
        }
    }

    // "Restore backup" must land the picker inside the backup folder instead of
    // making the user walk the Downloads tree. EXTRA_INITIAL_URI takes a
    // document URI from the external storage provider.
    val backupFolderUri = remember { viewModel.backupFolderDocumentUri() }
    val restorePicker = rememberLauncherForActivityResult(
        OpenBackupDocument(backupFolderUri)
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            Toast.makeText(context, "Could not read that file", Toast.LENGTH_SHORT).show()
        } else {
            restoreBytes = bytes
            restorePassword = ""
            showRestoreDialog = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.Info ->
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()

                SettingsEvent.RestoreStaged -> {
                    Toast.makeText(context, "Backup restored. Restarting…", Toast.LENGTH_LONG).show()
                    restartApp(context)
                }
            }
        }
    }
    LaunchedEffect(signedOut) { if (signedOut) onSignedOut() }

    // Case-insensitive filter over each row's visible text.
    fun show(vararg texts: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return texts.any { it.contains(needle, ignoreCase = true) }
    }

    // The production build ships with a fixed server and must never expose the
    // backend address in the UI.
    val isProdFlavor = BuildConfig.FLAVOR == "prod"

    // One-line summary of the auto-download policy for the settings row, e.g.
    // "Wi-Fi, Roaming". All off is the default.
    val autoDownloadSummary = buildList {
        if (state.autoDownloadWifi) add("Wi-Fi")
        if (state.autoDownloadMobile) add("Mobile data")
        if (state.autoDownloadRoaming) add("Roaming")
    }.joinToString(", ").ifBlank { "Off" }

    val showProfile = show("Profile", state.username, "profile picture")
    val showPrivacy = show("Privacy", "Read receipts", "Online status", "App lock", "Lock after")
    val showChats = show(
        "Chats", "Theme", "Chat theme", "Chat wallpaper", "Media upload quality",
        "Chat backup", "Restore backup"
    )
    val showNotifications = show(
        "Notifications", "Notifications are", "Notification tone", "Vibration"
    )
    val showStorage = show(
        "Storage and data", "Download from server", "Daily backup",
        "Last backup", "Media auto-download"
    ) || (!isProdFlavor && show("Server", state.serverUrl))
    val showAbout = show("About", "Version", "Open-source licenses", "End-to-end encrypted", "Sign out")

    if (legalOpen) {
        LegalScreen(onBack = { legalOpen = false })
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // The existing Settings backdrop now spans the whole screen instead of
        // only the profile header, so the glass cards and bars float over it.
        CompositionLocalProvider(
            com.nanu.chat.signalpoc.ui.theme.LocalWallpaperPreset provides
                com.nanu.chat.signalpoc.ui.theme.WallpaperPreset.Default,
            com.nanu.chat.signalpoc.ui.theme.LocalWallpaperImage provides null
        ) {
            com.nanu.chat.signalpoc.ui.signal.bubble.ChatWallpaper(Modifier.matchParentSize())
        }
        // Gentle depth wash: brightens the top like light falling on glass and
        // deepens the bottom so the floating surfaces read as layered.
        val glassDark = LocalNanuPalette.current.isDark
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (glassDark) Color.White.copy(alpha = 0.06f)
                            else Color.White.copy(alpha = 0.22f),
                            Color.Transparent,
                            if (glassDark) Color.Black.copy(alpha = 0.28f)
                            else Color.Black.copy(alpha = 0.12f)
                        )
                    )
                )
        )
        Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            val barShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(12.dp, barShape, clip = false)
                    .clip(barShape)
                    .background(glassFillBrush())
                    .border(BorderStroke(1.dp, glassBorderBrush()), barShape)
            ) {
                TopAppBar(
                navigationIcon = {
                    if (openSection != null) {
                        IconButton(onClick = { openSection = null; query = "" }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MistMuted
                            )
                        }
                    } else if (searchOpen) {
                        IconButton(onClick = { searchOpen = false; query = "" }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Close search",
                                tint = MistMuted
                            )
                        }
                    }
                },
                title = {
                    if (searchOpen) {
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(Mint),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Search settings",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MistMuted
                                    )
                                }
                                inner()
                            }
                        )
                    } else {
                        Text(
                            text = openSection?.title ?: "Settings",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 22.sp
                            )
                        )
                    }
                },
                actions = {
                    if (searchOpen) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, "Clear search", tint = MistMuted)
                            }
                        }
                    } else if (openSection == null) {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Filled.Search, "Search settings", tint = MistMuted)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
            }
        },
        bottomBar = {
            NanuBottomBar(
                selected = BottomTab.SETTINGS,
                onSelect = { tab ->
                    when (tab) {
                        BottomTab.CHATS -> onOpenChats()
                        BottomTab.CALLS -> onOpenCalls()
                        BottomTab.SETTINGS -> Unit
                    }
                },
                glass = true
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            if (openSection == null && showProfile) {
                item {
                    ProfileHeader(
                        username = state.username,
                        userId = state.userId,
                        avatars = avatars,
                        onOpenAvatar = { showAvatar = true },
                        onChangePhoto = {
                            avatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }
            }

            // Top-level menu: one rounded card per category, opening a sub-page.
            if (openSection == null) {
                SettingsSection.entries.forEach { section ->
                    if (show(section.title, section.subtitle)) {
                        item {
                            SettingsGroup(modifier = Modifier.padding(top = 10.dp)) {
                                SettingsRow(
                                    icon = section.icon,
                                    title = section.title,
                                    subtitle = section.subtitle,
                                    onClick = { openSection = section }
                                )
                            }
                        }
                    }
                }
            }

            if (openSection == SettingsSection.Account) {
                item { SettingsGroupHeader("Profile") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.Person,
                            title = "Username",
                            subtitle = "@" + state.username.ifBlank { "you" },
                            trailing = {}
                        )
                        if (!isProdFlavor) {
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Cloud,
                                title = "Server",
                                subtitle = state.serverUrl.ifBlank { "Not configured" },
                                trailing = {}
                            )
                        }
                    }
                }
                item { SettingsGroupHeader("Security") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.Password,
                            title = "Change password",
                            subtitle = "Verify your current password and choose a new one",
                            onClick = { showChangePassword = true }
                        )
                    }
                }
                item { SettingsGroupHeader("Session") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        SettingsRow(
                            icon = Icons.AutoMirrored.Filled.ExitToApp,
                            iconTint = Coral,
                            title = "Sign out",
                            subtitle = null,
                            onClick = viewModel::signOut,
                            trailing = {}
                        )
                    }
                }
            }

            if (openSection == SettingsSection.Devices) {
                if (state.isPrimaryDevice) {
                    item { SettingsGroupHeader("Link a device") }
                    item {
                        SettingsGroup(modifier = Modifier.padding(bottom = 14.dp)) {
                            SettingsRow(
                                icon = Icons.Filled.Devices,
                                iconTint = Mint,
                                title = "Link a device",
                                subtitle = "Show a QR code for another phone to scan and link this account",
                                onClick = {
                                    showPairingDialog = true
                                    viewModel.startPairing()
                                },
                                trailing = { ActionLabel("Link") }
                            )
                        }
                    }
                }
                item { SettingsGroupHeader("Linked devices") }
                item {
                    SettingsGroup {
                        if (devices.isEmpty()) {
                            SettingsRow(
                                icon = Icons.Filled.Devices,
                                title = if (devicesLoading) "Loading devices…" else "No linked devices",
                                subtitle = if (devicesLoading) null else "Pull back and reopen to refresh",
                                trailing = {}
                            )
                        } else {
                            devices.forEachIndexed { index, device ->
                                if (index > 0) SettingsDivider()
                                val activeText = when {
                                    device.online -> "Online"
                                    device.lastSeenAt != null && device.lastSeenAt > 0 ->
                                        "Last active " + SimpleDateFormat(
                                            "d MMM, HH:mm", Locale.getDefault()
                                        ).format(Date(device.lastSeenAt * 1000))
                                    else -> "Offline"
                                }
                                SettingsRow(
                                    icon = Icons.Filled.Devices,
                                    title = device.deviceName.ifBlank {
                                        if (device.current) "This device" else "Android device"
                                    },
                                    subtitle = activeText,
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (device.isPrimary) {
                                                Text(
                                                    text = "Primary",
                                                    color = Mint,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                if (device.current) Spacer(Modifier.width(8.dp))
                                            }
                                            if (device.current) {
                                                Text(
                                                    text = "Current",
                                                    color = if (device.isPrimary) Mint else MistMuted,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (device.isPrimary) FontWeight.Medium else FontWeight.Normal
                                                )
                                            } else {
                                                if (device.isPrimary) Spacer(Modifier.width(4.dp))
                                                TextButton(
                                                    onClick = { pendingRemoveDevice = device }
                                                ) {
                                                    Text("Log out", color = Coral, fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = if (state.isPrimaryDevice) {
                            "You can use NanuChat on up to 3 devices. This is your primary device: " +
                                "backups are created here and linked devices sync chats from it. " +
                                "Logging out a device removes the account and messages from that device."
                        } else {
                            "You can use NanuChat on up to 3 devices. This is a linked device: " +
                                "chats sync automatically from your primary device, and new devices " +
                                "are linked from the primary device. Logging out removes the account " +
                                "and messages from this device."
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = MistMuted,
                        modifier = Modifier.padding(horizontal = 26.dp, vertical = 14.dp)
                    )
                }
            }

            if (openSection == SettingsSection.Privacy && showPrivacy) {
                item { SettingsGroupHeader("Messaging") }
                item {
                    SettingsGroup {
                        SettingsSwitchRow(
                            icon = Icons.Filled.Lock,
                            title = "Read receipts",
                            subtitle = "If turned off, neither you nor your contacts will see read receipts",
                            checked = state.readReceipts,
                            onCheckedChange = viewModel::setReadReceipts
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Filled.Visibility,
                            title = "Online status",
                            subtitle = "If turned off, neither you nor your contacts will see online status",
                            checked = state.presenceVisible,
                            onCheckedChange = viewModel::setPresenceVisible
                        )
                    }
                }
                item { SettingsGroupHeader("App lock") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        SettingsSwitchRow(
                            icon = Icons.Filled.Fingerprint,
                            title = "App lock",
                            subtitle = "Require your fingerprint or device screen lock to open NanuChat",
                            checked = state.appLockEnabled,
                            onCheckedChange = viewModel::setAppLockEnabled
                        )
                        if (state.appLockEnabled) {
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Lock,
                                title = "Lock after",
                                subtitle = if (state.appLockTimeoutMs >=
                                    AppContainer.APP_LOCK_TIMEOUT_ONE_MINUTE
                                ) {
                                    "After 1 minute"
                                } else {
                                    "Immediately"
                                },
                                onClick = { showAppLockTimeout = true }
                            )
                        }
                    }
                }
            }

            if (openSection == SettingsSection.Chats && showChats) {
                item { SettingsGroupHeader("Appearance") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.Palette,
                            title = "Theme",
                            subtitle = themeMode.label,
                            onClick = { showThemePicker = true }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.Wallpaper,
                            title = "Chat wallpaper",
                            subtitle = when {
                                customWallpaper != null && wallpaperAmoled -> "Photo • AMOLED black"
                                customWallpaper != null -> "Photo"
                                else -> wallpaper.label
                            },
                            onClick = { showWallpaperPicker = true }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.Palette,
                            title = "Chat theme",
                            subtitle = chatTheme.label,
                            onClick = { showChatThemePicker = true }
                        )
                    }
                }
                item { SettingsGroupHeader("Media") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.PhotoLibrary,
                            title = "Media upload quality",
                            subtitle = if (state.hdPhotos) "HD quality" else "Standard quality",
                            onClick = { showQualityPicker = true }
                        )
                    }
                }
                item { SettingsGroupHeader("Backup") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        if (state.isPrimaryDevice) {
                            SettingsRow(
                                icon = Icons.Filled.CloudUpload,
                                title = "Chat backup",
                                subtitle = "Encrypted copy in Download/NanuChat Backups and on the server",
                                onClick = viewModel::backupNow,
                                trailing = { ActionLabel("Back up") }
                            )
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Restore,
                                title = "Restore backup",
                                subtitle = "Restore conversation history from a .enc file",
                                onClick = { restorePicker.launch(arrayOf("*/*")) }
                            )
                        } else {
                            SettingsRow(
                                icon = Icons.Filled.CloudUpload,
                                title = "Chat backup",
                                subtitle = "Backups are created on your primary device; chats on this device sync automatically",
                                trailing = {}
                            )
                        }
                    }
                }
            }

            if (openSection == SettingsSection.Notifications && showNotifications) {
                item { SettingsGroupHeader("Alerts") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        SettingsRow(
                            icon = if (notificationsEnabled) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                            iconTint = if (notificationsEnabled) Mint else Coral,
                            title = if (notificationsEnabled) {
                                "Notifications are on"
                            } else {
                                "Notifications are off"
                            },
                            subtitle = if (notificationsEnabled) {
                                "New messages wake this device even when the app is closed"
                            } else {
                                "Turn them on to be alerted about new messages"
                            },
                            onClick = {
                                val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            trailing = { ActionLabel("Open settings") }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.Notifications,
                            title = "Notification tone",
                            subtitle = notificationToneLabel(context, notificationTone),
                            onClick = openTonePicker,
                            trailing = { ActionLabel("Change") }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Filled.Vibration,
                            title = "Vibration",
                            subtitle = "Vibrate for messages, reactions and replies",
                            checked = state.vibration,
                            onCheckedChange = viewModel::setVibration
                        )
                    }
                }
            }

            if (openSection == SettingsSection.Storage && showStorage) {
                item { SettingsGroupHeader("Downloads") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.Wifi,
                            title = "Media auto-download",
                            subtitle = autoDownloadSummary,
                            onClick = { showAutoDownloadPicker = true },
                            trailing = { ActionLabel("Change") }
                        )
                    }
                }
                item { SettingsGroupHeader("Backup") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        if (state.isPrimaryDevice) {
                            SettingsRow(
                                icon = Icons.Filled.CloudDownload,
                                title = "Download from server",
                                subtitle = "Save the newest server backup to Download/NanuChat Backups",
                                onClick = viewModel::downloadServerBackupNow,
                                trailing = { ActionLabel("Download") }
                            )
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Storage,
                                title = "Daily backup",
                                subtitle = "Every day around 03:30",
                                trailing = {}
                            )
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Storage,
                                title = "Last backup",
                                subtitle = state.lastBackupAt?.let { formatBackupTime(it) } ?: "Never",
                                trailing = {}
                            )
                        } else {
                            SettingsRow(
                                icon = Icons.Filled.Storage,
                                title = "Device backup",
                                subtitle = "This linked device syncs chats automatically from your primary device",
                                trailing = {}
                            )
                        }
                    }
                }
            }

            if (openSection == SettingsSection.About && showAbout) {
                item { SettingsGroupHeader("About") }
                item {
                    SettingsGroup {
                        SettingsRow(
                            icon = Icons.Filled.Info,
                            title = "Version",
                            subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR})",
                            trailing = {}
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.Description,
                            title = "Open-source licenses",
                            subtitle = "AGPL license, third-party notices and libsignal acknowledgments",
                            onClick = { legalOpen = true }
                        )
                    }
                }
                item { SettingsGroupHeader("Privacy") }
                item {
                    SettingsGroup(modifier = Modifier.padding(bottom = 20.dp)) {
                        Text(
                            text = "Messages are end-to-end encrypted with the Signal Protocol. " +
                                "Profile pictures are visible to signed-in contacts.",
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                            color = MistMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
        }
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            onDismiss = { showChangePassword = false },
            onSubmit = { current, newPassword, onResult ->
                viewModel.changePassword(current, newPassword, onResult)
            }
        )
    }

    if (showAppLockTimeout) {
        AlertDialog(
            onDismissRequest = { showAppLockTimeout = false },
            title = { Text("Lock after") },
            text = {
                Column {
                    Text(
                        text = "How long NanuChat stays open after you leave it before " +
                            "it asks for your fingerprint again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    QualityOptionRow(
                        title = "Immediately",
                        subtitle = "Lock as soon as you switch away",
                        selected = state.appLockTimeoutMs <
                            AppContainer.APP_LOCK_TIMEOUT_ONE_MINUTE,
                        onClick = {
                            viewModel.setAppLockTimeout(AppContainer.APP_LOCK_TIMEOUT_IMMEDIATE)
                            showAppLockTimeout = false
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    QualityOptionRow(
                        title = "After 1 minute",
                        subtitle = "Stay unlocked for a minute in the background",
                        selected = state.appLockTimeoutMs >=
                            AppContainer.APP_LOCK_TIMEOUT_ONE_MINUTE,
                        onClick = {
                            viewModel.setAppLockTimeout(AppContainer.APP_LOCK_TIMEOUT_ONE_MINUTE)
                            showAppLockTimeout = false
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppLockTimeout = false }) { Text("Cancel") }
            }
        )
    }

    if (showThemePicker) {
        ThemePickerDialog(
            current = themeMode,
            onSelect = viewModel::setThemeMode,
            onDismiss = { showThemePicker = false }
        )
    }

    if (showChatThemePicker) {
        ChatThemePickerDialog(
            current = chatTheme,
            dark = isSystemInDarkTheme(),
            onSelect = viewModel::setChatTheme,
            onDismiss = { showChatThemePicker = false }
        )
    }

    if (showQualityPicker) {
        AlertDialog(
            onDismissRequest = { showQualityPicker = false },
            title = { Text("Media upload quality") },
            text = {
                Column {
                    QualityOptionRow(
                        title = "Standard quality",
                        subtitle = "Smaller files, faster uploads",
                        selected = !state.hdPhotos,
                        onClick = {
                            viewModel.setHdPhotos(false)
                            showQualityPicker = false
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    QualityOptionRow(
                        title = "HD quality",
                        subtitle = "Sharper photos, larger files",
                        selected = state.hdPhotos,
                        onClick = {
                            viewModel.setHdPhotos(true)
                            showQualityPicker = false
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityPicker = false }) { Text("Done") }
            }
        )
    }

    if (showAutoDownloadPicker) {
        AlertDialog(
            onDismissRequest = { showAutoDownloadPicker = false },
            title = { Text("Media auto-download") },
            text = {
                Column {
                    Text(
                        text = "Choose when photos, GIFs and voice notes are downloaded " +
                            "automatically. When a network is off, media still arrives as a " +
                            "blurred preview and downloads when you tap it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    SettingsSwitchRow(
                        icon = Icons.Filled.Wifi,
                        title = "When using Wi-Fi",
                        subtitle = "Photos, GIFs and voice notes",
                        checked = state.autoDownloadWifi,
                        onCheckedChange = viewModel::setAutoDownloadWifi
                    )
                    SettingsSwitchRow(
                        icon = Icons.Filled.CloudDownload,
                        title = "When using mobile data",
                        subtitle = "Uses your mobile data plan",
                        checked = state.autoDownloadMobile,
                        onCheckedChange = viewModel::setAutoDownloadMobile
                    )
                    SettingsSwitchRow(
                        icon = Icons.Filled.Cloud,
                        title = "When roaming",
                        subtitle = "Can incur extra charges",
                        checked = state.autoDownloadRoaming,
                        onCheckedChange = viewModel::setAutoDownloadRoaming
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAutoDownloadPicker = false }) { Text("Done") }
            }
        )
    }

    pendingRemoveDevice?.let { device ->
        AlertDialog(
            onDismissRequest = { pendingRemoveDevice = null },
            title = { Text("Log out device?") },
            text = {
                Text(
                    "${device.deviceName.ifBlank { "This device" }} will be signed out and " +
                        "will no longer receive messages."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveDevice = null
                        viewModel.removeDevice(device.deviceId)
                    }
                ) { Text("Log out", color = Coral) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveDevice = null }) { Text("Cancel") }
            }
        )
    }

    if (showPairingDialog) {
        val code = pairing.code
        var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
        LaunchedEffect(code?.token) {
            while (true) {
                nowSec = System.currentTimeMillis() / 1000
                delay(1000)
            }
        }
        AlertDialog(
            onDismissRequest = {
                if (!pairing.loading) {
                    viewModel.dismissPairing()
                    showPairingDialog = false
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Link a device") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pairing.error ?: "On the other phone open NanuChat and tap \"Scan QR code to link\", then point its camera at this QR code. The code works once and expires in a few minutes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (pairing.error != null) Coral else MistMuted
                    )
                    Spacer(Modifier.height(14.dp))
                    when {
                        pairing.loading && code == null -> {
                            CircularProgressIndicator(color = Mint)
                        }
                        code != null -> {
                            val remaining = (code.expiresAt - nowSec).coerceAtLeast(0L)
                            if (remaining <= 0L) {
                                Text(
                                    text = "QR code expired. Tap New code to generate another.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Coral
                                )
                            } else {
                                QrCodeCanvas(
                                    payload = code.payload,
                                    modifier = Modifier.size(230.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Valid for %d:%02d".format(remaining / 60, remaining % 60),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MistMuted
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Or enter this code on the other device:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MistMuted
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = code.token,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 16.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.startPairing() },
                    enabled = !pairing.loading
                ) { Text("New code", color = Mint) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissPairing()
                        showPairingDialog = false
                    },
                    enabled = !pairing.loading
                ) { Text("Done", color = MistMuted) }
            }
        )
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("Restore backup") },
            text = {
                Column {
                    Text("Enter your account password to decrypt this backup.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = restorePassword,
                        onValueChange = { restorePassword = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val bytes = restoreBytes
                        if (bytes != null && restorePassword.isNotEmpty()) {
                            showRestoreDialog = false
                            viewModel.restoreBackup(bytes, restorePassword)
                        }
                    }
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showWallpaperPicker) {
        WallpaperPickerDialog(
            current = wallpaper,
            customImage = customWallpaper,
            amoled = wallpaperAmoled,
            onSelect = viewModel::setWallpaper,
            onCustomWallpaper = viewModel::setCustomWallpaper,
            onRemoveCustom = viewModel::removeCustomWallpaper,
            onDismiss = { showWallpaperPicker = false }
        )
    }

    if (showAvatar) {
        FullScreenAvatar(
            name = state.username,
            userId = state.userId,
            store = avatars,
            onDismiss = { showAvatar = false }
        )
    }
}

@Composable
private fun ProfileHeader(
    username: String,
    userId: Long,
    avatars: AvatarStore,
    onOpenAvatar: () -> Unit,
    onChangePhoto: () -> Unit
) {
    // WhatsApp's profile block: a full-bleed doodle canvas, a large centred
    // avatar, the display name with a disclosure chevron and the @handle below.
    // The doodle now lives behind the whole Settings screen, so the header is
    // transparent and lets that backdrop show through.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 250.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 22.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.clickable(onClick = onOpenAvatar)
            ) {
                UserAvatar(
                    name = username,
                    userId = userId,
                    store = avatars,
                    size = 104.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Mint)
                        .clickable(onClick = onChangePhoto),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Change profile picture",
                        tint = MintInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = username.ifBlank { "You" },
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "@" + username.ifBlank { "you" },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MistMuted
            )
        }
    }
}

/** Small WhatsApp-style section label above a rounded group. */
@Composable
private fun SettingsGroupHeader(text: String) {
    val dark = LocalNanuPalette.current.isDark
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp
        ),
        color = if (dark) Color.White.copy(alpha = 0.72f)
        else Color(0xFF33424C).copy(alpha = 0.88f),
        modifier = Modifier.padding(start = 26.dp, end = 26.dp, top = 16.dp, bottom = 8.dp)
    )
}

/**
 * Apple-style frosted glass fill: a light-catching top edge fading into a
 * translucent body, so the wallpaper behind remains part of the surface.
 */
@Composable
private fun glassFillBrush(): Brush {
    val dark = LocalNanuPalette.current.isDark
    return if (dark) {
        Brush.verticalGradient(
            listOf(
                Color(0xFF26333E).copy(alpha = 0.66f),
                Color(0xFF0E161D).copy(alpha = 0.58f),
                Color(0xFF080D12).copy(alpha = 0.64f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.82f),
                Color.White.copy(alpha = 0.64f),
                Color.White.copy(alpha = 0.56f)
            )
        )
    }
}

/** Bright specular rim for glass surfaces, stronger on the lit top-left edge. */
@Composable
private fun glassBorderBrush(): Brush {
    val dark = LocalNanuPalette.current.isDark
    return Brush.linearGradient(
        colors = if (dark) {
            listOf(
                Color.White.copy(alpha = 0.36f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.18f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.96f),
                Color.White.copy(alpha = 0.42f),
                Color.White.copy(alpha = 0.72f)
            )
        }
    )
}

/**
 * Rounded glass container that groups related settings rows, matching
 * WhatsApp's grouped layout with a premium frosted surface.
 */
@Composable
private fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = LocalNanuPalette.current.isDark
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.18f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.22f)
            )
            .clip(shape)
            .background(glassFillBrush())
            .border(BorderStroke(1.dp, glassBorderBrush()), shape)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/** Hairline between rows, inset to line up with the row title. */
@Composable
private fun SettingsDivider() {
    val dark = LocalNanuPalette.current.isDark
    HorizontalDivider(
        modifier = Modifier.padding(start = 70.dp, end = 14.dp),
        color = if (dark) Color.White.copy(alpha = 0.10f)
        else Color(0xFF0B1A22).copy(alpha = 0.08f)
    )
}

/** Soft tinted glass tile holding a row's leading icon. */
@Composable
private fun SettingsIcon(icon: ImageVector, tint: Color) {
    val dark = LocalNanuPalette.current.isDark
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        tint.copy(alpha = if (dark) 0.30f else 0.20f),
                        tint.copy(alpha = if (dark) 0.13f else 0.10f)
                    )
                )
            )
            .border(
                BorderStroke(
                    1.dp,
                    if (dark) Color.White.copy(alpha = 0.16f)
                    else Color.White.copy(alpha = 0.72f)
                ),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconTint: Color = Mint,
    trailing: @Composable () -> Unit = { Chevron() },
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 62.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon = icon, tint = iconTint)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 21.sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    color = MistMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MintInk,
                    checkedTrackColor = Mint
                )
            )
        }
    )
}

@Composable
private fun ActionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = Mint
    )
}

@Composable
private fun Chevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MistMuted,
        modifier = Modifier.size(20.dp)
    )
}

@Composable
private fun ThemePickerDialog(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelect(mode)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = themeModeIcon(mode),
                            contentDescription = null,
                            tint = if (mode == current) Mint else MistMuted,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = themeModeSubtitle(mode),
                                style = MaterialTheme.typography.labelSmall,
                                color = MistMuted
                            )
                        }
                        RadioButton(
                            selected = mode == current,
                            onClick = {
                                onSelect(mode)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * WhatsApp's theme chooser: a scrollable list where every theme shows its
 * three conversation colours (canvas, incoming, outgoing) as a mini swatch, so
 * the exact colours are visible before choosing.
 */
@Composable
private fun ChatThemePickerDialog(
    current: ChatTheme,
    dark: Boolean,
    onSelect: (ChatTheme) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Chat theme",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Changes the colours inside your chats",
                    style = MaterialTheme.typography.labelSmall,
                    color = MistMuted
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    ChatTheme.entries.forEach { theme ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelect(theme)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ThemeColorSwatch(theme = theme, dark = dark)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = theme.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            RadioButton(
                                selected = theme == current,
                                onClick = {
                                    onSelect(theme)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A round preview of a theme's canvas with two bubble stripes. */
@Composable
private fun ThemeColorSwatch(theme: ChatTheme, dark: Boolean) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(theme.background(dark)),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(theme.incoming(dark))
            )
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(theme.outgoing(dark))
            )
        }
    }
}

private fun themeModeIcon(mode: ThemeMode): ImageVector = when (mode) {
    ThemeMode.System -> Icons.Filled.SettingsBrightness
    ThemeMode.Light -> Icons.Filled.LightMode
    ThemeMode.Dark -> Icons.Filled.DarkMode
}

private fun themeModeSubtitle(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> "Follow the device setting"
    ThemeMode.Light -> "Always use the light theme"
    ThemeMode.Dark -> "Always use the dark theme"
}

private fun formatBackupTime(millis: Long): String =
    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(millis))

/** One choice inside the "Media upload quality" dialog. */
@Composable
private fun QualityOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MistMuted
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Selected",
                tint = WaAccent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Human name for the selected notification tone, shown in Settings. */
private fun notificationToneLabel(context: android.content.Context, uri: String?): String {
    if (uri.isNullOrBlank()) return "Default"
    return runCatching {
        val tone = RingtoneManager.getRingtone(context, Uri.parse(uri))
        tone?.getTitle(context)?.takeIf { it.isNotBlank() }
    }.getOrNull() ?: "Custom tone"
}

