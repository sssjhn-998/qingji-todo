package com.qingji.todo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.SubTask
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.data.TodoItem
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.NaturalLanguageTodoParser
import com.qingji.todo.util.TodoImageStorage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoEditorSheet(
    editingItem: TodoItem?,
    initialDueAtMillis: Long? = null,
    defaultSyncToCalendar: Boolean = false,
    calendarPermissionGranted: Boolean = false,
    onRequestCalendarPermission: (onResult: (Boolean) -> Unit) -> Unit = { it(false) },
    onAddSystemAlarm: (title: String, dueAtMillis: Long, repeatRule: RepeatRule) -> Boolean = { _, _, _ -> false },
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        note: String,
        dueAtMillis: Long?,
        reminderEnabled: Boolean,
        repeatRule: RepeatRule,
        category: TodoCategory,
        subtasks: List<SubTask>,
        syncToCalendar: Boolean,
        systemAlarmAdded: Boolean,
        imagePaths: List<String>
    ) -> Unit,
    onDelete: ((TodoItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }

    var title by remember(editingItem, initialDueAtMillis) { mutableStateOf(editingItem?.title.orEmpty()) }
    var note by remember(editingItem, initialDueAtMillis) { mutableStateOf(editingItem?.note.orEmpty()) }
    var imagePaths by remember(editingItem, initialDueAtMillis) { mutableStateOf(editingItem?.imagePaths().orEmpty()) }
    var isUploadingImage by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var dueAtMillis by remember(editingItem, initialDueAtMillis) {
        mutableStateOf(editingItem?.dueAtMillis ?: initialDueAtMillis)
    }
    var reminderEnabled by remember(editingItem, initialDueAtMillis) {
        mutableStateOf(editingItem?.reminderEnabled ?: (initialDueAtMillis != null))
    }
    var repeatRule by remember(editingItem) { mutableStateOf(editingItem?.repeatEnum() ?: RepeatRule.NONE) }
    var category by remember(editingItem) { mutableStateOf(editingItem?.categoryEnum() ?: TodoCategory.GENERAL) }
    var subtasks by remember(editingItem) { mutableStateOf(editingItem?.subtasks().orEmpty()) }
    var syncToCalendar by remember(editingItem) {
        mutableStateOf(
            if (editingItem != null) {
                editingItem.syncToCalendar
            } else {
                defaultSyncToCalendar && calendarPermissionGranted
            }
        )
    }
    var addSystemAlarmOnSave by remember(editingItem) { mutableStateOf(false) }
    var systemAlarmAdded by remember(editingItem) { mutableStateOf(editingItem?.systemAlarmAdded ?: false) }
    var nlpDismissed by remember(editingItem) { mutableStateOf(false) }

    var newSubtaskText by remember { mutableStateOf("") }
    var showCustomPicker by remember { mutableStateOf(false) }

    val rawNlpSuggestion = remember(title) { NaturalLanguageTodoParser.parse(title) }
    // 仅在尚未设置时间且未被本次编辑忽略时展示智能识别胶囊（不覆盖已有待办的既定时间）
    val activeNlpSuggestion = if (dueAtMillis == null && !nlpDismissed) rawNlpSuggestion else null

    val applyDueTime: (Long) -> Unit = { picked ->
        dueAtMillis = picked
        reminderEnabled = true
        if (editingItem == null && defaultSyncToCalendar && calendarPermissionGranted) {
            syncToCalendar = true
        }
    }

    LaunchedEffect(editingItem) {
        if (editingItem == null) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (editingItem == null) "新提醒" else "编辑提醒",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (editingItem != null && onDelete != null) {
                    IconButton(onClick = { onDelete(editingItem) }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除提醒",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { Text("试试输入：明天上午三点开会 或 工作日9点打卡") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            // 自然语言智能识别胶囊：展示「识别时间 · 清洗后标题」，支持一键应用与忽略
            if (activeNlpSuggestion != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    title = activeNlpSuggestion.cleanedTitle
                                    applyDueTime(activeNlpSuggestion.dueAtMillis)
                                    repeatRule = activeNlpSuggestion.repeatRule
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "智能识别：${activeNlpSuggestion.previewLabel(title)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "一键应用",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    title = activeNlpSuggestion.cleanedTitle
                                    applyDueTime(activeNlpSuggestion.dueAtMillis)
                                    repeatRule = activeNlpSuggestion.repeatRule
                                }
                            )
                            Text(
                                text = "忽略",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable {
                                    nlpDismissed = true
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (imagePaths.isEmpty()) "备注与图片（选填）" else "备注与图片（已传 ${imagePaths.size}/${TodoImageStorage.MAX_IMAGES_PER_TODO} 张）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("添加详细备注、地点或链接（选填）") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            TodoImageAttachmentStrip(
                imagePaths = imagePaths,
                isUploading = isUploadingImage,
                onPickUris = { uris ->
                    val remain = TodoImageStorage.MAX_IMAGES_PER_TODO - imagePaths.size
                    if (remain <= 0) return@TodoImageAttachmentStrip
                    scope.launch {
                        isUploadingImage = true
                        try {
                            val saved = TodoImageStorage.savePickedImages(context, uris, remain)
                            if (saved.isNotEmpty()) {
                                imagePaths = (imagePaths + saved).distinct().take(TodoImageStorage.MAX_IMAGES_PER_TODO)
                            }
                        } finally {
                            isUploadingImage = false
                        }
                    }
                },
                onRemovePath = { path ->
                    imagePaths = imagePaths.filterNot { it == path }
                },
                onPreviewPath = { path ->
                    previewImagePath = path
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 清单分组选择
            Text(
                text = "分组",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TodoCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(cat.dotColor())
                            )
                        },
                        label = { Text(cat.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 提醒时间
            Text(
                text = "提醒时间",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = false,
                    onClick = { applyDueTime(DateTimeUtil.inHours(1)) },
                    label = { Text("1小时后") }
                )
                FilterChip(
                    selected = false,
                    onClick = { applyDueTime(DateTimeUtil.nextQuickTimeToday(20, 0)) },
                    label = { Text("今晚 20:00") }
                )
                FilterChip(
                    selected = false,
                    onClick = { applyDueTime(DateTimeUtil.tomorrowAt(9, 0)) },
                    label = { Text("明早 09:00") }
                )
                FilterChip(
                    selected = dueAtMillis != null,
                    onClick = { showCustomPicker = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("选日期时间") }
                )
            }

            if (dueAtMillis != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showCustomPicker = true }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = DateTimeUtil.formatDueLabel(dueAtMillis!!),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "修改 ›",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    dueAtMillis = null
                                    reminderEnabled = false
                                    repeatRule = RepeatRule.NONE
                                    syncToCalendar = false
                                    addSystemAlarmOnSave = false
                                    nlpDismissed = true
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除时间",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("清除")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "到期灵动岛与通知提醒",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "支持前 10 分钟灵动岛倒计时与到点准时提示",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { reminderEnabled = it }
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        // 同步到系统日历开关
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EventAvailable,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "同步到系统日历",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = if (syncToCalendar) {
                                            "保存时自动同步日程与重复周期至系统日历"
                                        } else {
                                            "同步到 vivo 系统日历，完成或删除时自动移除"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = syncToCalendar,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        if (calendarPermissionGranted) {
                                            syncToCalendar = true
                                        } else {
                                            onRequestCalendarPermission { granted ->
                                                if (granted) {
                                                    syncToCalendar = true
                                                }
                                            }
                                        }
                                    } else {
                                        syncToCalendar = false
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        // 添加系统闹钟入口（新建支持保存时自动添加开关；编辑支持一键直写系统闹钟）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AlarmAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (editingItem == null) "同时添加系统闹钟" else "系统闹钟",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = when {
                                            editingItem == null -> "保存时写入系统时钟响铃（自动带入标题与重复）"
                                            systemAlarmAdded -> "已同步至系统时钟，点击可按当前时间重新添加"
                                            else -> "一键将 ${DateTimeUtil.formatTimeOnly(dueAtMillis!!)} 写入系统时钟响铃"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (editingItem == null) {
                                Switch(
                                    checked = addSystemAlarmOnSave,
                                    onCheckedChange = { addSystemAlarmOnSave = it }
                                )
                            } else {
                                Surface(
                                    onClick = {
                                        val due = dueAtMillis ?: return@Surface
                                        val alarmTitle = title.trim().ifBlank { editingItem.title }
                                        val launched = onAddSystemAlarm(alarmTitle, due, repeatRule)
                                        if (launched) {
                                            systemAlarmAdded = true
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = if (systemAlarmAdded) "重新添加" else "添加闹钟",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "重复周期",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RepeatRule.entries.forEach { rule ->
                                FilterChip(
                                    selected = repeatRule == rule,
                                    onClick = { repeatRule = rule },
                                    label = { Text(rule.label) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 子任务拆解区
            Text(
                text = if (subtasks.isEmpty()) "子任务步骤（选填）" else "子任务步骤 (${subtasks.count { it.isDone }}/${subtasks.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (subtasks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        subtasks.forEach { sub ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        subtasks = subtasks.map {
                                            if (it.id == sub.id) it.copy(isDone = !it.isDone) else it
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (sub.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (sub.isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = sub.title,
                                    fontSize = 14.sp,
                                    color = if (sub.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    textDecoration = if (sub.isDone) TextDecoration.LineThrough else TextDecoration.None,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { subtasks = subtasks.filterNot { it.id == sub.id } },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "删除子步骤",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newSubtaskText,
                    onValueChange = { newSubtaskText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("添加子步骤…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Surface(
                    onClick = {
                        val clean = newSubtaskText.trim()
                        if (clean.isNotEmpty()) {
                            subtasks = subtasks + SubTask(title = clean)
                            newSubtaskText = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "添加子步骤",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    val finalSubs = if (newSubtaskText.trim().isNotEmpty()) {
                        subtasks + SubTask(title = newSubtaskText.trim())
                    } else subtasks
                    if (title.isNotBlank()) {
                        // 新建待办未手动设时间（或编辑原本无时间待办且改写了标题）时，若未忽略则默认自动应用智能识别
                        val shouldAutoApplyNlp = activeNlpSuggestion != null && (
                            editingItem == null ||
                                (editingItem.dueAtMillis == null && title.trim() != editingItem.title.trim())
                            )
                        val finalTitle = if (shouldAutoApplyNlp) activeNlpSuggestion!!.cleanedTitle else title.trim()
                        val finalDue = if (shouldAutoApplyNlp) activeNlpSuggestion!!.dueAtMillis else dueAtMillis
                        val finalReminder = if (shouldAutoApplyNlp) true else reminderEnabled
                        val finalRepeat = if (shouldAutoApplyNlp) activeNlpSuggestion!!.repeatRule else repeatRule
                        val finalSyncCalendar = if (finalDue != null) {
                            if (shouldAutoApplyNlp && editingItem == null) {
                                defaultSyncToCalendar && calendarPermissionGranted
                            } else {
                                syncToCalendar
                            }
                        } else {
                            false
                        }
                        var finalAlarmAdded = systemAlarmAdded && finalDue != null
                        if (editingItem == null && addSystemAlarmOnSave && finalDue != null) {
                            val launched = onAddSystemAlarm(finalTitle, finalDue, finalRepeat)
                            if (launched) {
                                finalAlarmAdded = true
                            }
                        }

                        onSave(
                            finalTitle,
                            note.trim(),
                            finalDue,
                            finalReminder,
                            finalRepeat,
                            category,
                            finalSubs,
                            finalSyncCalendar,
                            finalAlarmAdded,
                            imagePaths
                        )
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (editingItem == null) "保存提醒" else "保存修改",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showCustomPicker) {
        CustomDateTimePickerFlow(
            initialMillis = dueAtMillis,
            onDismiss = { showCustomPicker = false },
            onConfirm = { picked ->
                applyDueTime(picked)
                showCustomPicker = false
            }
        )
    }

    previewImagePath?.let { path ->
        TodoImagePreviewDialog(
            imagePath = path,
            onDismiss = { previewImagePath = null }
        )
    }
}
