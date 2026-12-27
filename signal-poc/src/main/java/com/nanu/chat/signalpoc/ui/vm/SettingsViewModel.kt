package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.net.DeviceInfo
import com.nanu.chat.signalpoc.net.PairingCode
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import com.nanu.chat.signalpoc.ui.theme.WallpaperPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One-off messages for the settings screen. */
sealed interface SettingsEvent {
    data class Info(val message: String) : SettingsEvent
    /** A restore was staged; the process must restart to apply it. */
    data object RestoreStaged : SettingsEvent
}

data class SettingsUiState(
    val username: String = "",
    val userId: Long = 0L,
    val serverUrl: String = "",
    val connected: Boolean = false,
    val readReceipts: Boolean = true,
    val presenceVisible: Boolean = true,
    /** Haptic feedback for taps/sends (Settings > Notifications). */
    val vibration: Boolean = true,
    /** Send photos in HD quality by default (Settings > Chats). */
    val hdPhotos: Boolean = false,
    /** Wall-clock millis of the newest local backup, or null. */
    val lastBackupAt: Long? = null,
    /** Media auto-download policy per network type (all off by default). */
    val autoDownloadWifi: Boolean = false,
    val autoDownloadMobile: Boolean = false,
    val autoDownloadRoaming: Boolean = false,
    /** App lock gates the whole app behind the device biometric/credential. */
    val appLockEnabled: Boolean = false,
    /** How long the app stays open in the background before it locks again. */
    val appLockTimeoutMs: Long = AppContainer.APP_LOCK_TIMEOUT_IMMEDIATE,
    /** True on the first-installed device that owns backups and pairing. */
    val isPrimaryDevice: Boolean = true
)

/** State for the primary device's QR pairing dialog. */
data class PairingUiState(
    val loading: Boolean = false,
    val code: PairingCode? = null,
    val error: String? = null
)

/**
 * Backs the Settings tab: profile picture, privacy switches, notifications,
 * backups, server info and sign-out. Backup/restore reuse the same
 * [com.nanu.chat.signalpoc.backup.BackupManager] as the conversation screen.
 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.chatRepository

    private val privacy = container.privacy
    private val _vibration = MutableStateFlow(container.vibrationEnabled())
    private val _hdPhotos = MutableStateFlow(container.hdPhotosByDefault())
    private val _lastBackupAt = MutableStateFlow(loadLastBackup())
    private val _autoDownloadWifi = MutableStateFlow(container.autoDownloadOnWifi())
    private val _autoDownloadMobile = MutableStateFlow(container.autoDownloadOnMobile())
    private val _autoDownloadRoaming = MutableStateFlow(container.autoDownloadOnRoaming())

    private data class MiscPrefs(
        val hdPhotos: Boolean,
        val lastBackupAt: Long?,
        val autoWifi: Boolean,
        val autoMobile: Boolean,
        val autoRoaming: Boolean,
        val vibration: Boolean
    )

    private val baseMiscPrefs = combine(
        _hdPhotos,
        _lastBackupAt,
        _autoDownloadWifi,
        _autoDownloadMobile,
        _autoDownloadRoaming
    ) { hd, lastBackup, wifi, mobile, roaming ->
        MiscPrefs(hd, lastBackup, wifi, mobile, roaming, vibration = false)
    }

    private val miscPrefs = combine(baseMiscPrefs, _vibration) { misc, vibration ->
        // combine() has no six-flow overload, so the sixth preference joins here.
        misc.copy(vibration = vibration)
    }

    private data class LockPrefs(val enabled: Boolean, val timeoutMs: Long)

    private val lockPrefs = combine(
        container.appLockEnabled,
        container.appLockTimeoutMs
    ) { enabled, timeout -> LockPrefs(enabled, timeout) }

    val state: StateFlow<SettingsUiState> = combine(
        repo.connected,
        privacy,
        miscPrefs,
        lockPrefs
    ) { connected, privacyPrefs, misc, lock ->
        SettingsUiState(
            username = container.username(),
            userId = container.userId(),
            serverUrl = container.api.baseUrl,
            connected = connected,
            readReceipts = privacyPrefs.readReceipts,
            presenceVisible = privacyPrefs.presenceVisible,
            vibration = misc.vibration,
            hdPhotos = misc.hdPhotos,
            lastBackupAt = misc.lastBackupAt,
            autoDownloadWifi = misc.autoWifi,
            autoDownloadMobile = misc.autoMobile,
            autoDownloadRoaming = misc.autoRoaming,
            appLockEnabled = lock.enabled,
            appLockTimeoutMs = lock.timeoutMs,
            isPrimaryDevice = privacyPrefs.isPrimary
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(
            username = container.username(),
            userId = container.userId(),
            serverUrl = container.api.baseUrl,
            readReceipts = privacy.value.readReceipts,
            presenceVisible = privacy.value.presenceVisible,
            vibration = _vibration.value,
            hdPhotos = _hdPhotos.value,
            lastBackupAt = _lastBackupAt.value,
            autoDownloadWifi = _autoDownloadWifi.value,
            autoDownloadMobile = _autoDownloadMobile.value,
            autoDownloadRoaming = _autoDownloadRoaming.value,
            appLockEnabled = container.appLockEnabled.value,
            appLockTimeoutMs = container.appLockTimeoutMs.value,
            isPrimaryDevice = privacy.value.isPrimary
        )
    )

    private val _signedOut = MutableStateFlow(false)
    val signedOut: StateFlow<Boolean> = _signedOut.asStateFlow()

    private val _devices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    val devices: StateFlow<List<DeviceInfo>> = _devices.asStateFlow()

    private val _devicesLoading = MutableStateFlow(false)
    val devicesLoading: StateFlow<Boolean> = _devicesLoading.asStateFlow()

    private val _pairing = MutableStateFlow(PairingUiState())
    val pairing: StateFlow<PairingUiState> = _pairing.asStateFlow()

    /** Generates a new single-use QR pairing code (primary device only). */
    fun startPairing() {
        if (_pairing.value.loading) return
        _pairing.value = PairingUiState(loading = true)
        viewModelScope.launch {
            try {
                val code = withContext(Dispatchers.IO) { container.api.startPairing() }
                _pairing.value = PairingUiState(code = code)
            } catch (e: Exception) {
                val message = when ((e as? com.nanu.chat.signalpoc.net.ApiException)?.code) {
                    "NOT_PRIMARY_DEVICE" ->
                        "Only the primary device can link new devices."
                    else -> e.message ?: "Could not create a pairing code"
                }
                _pairing.value = PairingUiState(error = message)
            }
        }
    }

    fun dismissPairing() {
        _pairing.value = PairingUiState()
        // The other phone may have scanned the code while the dialog was open.
        loadDevices()
    }

    /** Refreshes the linked-device list from GET /devices. */
    fun loadDevices() {
        if (_devicesLoading.value) return
        _devicesLoading.value = true
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    runCatching { container.api.updateDeviceName() }
                    container.api.listDevices()
                }
                _devices.value = list
            } catch (e: Exception) {
                _events.tryEmit(SettingsEvent.Info(e.message ?: "Could not load linked devices"))
            } finally {
                _devicesLoading.value = false
            }
        }
    }

    /** Unlinks another installation from the account (frees a device slot). */
    fun removeDevice(deviceId: String) {
        if (deviceId.isBlank()) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { container.api.removeDevice(deviceId) }
                val list = withContext(Dispatchers.IO) { container.api.listDevices() }
                _devices.value = list
            } catch (e: Exception) {
                _events.tryEmit(SettingsEvent.Info(e.message ?: "Could not log out that device"))
            }
        }
    }

    // Appearance is stored app-wide, so the screen observes the container
    // directly: changing it repaints the whole activity, not just this tab.
    val themeMode = container.themeMode
    val wallpaper = container.wallpaper
    val customWallpaper = container.customWallpaper
    val wallpaperAmoled = container.wallpaperAmoled
    val chatTheme = container.chatTheme

    /** Selected message tone (content:// URI), or null for the default chime. */
    private val _notificationTone = MutableStateFlow(container.notificationTone())
    val notificationTone: StateFlow<String?> = _notificationTone.asStateFlow()

    /**
     * A channel's sound is immutable after creation, so saving a tone also
     * means the next notification lands on a tone-derived channel id (see
     * [AppContainer.notificationChannelId]). Nothing else needs to be primed.
     */
    fun setNotificationTone(uri: String?) {
        container.setNotificationTone(uri)
        _notificationTone.value = uri?.takeIf { it.isNotBlank() }
    }

    fun setThemeMode(mode: ThemeMode) = container.setThemeMode(mode)

    fun setWallpaper(preset: WallpaperPreset) = container.setWallpaper(preset)

    fun setChatTheme(theme: com.nanu.chat.signalpoc.ui.theme.ChatTheme) =
        container.setChatTheme(theme)

    fun setCustomWallpaper(file: java.io.File, amoled: Boolean) =
        container.setCustomWallpaper(file, amoled)

    fun removeCustomWallpaper() = container.removeCustomWallpaper()

    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    fun setReadReceipts(enabled: Boolean) {
        container.setReadReceiptsEnabled(enabled)
    }

    fun setPresenceVisible(enabled: Boolean) {
        container.setPresenceVisible(enabled)
    }

    /** Settings > Notifications > Vibration. */
    fun setVibration(enabled: Boolean) {
        container.setVibrationEnabled(enabled)
        _vibration.value = enabled
    }

    /**
     * Changes the account password after verifying the current one on the
     * server. Completes on the main thread with either success or an error
     * whose message can be shown directly in the dialog.
     */
    fun changePassword(
        currentPassword: String,
        newPassword: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { container.api.changePassword(currentPassword, newPassword) }
            }
            onResult(result)
        }
    }

    /** Settings > Chats > Media upload quality. */
    fun setHdPhotos(enabled: Boolean) {
        container.setHdPhotosByDefault(enabled)
        _hdPhotos.value = enabled
    }

    /** Settings > Storage and data > Media auto-download. */
    fun setAutoDownloadWifi(enabled: Boolean) {
        container.setAutoDownloadOnWifi(enabled)
        _autoDownloadWifi.value = enabled
    }

    fun setAutoDownloadMobile(enabled: Boolean) {
        container.setAutoDownloadOnMobile(enabled)
        _autoDownloadMobile.value = enabled
    }

    fun setAutoDownloadRoaming(enabled: Boolean) {
        container.setAutoDownloadOnRoaming(enabled)
        _autoDownloadRoaming.value = enabled
    }

    /** Settings > Privacy > App lock. */
    fun setAppLockEnabled(enabled: Boolean) = container.setAppLockEnabled(enabled)

    /** How long the app stays unlocked after it leaves the foreground. */
    fun setAppLockTimeout(timeoutMs: Long) = container.setAppLockTimeout(timeoutMs)

    /** Downscales nothing here: the screen already sends JPEG bytes. */
    fun setAvatar(bytes: ByteArray) {
        viewModelScope.launch {
            val ok = container.avatars.setOwn(bytes)
            _events.emit(
                SettingsEvent.Info(
                    if (ok) "Profile picture updated" else "Could not upload the picture"
                )
            )
        }
    }

    fun backupNow() {
        viewModelScope.launch {
            if (!confirmPrimaryDevice()) {
                _events.emit(
                    SettingsEvent.Info(
                        "Backups are created on your primary device. Chats on this device sync automatically."
                    )
                )
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    container.backup.createAndSync(container.api, container.deviceId())
                }.getOrNull()
            }
            _lastBackupAt.value = loadLastBackup()
            _events.emit(
                SettingsEvent.Info(
                    when {
                        result == null -> "Backup failed"
                        result.exported && result.uploaded ->
                            "Backup saved to Download/NanuChat Backups and on the server (${result.size / 1024} KB)"
                        result.exported ->
                            "Backup saved to Download/NanuChat Backups (server upload failed)"
                        result.uploaded -> "Backup saved and uploaded (${result.size / 1024} KB)"
                        else -> "Backup saved (${result.size / 1024} KB)"
                    }
                )
            )
        }
    }

    /**
     * Re-checks the primary-device role with the server when reachable so a
     * stale local flag can never let a linked device create/upload a backup.
     */
    private suspend fun confirmPrimaryDevice(): Boolean =
        withContext(Dispatchers.IO) {
            val me = runCatching { container.api.me() }.getOrNull()
            if (me != null) container.applyMe(me)
            me?.isPrimary ?: container.isPrimaryDevice()
        }

    private fun primaryOnlyMessage(): String =
        "This is a linked device. Backups are managed by your primary device; chats sync automatically."

    /**
     * Downloads the newest backup the account has on the server and writes it
     * to the dedicated `Download/NanuChat Backups` folder, replacing the local
     * copy so exactly one backup file is kept.
     */
    fun downloadServerBackupNow() {
        viewModelScope.launch {
            if (!confirmPrimaryDevice()) {
                _events.emit(SettingsEvent.Info(primaryOnlyMessage()))
                return@launch
            }
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val backups = container.api.listBackups()
                    if (backups.isEmpty()) {
                        return@runCatching "No backup found on the server"
                    }
                    val newest = backups.maxByOrNull { it.timestamp } ?: backups.first()
                    val bytes = container.api.downloadBackup(newest.backupId)
                    val name = container.backup.exportBytesToDownloads(bytes)
                    if (name != null) {
                        "Backup downloaded to Download/NanuChat Backups/$name"
                    } else {
                        "Download failed"
                    }
                }.getOrElse { "Download failed: ${it.message ?: it.javaClass.simpleName}" }
            }
            _events.emit(SettingsEvent.Info(message))
        }
    }

    /** SAF folder URI so the restore picker opens in the backup folder. */
    fun backupFolderDocumentUri(): android.net.Uri? =
        runCatching {
            container.backup.ensureBackupFolder()
            container.backup.backupFolderDocumentUri()
        }.getOrNull()

    fun restoreBackup(bytes: ByteArray, password: String) {
        viewModelScope.launch {
            if (!confirmPrimaryDevice()) {
                _events.emit(SettingsEvent.Info(primaryOnlyMessage()))
                return@launch
            }
            val staged = withContext(Dispatchers.IO) {
                container.backup.stageRestore(bytes, password)
            }
            _events.emit(
                if (staged) {
                    SettingsEvent.RestoreStaged
                } else {
                    SettingsEvent.Info("Restore failed: wrong password or corrupt file")
                }
            )
        }
    }

    fun signOut() {
        repo.stop()
        container.api.logout()
        container.clearSession()
        _signedOut.value = true
    }

    private fun loadLastBackup(): Long? =
        runCatching { container.backup.latestLocalBackup()?.lastModified() }.getOrNull()
}
