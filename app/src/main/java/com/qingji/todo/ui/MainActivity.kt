package com.qingji.todo.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.qingji.todo.BuildConfig
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoBackupManager
import com.qingji.todo.island.DynamicIslandOverlayService
import com.qingji.todo.lockscreen.LockScreenTodoManager
import com.qingji.todo.ota.OtaReleaseInfo
import com.qingji.todo.ota.OtaUiState
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.ui.theme.QingJiTheme
import com.qingji.todo.vivo.CheckableSetting
import com.qingji.todo.vivo.OriginOsHealthStatus
import com.qingji.todo.vivo.OriginOsHelper
import com.qingji.todo.vivo.PermissionVerificationFeedback
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as TodoApplication
        MainViewModel.Factory(app.repository)
    }

    private var healthStatus by mutableStateOf(
        OriginOsHealthStatus(
            isVivoDevice = true,
            notificationsGranted = true,
            exactAlarmsGranted = true,
            ignoringBatteryOptimizations = true
        )
    )
    private var externalEditTodoId by mutableStateOf<Long?>(null)
    private var showStartupPermissionDialog by mutableStateOf(false)
    private var showSettingsSheet by mutableStateOf(false)
    private var showVivoManualConfirmDialog by mutableStateOf(false)
    private var lastVerificationFeedback by mutableStateOf<PermissionVerificationFeedback?>(null)

    private var pendingSettingCheck: CheckableSetting? = null
    private var widgetCountBeforePin: Int = 0
    private var pendingInstallApk: File? = null

    private var otaUiState by mutableStateOf<OtaUiState>(OtaUiState.Idle)
    private var otaFeedUrl by mutableStateOf("")
    private var otaAutoPushEnabled by mutableStateOf(true)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            verifyPendingSettingIfAny()
            viewModel.refreshExternalSurfaces()
        }

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val repo = (application as TodoApplication).repository
                val res = TodoBackupManager.exportToUri(this@MainActivity, uri, repo.getAllSync())
                res.fold(
                    onSuccess = { count ->
                        Toast.makeText(this@MainActivity, "✓ 已成功备份 $count 条提醒事项", Toast.LENGTH_LONG).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(this@MainActivity, "备份失败：${err.message}", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val repo = (application as TodoApplication).repository
                val res = TodoBackupManager.importFromUri(this@MainActivity, uri, repo)
                res.fold(
                    onSuccess = { count ->
                        Toast.makeText(this@MainActivity, "✓ 已成功恢复 $count 条新提醒事项", Toast.LENGTH_LONG).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(this@MainActivity, "恢复失败：${err.message}", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        healthStatus = OriginOsHelper.inspectStatus(this)
        otaFeedUrl = AppPreferences.getOtaFeedUrl(this)
        otaAutoPushEnabled = AppPreferences.isOtaAutoPushEnabled(this)

        if (!healthStatus.coreReady) {
            showStartupPermissionDialog = true
        }
        handleIncomingIntent(intent)

        setContent {
            QingJiTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    if (otaAutoPushEnabled && otaFeedUrl.isNotBlank()) {
                        checkForOtaUpdate(otaFeedUrl, silent = true)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            verifyPendingSettingIfAny()
                            lifecycleScope.launch {
                                (application as TodoApplication).repository.syncExternalSurfaces()
                            }
                        } else if (event == Lifecycle.Event.ON_STOP) {
                            // 退后台或即将锁屏时静默刷新一次锁屏待办清单，确保亮屏立即可见
                            lifecycleScope.launch {
                                val repo = (application as TodoApplication).repository
                                LockScreenTodoManager.refresh(this@MainActivity, repo.getAllSync(), forceRepush = false)
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                MainScreen(
                    uiState = uiState,
                    healthStatus = healthStatus,
                    externalEditTodoId = externalEditTodoId,
                    onConsumedExternalEdit = { externalEditTodoId = null },
                    showStartupPermissionDialog = showStartupPermissionDialog,
                    showSettingsSheet = showSettingsSheet,
                    showVivoManualConfirmDialog = showVivoManualConfirmDialog,
                    lastVerificationFeedback = lastVerificationFeedback,
                    otaUiState = otaUiState,
                    otaFeedUrl = otaFeedUrl,
                    otaAutoPushEnabled = otaAutoPushEnabled,
                    onDismissStartupDialog = { showStartupPermissionDialog = false },
                    onSetShowSettingsSheet = { showSettingsSheet = it },
                    onConfirmVivoBackground = { confirmed ->
                        AppPreferences.setVivoBackgroundConfirmed(this, confirmed)
                        showVivoManualConfirmDialog = false
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        lastVerificationFeedback = PermissionVerificationFeedback(
                            setting = CheckableSetting.VIVO_AUTOSTART,
                            succeeded = confirmed,
                            message = "「vivo 后台高耗电 / 自启动」已确认完成"
                        )
                    },
                    onDismissVivoConfirmDialog = { showVivoManualConfirmDialog = false },
                    onLaunchSettingCheck = ::launchSettingWithVerification,
                    onSelectFilter = viewModel::selectFilter,
                    onSelectCategory = viewModel::selectCategory,
                    onAddTodo = viewModel::addTodo,
                    onUpdateTodo = viewModel::updateTodo,
                    onToggleComplete = viewModel::toggleComplete,
                    onPostponeOneDay = viewModel::postponeOneDay,
                    onDeleteTodo = viewModel::deleteTodo,
                    onRestoreTodo = viewModel::restoreTodo,
                    onClearCompleted = viewModel::clearCompleted,
                    onToggleDynamicIsland = { enabled ->
                        AppPreferences.setDynamicIslandEnabled(this, enabled)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        if (enabled && !healthStatus.overlayPermissionGranted) {
                            launchSettingWithVerification(CheckableSetting.OVERLAY)
                        }
                    },
                    onToggleDynamicIslandPreAlert = { enabled ->
                        AppPreferences.setDynamicIslandPreAlertEnabled(this, enabled)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        lifecycleScope.launch {
                            (application as TodoApplication).repository.rescheduleAllPendingReminders()
                        }
                    },
                    onAdjustIslandTopOffset = { offsetDp ->
                        AppPreferences.setIslandTopOffsetDp(this, offsetDp)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        DynamicIslandOverlayService.showReminder(
                            context = this,
                            todoId = -1L,
                            title = "灵动岛挖孔位置微调",
                            note = "支持左右滑切待办、上滑关闭",
                            dueMillis = System.currentTimeMillis() + 9 * 60_000L,
                            isDemo = true,
                            isPreAlert = true
                        )
                    },
                    onToggleLockScreenTodo = { enabled ->
                        AppPreferences.setLockScreenTodoEnabled(this, enabled)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        lifecycleScope.launch {
                            val repo = (application as TodoApplication).repository
                            if (enabled) {
                                LockScreenTodoManager.refresh(this@MainActivity, repo.getAllSync(), forceRepush = true)
                            } else {
                                LockScreenTodoManager.cancel(this@MainActivity)
                            }
                        }
                    },
                    onTestLockScreenTodo = {
                        lifecycleScope.launch {
                            val repo = (application as TodoApplication).repository
                            val ok = LockScreenTodoManager.refresh(this@MainActivity, repo.getAllSync(), forceRepush = true)
                            if (ok) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "✓ 已推送锁屏待办卡片，现在按电源键锁屏再亮屏即可查看！",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    "请先开启通知权限并打开锁屏待办开关",
                                    Toast.LENGTH_LONG
                                ).show()
                                launchSettingWithVerification(CheckableSetting.NOTIFICATIONS)
                            }
                        }
                    },
                    onOpenLockScreenChannelSettings = {
                        OriginOsHelper.openLockScreenChannelSettings(this)
                    },
                    onChangeWidgetOpacity = { percent ->
                        AppPreferences.setWidgetOpacityPercent(this, percent)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        viewModel.refreshExternalSurfaces()
                        Toast.makeText(this, "桌面小组件透明度已切换为 $percent%", Toast.LENGTH_SHORT).show()
                    },
                    onPreviewDynamicIsland = { isPreAlertDemo ->
                        val dueTime = if (isPreAlertDemo) {
                            System.currentTimeMillis() + 9 * 60_000L + 45_000L
                        } else {
                            System.currentTimeMillis()
                        }
                        val shown = DynamicIslandOverlayService.showReminder(
                            context = this,
                            todoId = -1L,
                            title = if (isPreAlertDemo) "10分钟后产品评审会议" else "灵动岛到时提醒演示",
                            note = "支持上滑快速收起/关闭，点击胶囊可展开操作",
                            dueMillis = dueTime,
                            isDemo = true,
                            isPreAlert = isPreAlertDemo
                        )
                        if (!shown) {
                            Toast.makeText(this, "请先开启「悬浮窗权限」后再体验桌面灵动岛", Toast.LENGTH_SHORT).show()
                            launchSettingWithVerification(CheckableSetting.OVERLAY)
                        }
                    },
                    onExportBackup = {
                        val stamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                        exportBackupLauncher.launch("轻记待办备份-$stamp.json")
                    },
                    onImportBackup = {
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onSaveOtaFeedUrl = { url ->
                        AppPreferences.setOtaFeedUrl(this, url)
                        otaFeedUrl = url.trim()
                    },
                    onToggleOtaAutoPush = { enabled ->
                        AppPreferences.setOtaAutoPushEnabled(this, enabled)
                        otaAutoPushEnabled = enabled
                    },
                    onCheckOtaNow = { url -> checkForOtaUpdate(url, silent = false) },
                    onDownloadAndInstallOta = ::handleDownloadAndInstallOta,
                    onTestOtaPush = {
                        val demo = OtaReleaseInfo(
                            versionCode = BuildConfig.VERSION_CODE + 1,
                            versionName = "1.4.0-demo",
                            releaseNotes = "这是一条 OTA 升级推送测试通知，点击通知将直接打开应用内升级卡片。",
                            apkUrl = otaFeedUrl.ifBlank { "http://192.168.1.100:8088/轻记待办-v1.4.0.apk" }
                        )
                        OtaUpdateManager.pushUpdateNotification(this, demo, forcePush = true)
                        Toast.makeText(this, "已发送 OTA 升级测试推送，请在通知栏查看", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(OtaUpdateManager.EXTRA_OPEN_OTA_UPDATE, false)) {
            showSettingsSheet = true
        }
        val editId = intent.getLongExtra(EXTRA_EDIT_TODO_ID, -1L)
        if (editId > 0L) {
            externalEditTodoId = editId
        }
    }

    private fun launchSettingWithVerification(setting: CheckableSetting) {
        pendingSettingCheck = setting
        widgetCountBeforePin = healthStatus.widgetPinnedCount

        if (setting == CheckableSetting.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }

        if (setting == CheckableSetting.PIN_WIDGET) {
            val requested = OriginOsHelper.requestPinTodoWidget(this)
            if (!requested) {
                pendingSettingCheck = null
                lastVerificationFeedback = PermissionVerificationFeedback(
                    setting = setting,
                    succeeded = false,
                    message = setting.retryHint
                )
            } else {
                Toast.makeText(this, "请在系统弹窗点击确认添加，返回后自动校验", Toast.LENGTH_SHORT).show()
            }
            return
        }

        OriginOsHelper.openSetting(this, setting)
    }

    private fun verifyPendingSettingIfAny() {
        val updated = OriginOsHelper.inspectStatus(this)
        healthStatus = updated

        val pending = pendingSettingCheck ?: return
        pendingSettingCheck = null

        val feedback = OriginOsHelper.verifySettingReturn(
            setting = pending,
            newStatus = updated,
            previousWidgetCount = widgetCountBeforePin
        )

        if (feedback.requiresManualConfirm) {
            showVivoManualConfirmDialog = true
            return
        }

        lastVerificationFeedback = feedback

        if (feedback.succeeded) {
            Toast.makeText(this, "✓ ${feedback.message}", Toast.LENGTH_SHORT).show()
            if (pending == CheckableSetting.EXACT_ALARM) {
                lifecycleScope.launch {
                    (application as TodoApplication).repository.rescheduleAllPendingReminders()
                }
            }
            if (pending == CheckableSetting.NOTIFICATIONS) {
                viewModel.refreshExternalSurfaces()
            }
            if (pending == CheckableSetting.INSTALL_PACKAGES) {
                pendingInstallApk?.let { apkFile ->
                    pendingInstallApk = null
                    OtaUpdateManager.launchApkInstaller(this, apkFile)
                }
            }
            if (updated.coreReady && showStartupPermissionDialog) {
                showStartupPermissionDialog = false
            }
        }
    }

    private fun checkForOtaUpdate(url: String, silent: Boolean) {
        lifecycleScope.launch {
            if (!silent) otaUiState = OtaUiState.Checking
            val result = OtaUpdateManager.checkForUpdate(url)
            result.fold(
                onSuccess = { release ->
                    if (release != null) {
                        otaUiState = OtaUiState.Available(release)
                        if (otaAutoPushEnabled) {
                            OtaUpdateManager.pushUpdateNotification(this@MainActivity, release)
                        }
                    } else if (!silent) {
                        otaUiState = OtaUiState.UpToDate(BuildConfig.VERSION_NAME)
                    }
                },
                onFailure = { err ->
                    if (!silent) {
                        otaUiState = OtaUiState.Error(err.message ?: "检查更新失败，请确认网络或更新源地址")
                    }
                }
            )
        }
    }

    private fun handleDownloadAndInstallOta(info: OtaReleaseInfo) {
        val currentState = otaUiState
        if (currentState is OtaUiState.ReadyToInstall && currentState.apkFile.exists()) {
            triggerInstallOrRequestPermission(currentState.apkFile)
            return
        }

        lifecycleScope.launch {
            otaUiState = OtaUiState.Downloading(info, 0f, 0L, -1L)
            val result = OtaUpdateManager.downloadApk(this@MainActivity, info) { progress, downloaded, total ->
                otaUiState = OtaUiState.Downloading(info, progress, downloaded, total)
            }
            result.fold(
                onSuccess = { apkFile ->
                    otaUiState = OtaUiState.ReadyToInstall(info, apkFile)
                    triggerInstallOrRequestPermission(apkFile)
                },
                onFailure = { err ->
                    otaUiState = OtaUiState.Error(err.message ?: "下载安装包失败")
                }
            )
        }
    }

    private fun triggerInstallOrRequestPermission(apkFile: File) {
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            Toast.makeText(this, "请先授予「应用内安装权限」，授权返回后自动安装", Toast.LENGTH_LONG).show()
            launchSettingWithVerification(CheckableSetting.INSTALL_PACKAGES)
            return
        }
        val launched = OtaUpdateManager.launchApkInstaller(this, apkFile)
        if (!launched) {
            otaUiState = OtaUiState.Error("无法拉起系统安装器，请检查安装未知应用权限")
        }
    }

    companion object {
        const val EXTRA_EDIT_TODO_ID = "extra_edit_todo_id"
    }
}
