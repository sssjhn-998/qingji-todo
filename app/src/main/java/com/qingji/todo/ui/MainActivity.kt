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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.qingji.todo.BuildConfig
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoBackupManager
import com.qingji.todo.util.NaturalLanguageTodoParser
import com.qingji.todo.island.DynamicIslandOverlayService
import com.qingji.todo.lockscreen.LockScreenTodoManager
import com.qingji.todo.lockscreen.LockScreenWakeService
import com.qingji.todo.lockscreen.LockScreenWidgetActivity
import com.qingji.todo.ota.OtaReleaseInfo
import com.qingji.todo.ota.OtaUiState
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.reminder.CalendarAccountInfo
import com.qingji.todo.reminder.CalendarSyncManager
import com.qingji.todo.reminder.CalendarSyncOutcome
import com.qingji.todo.reminder.SystemAlarmHelper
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
    private var pendingCalendarPermissionCallback: ((Boolean) -> Unit)? = null
    private var calendarSyncInProgress by mutableStateOf(false)
    private var writableCalendars by mutableStateOf<List<CalendarAccountInfo>>(emptyList())
    private var selectedCalendarId by mutableStateOf(-1L)

    private var otaUiState by mutableStateOf<OtaUiState>(OtaUiState.Idle)
    private var otaFeedUrl by mutableStateOf("")
    private var otaAutoPushEnabled by mutableStateOf(true)
    private var showAutoUpdateDialog by mutableStateOf(false)
    private var dismissedAutoUpdateVersionCode by mutableStateOf(0)
    private var lastAutoOtaCheckAtMs: Long = 0L

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            verifyPendingSettingIfAny()
            viewModel.refreshExternalSurfaces()
        }

    private val calendarPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = CalendarSyncManager.hasCalendarPermissions(this)
            healthStatus = OriginOsHelper.inspectStatus(this)
            refreshWritableCalendars()
            if (!granted) {
                Toast.makeText(
                    this,
                    "未授予日历权限，可在「设置 → 系统日历读写权限」开启（不影响正常保存待办）",
                    Toast.LENGTH_LONG
                ).show()
            }
            val callback = pendingCalendarPermissionCallback
            pendingCalendarPermissionCallback = null
            callback?.invoke(granted)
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
        OriginOsHelper.applyExcludeFromRecents(this, AppPreferences.isExcludeFromRecents(this))
        otaFeedUrl = AppPreferences.getOtaFeedUrl(this)
        otaAutoPushEnabled = AppPreferences.isOtaAutoPushEnabled(this)
        selectedCalendarId = AppPreferences.getSelectedCalendarId(this)
        refreshWritableCalendars()

        if (!healthStatus.coreReady) {
            showStartupPermissionDialog = true
        }
        handleIncomingIntent(intent)

        setContent {
            QingJiTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    if (otaAutoPushEnabled && otaFeedUrl.isNotBlank()) {
                        lastAutoOtaCheckAtMs = System.currentTimeMillis()
                        checkForOtaUpdate(otaFeedUrl, silent = true)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            OriginOsHelper.applyExcludeFromRecents(
                                this@MainActivity,
                                AppPreferences.isExcludeFromRecents(this@MainActivity)
                            )
                            verifyPendingSettingIfAny()
                            refreshWritableCalendars()
                            LockScreenWakeService.syncState(this@MainActivity)
                            lifecycleScope.launch {
                                (application as TodoApplication).repository.syncExternalSurfaces()
                            }
                            // 每次重新回到 App（间隔 >= 2 分钟）自动静默检查新版本
                            val now = System.currentTimeMillis()
                            if (otaAutoPushEnabled && otaFeedUrl.isNotBlank() && now - lastAutoOtaCheckAtMs >= 120_000L) {
                                lastAutoOtaCheckAtMs = now
                                checkForOtaUpdate(otaFeedUrl, silent = true)
                            }
                        } else if (event == Lifecycle.Event.ON_STOP) {
                            OriginOsHelper.applyExcludeFromRecents(
                                this@MainActivity,
                                AppPreferences.isExcludeFromRecents(this@MainActivity)
                            )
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
                    calendarSyncInProgress = calendarSyncInProgress,
                    writableCalendars = writableCalendars,
                    selectedCalendarId = selectedCalendarId,
                    onDismissStartupDialog = { showStartupPermissionDialog = false },
                    onSetShowSettingsSheet = { open ->
                        if (open) refreshWritableCalendars()
                        showSettingsSheet = open
                    },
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
                    onSelectDate = viewModel::selectDate,
                    onAddTodo = { title, note, dueAt, reminder, repeat, category, subtasks, syncCal, alarmAdded, imagePaths ->
                        viewModel.addTodo(
                            title = title,
                            note = note,
                            dueAtMillis = dueAt,
                            reminderEnabled = reminder,
                            repeatRule = repeat,
                            category = category,
                            subtasks = subtasks,
                            syncToCalendar = syncCal,
                            systemAlarmAdded = alarmAdded,
                            imagePaths = imagePaths,
                            onCalendarResult = ::showCalendarWriteFeedback
                        )
                    },
                    onUpdateTodo = { item ->
                        viewModel.updateTodo(item, onCalendarResult = ::showCalendarWriteFeedback)
                    },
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
                        com.qingji.todo.island.IslandAccessibilityService.dispatchSyncConfig(this, topOffsetDp = offsetDp)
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
                        com.qingji.todo.island.IslandAccessibilityService.dispatchSyncConfig(this, lockScreenEnabled = enabled)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        LockScreenWakeService.syncState(this)
                        lifecycleScope.launch {
                            val repo = (application as TodoApplication).repository
                            if (enabled) {
                                LockScreenTodoManager.refresh(this@MainActivity, repo.getAllSync(), forceRepush = true)
                            } else {
                                LockScreenTodoManager.cancel(this@MainActivity)
                            }
                        }
                    },
                    onToggleExcludeFromRecents = { enabled ->
                        AppPreferences.setExcludeFromRecents(this, enabled)
                        OriginOsHelper.applyExcludeFromRecents(this, enabled)
                        healthStatus = OriginOsHelper.inspectStatus(this)
                        Toast.makeText(
                            this,
                            if (enabled) "✓ 已开启后台防误划，退回桌面后不再出现在最近任务列表" else "已关闭后台隐藏，最近任务将正常显示轻记待办",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onToggleCalendarDefaultSync = { enabled ->
                        if (enabled) {
                            requestCalendarPermissionIfNeeded { granted ->
                                if (granted) {
                                    AppPreferences.setCalendarDefaultSyncEnabled(this, true)
                                    healthStatus = OriginOsHelper.inspectStatus(this)
                                    Toast.makeText(this, "✓ 已开启新建定时待办默认同步到系统日历", Toast.LENGTH_SHORT).show()
                                } else {
                                    AppPreferences.setCalendarDefaultSyncEnabled(this, false)
                                    healthStatus = OriginOsHelper.inspectStatus(this)
                                }
                            }
                        } else {
                            AppPreferences.setCalendarDefaultSyncEnabled(this, false)
                            healthStatus = OriginOsHelper.inspectStatus(this)
                            Toast.makeText(this, "已关闭默认同步到系统日历（仍可在单条待办中单独开启）", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSyncAllTodosToCalendar = {
                        requestCalendarPermissionIfNeeded { granted ->
                            if (!granted) return@requestCalendarPermissionIfNeeded
                            if (calendarSyncInProgress) return@requestCalendarPermissionIfNeeded
                            calendarSyncInProgress = true
                            viewModel.syncAllPendingTodosToCalendar { result ->
                                calendarSyncInProgress = false
                                val msg = when {
                                    result.totalEligible == 0 -> "当前没有未完成的定时待办需要同步"
                                    result.syncedCount > 0 && result.alreadySyncedCount > 0 ->
                                        "✓ 已新同步 ${result.syncedCount} 条，更新 ${result.alreadySyncedCount} 条至「${result.calendarName ?: "系统日历"}」"
                                    result.syncedCount > 0 ->
                                        "✓ 已成功同步 ${result.syncedCount} 条待办至「${result.calendarName ?: "系统日历"}」"
                                    result.alreadySyncedCount > 0 ->
                                        "✓ ${result.alreadySyncedCount} 条定时待办均已在「${result.calendarName ?: "系统日历"}」中保持最新"
                                    !result.firstError.isNullOrBlank() ->
                                        "同步失败：${result.firstError}"
                                    else -> "同步失败，请确认系统日历权限与日历账户可用"
                                }
                                refreshWritableCalendars()
                                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onSelectCalendarAccount = { calId ->
                        AppPreferences.setSelectedCalendarId(this, calId)
                        selectedCalendarId = calId
                        val chosen = writableCalendars.firstOrNull { it.id == calId }
                        Toast.makeText(
                            this,
                            if (chosen != null) "已切换同步目标日历为「${chosen.displayName}」" else "已恢复自动选择最佳可见主日历",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onOpenSystemCalendar = {
                        val opened = CalendarSyncManager.openSystemCalendar(this)
                        if (!opened) {
                            Toast.makeText(this, "未找到系统日历应用", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRequestCalendarPermission = { onResult ->
                        requestCalendarPermissionIfNeeded(onResult)
                    },
                    onAddSystemAlarm = { title, dueAtMillis, repeatRule ->
                        val result = SystemAlarmHelper.setSystemAlarm(
                            context = this,
                            title = title,
                            dueAtMillis = dueAtMillis,
                            repeatRule = repeatRule,
                            preferSilent = true
                        )
                        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                        result.launched
                    },
                    onTestLockScreenTodo = {
                        LockScreenWakeService.syncState(this)
                        lifecycleScope.launch {
                            val repo = (application as TodoApplication).repository
                            if (!com.qingji.todo.island.IslandAccessibilityService.isEnabled(this@MainActivity)) {
                                LockScreenTodoManager.refresh(this@MainActivity, repo.getAllSync(), forceRepush = true)
                            } else {
                                LockScreenTodoManager.cancel(this@MainActivity)
                            }
                            startActivity(LockScreenWidgetActivity.createIntent(this@MainActivity, previewMode = true))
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

                // 打开软件自动发现新版本时，直接在首页弹出简洁升级卡片（一键下载并自动拉起安装）
                if (showAutoUpdateDialog && !showSettingsSheet) {
                    val st = otaUiState
                    val dialogInfo = when (st) {
                        is OtaUiState.Available -> st.info
                        is OtaUiState.Downloading -> st.info
                        is OtaUiState.ReadyToInstall -> st.info
                        else -> null
                    }
                    if (dialogInfo != null) {
                        AlertDialog(
                            onDismissRequest = {
                                if (st !is OtaUiState.Downloading) {
                                    dismissedAutoUpdateVersionCode = dialogInfo.versionCode
                                    showAutoUpdateDialog = false
                                }
                            },
                            shape = RoundedCornerShape(24.dp),
                            title = {
                                Text(
                                    text = "发现新版本 v${dialogInfo.versionName}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            text = {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(text = dialogInfo.releaseNotes, fontSize = 13.sp, lineHeight = 19.sp)
                                    if (st is OtaUiState.Downloading) {
                                        Spacer(modifier = Modifier.height(14.dp))
                                        LinearProgressIndicator(
                                            progress = { st.progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            strokeCap = StrokeCap.Round
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "正在自动下载新版… ${(st.progress * 100).toInt()}%",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    enabled = st !is OtaUiState.Downloading,
                                    onClick = { handleDownloadAndInstallOta(dialogInfo) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = when (st) {
                                            is OtaUiState.Downloading -> "下载中…"
                                            is OtaUiState.ReadyToInstall -> "立即安装"
                                            else -> "立即更新"
                                        }
                                    )
                                }
                            },
                            dismissButton = {
                                if (st !is OtaUiState.Downloading) {
                                    TextButton(
                                        onClick = {
                                            dismissedAutoUpdateVersionCode = dialogInfo.versionCode
                                            showAutoUpdateDialog = false
                                        }
                                    ) {
                                        Text("稍后再说")
                                    }
                                }
                            }
                        )
                    }
                }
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

        // 支持轻记宠物（qingji-pet）通过 DeepLink (qingjitodo://new?text=...) 或 Intent extras 自动创建待办
        val uri = intent.data
        val isDeepLink = uri?.scheme == "qingjitodo"
        val screen = (if (isDeepLink) uri?.host else null)?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra("screen")?.trim()
        val incomingText = (
            (if (isDeepLink) uri?.getQueryParameter("text") ?: uri?.getQueryParameter("query") else null)
                ?: intent.getStringExtra("text")
                ?: intent.getStringExtra("query")
            )?.trim()
        if (screen == "new" && !incomingText.isNullOrBlank()) {
            // 消费 Intent 参数，防止配置变更/重建 Activity 时重复创建
            intent.data = null
            intent.removeExtra("screen")
            intent.removeExtra("text")
            intent.removeExtra("query")

            val parsed = NaturalLanguageTodoParser.parse(incomingText)
            val finalTitle = parsed?.cleanedTitle?.takeIf { it.isNotBlank() } ?: incomingText
            val dueMillis = parsed?.dueAtMillis
            val repeatRule = parsed?.repeatRule ?: RepeatRule.NONE
            val syncCal = dueMillis != null &&
                AppPreferences.isCalendarDefaultSyncEnabled(this) &&
                CalendarSyncManager.hasCalendarPermissions(this)

            viewModel.addTodo(
                title = finalTitle,
                note = "",
                dueAtMillis = dueMillis,
                reminderEnabled = dueMillis != null,
                repeatRule = repeatRule,
                syncToCalendar = syncCal,
                onCalendarResult = if (syncCal) ::showCalendarWriteFeedback else null
            )

            // 自动切到对应日期或全部列表，让用户一眼看到刚创建的待办
            if (dueMillis != null) {
                val targetDate = java.time.Instant.ofEpochMilli(dueMillis)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
                viewModel.selectDate(targetDate)
            } else {
                viewModel.selectFilter(TodoFilter.ALL)
            }

            val timeHint = parsed?.summaryText?.let { "（$it）" }.orEmpty()
            Toast.makeText(
                this,
                "✓ 已自动创建待办：「$finalTitle」$timeHint",
                Toast.LENGTH_LONG
            ).show()
        } else if (screen == "today") {
            intent.removeExtra("screen")
            viewModel.selectFilter(TodoFilter.TODAY)
        }
    }

    private fun refreshWritableCalendars() {
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val list = CalendarSyncManager.listWritableCalendars(this@MainActivity)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                writableCalendars = list
            }
        }
    }

    private fun showCalendarWriteFeedback(outcome: CalendarSyncOutcome) {
        val msg = if (outcome.succeeded) {
            "✓ 已写入系统日历「${outcome.calendarName ?: "系统日历"}」"
        } else {
            "系统日历写入失败：${outcome.errorMessage ?: "请检查日历权限"}"
        }
        Toast.makeText(this, msg, if (outcome.succeeded) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
    }

    private fun requestCalendarPermissionIfNeeded(onResult: (Boolean) -> Unit) {
        if (CalendarSyncManager.hasCalendarPermissions(this)) {
            onResult(true)
            return
        }
        pendingCalendarPermissionCallback = onResult
        calendarPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR
            )
        )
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
                        if (release.versionCode > dismissedAutoUpdateVersionCode) {
                            showAutoUpdateDialog = true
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
