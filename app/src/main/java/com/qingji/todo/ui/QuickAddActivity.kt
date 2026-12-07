package com.qingji.todo.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.reminder.CalendarSyncManager
import com.qingji.todo.ui.components.CustomDateTimePickerFlow
import com.qingji.todo.ui.components.TodoImageAttachmentStrip
import com.qingji.todo.ui.components.TodoImagePreviewDialog
import com.qingji.todo.ui.theme.QingJiTheme
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.NaturalLanguageTodoParser
import com.qingji.todo.util.TodoImageStorage
import kotlinx.coroutines.launch

/**
 * 桌面小组件 / 锁屏触发的透明快记浮窗（内置自然语言智能解析与可选日历同步）
 */
class QuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = (application as TodoApplication).repository
        val hasCalendarPerm = CalendarSyncManager.hasCalendarPermissions(this)
        val defaultCalendarSync = hasCalendarPerm && AppPreferences.isCalendarDefaultSyncEnabled(this)

        setContent {
            QingJiTheme {
                val scope = rememberCoroutineScope()
                QuickAddOverlay(
                    calendarPermissionGranted = hasCalendarPerm,
                    defaultSyncToCalendar = defaultCalendarSync,
                    onDismiss = { finish() },
                    onSave = { title, note, imagePaths, dueAtMillis, repeatRule, category, syncToCalendar ->
                        scope.launch {
                            var calendarToast: String? = null
                            repository.addTodo(
                                title = title,
                                note = note,
                                dueAtMillis = dueAtMillis,
                                reminderEnabled = dueAtMillis != null,
                                repeatRule = repeatRule,
                                category = category,
                                syncToCalendar = syncToCalendar && dueAtMillis != null && hasCalendarPerm,
                                imagePaths = imagePaths,
                                onCalendarResult = { outcome ->
                                    calendarToast = if (outcome.succeeded) {
                                        "已添加待办并同步至日历「${outcome.calendarName ?: "系统日历"}」"
                                    } else {
                                        "已保存待办，日历同步失败：${outcome.errorMessage}"
                                    }
                                }
                            )
                            Toast.makeText(
                                this@QuickAddActivity,
                                calendarToast ?: "已添加到待办并同步桌面卡片",
                                Toast.LENGTH_SHORT
                            ).show()
                            finish()
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun QuickAddOverlay(
    calendarPermissionGranted: Boolean = false,
    defaultSyncToCalendar: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        note: String,
        imagePaths: List<String>,
        dueAtMillis: Long?,
        repeatRule: RepeatRule,
        category: TodoCategory,
        syncToCalendar: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showNoteField by remember { mutableStateOf(false) }
    var showImageBar by remember { mutableStateOf(false) }
    var imagePaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var isUploadingImage by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var dueAtMillis by remember { mutableStateOf<Long?>(null) }
    var repeatRule by remember { mutableStateOf(RepeatRule.NONE) }
    var category by remember { mutableStateOf(TodoCategory.GENERAL) }
    var syncToCalendar by remember { mutableStateOf(defaultSyncToCalendar) }
    var nlpDismissed by remember { mutableStateOf(false) }
    var showCustomPicker by remember { mutableStateOf(false) }

    val rawNlpSuggestion = remember(title) { NaturalLanguageTodoParser.parse(title) }
    val activeNlpSuggestion = if (dueAtMillis == null && !nlpDismissed) rawNlpSuggestion else null

    val performSave: () -> Unit = {
        if (title.isNotBlank()) {
            val auto = activeNlpSuggestion
            if (auto != null) {
                onSave(auto.cleanedTitle, note.trim(), imagePaths, auto.dueAtMillis, auto.repeatRule, category, syncToCalendar)
            } else {
                onSave(title.trim(), note.trim(), imagePaths, dueAtMillis, repeatRule, category, syncToCalendar && dueAtMillis != null)
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "快速新建提醒",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    placeholder = { Text("输入内容，如：明天上午三点开会") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { performSave() })
                )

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
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        title = activeNlpSuggestion.cleanedTitle
                                        dueAtMillis = activeNlpSuggestion.dueAtMillis
                                        repeatRule = activeNlpSuggestion.repeatRule
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "识别到：${activeNlpSuggestion.previewLabel(title)}",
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
                                    text = "应用",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        title = activeNlpSuggestion.cleanedTitle
                                        dueAtMillis = activeNlpSuggestion.dueAtMillis
                                        repeatRule = activeNlpSuggestion.repeatRule
                                    }
                                )
                                Text(
                                    text = "忽略",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clickable { nlpDismissed = true }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 快捷备注与上传图片开关行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = showNoteField || note.isNotBlank(),
                        onClick = { showNoteField = !showNoteField },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (note.isNotBlank()) "已写备注" else "添加备注",
                                fontSize = 12.sp
                            )
                        }
                    )
                    FilterChip(
                        selected = showImageBar || imagePaths.isNotEmpty(),
                        onClick = { showImageBar = !showImageBar },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (imagePaths.isNotEmpty()) "图片 (${imagePaths.size})" else "上传图片",
                                fontSize = 12.sp
                            )
                        }
                    )
                }

                if (showNoteField) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("输入备注信息（选填）") },
                        minLines = 2,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                if (showImageBar || imagePaths.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TodoImageAttachmentStrip(
                        imagePaths = imagePaths,
                        isUploading = isUploadingImage,
                        thumbSize = 64.dp,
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
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 分组快速点选
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TodoCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(cat.dotColor())
                                )
                            },
                            label = { Text(cat.label, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = dueAtMillis == null && activeNlpSuggestion == null,
                        onClick = {
                            dueAtMillis = null
                            repeatRule = RepeatRule.NONE
                            nlpDismissed = true
                        },
                        label = { Text("不设提醒") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAtMillis = DateTimeUtil.inHours(1) },
                        label = { Text("1小时后") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAtMillis = DateTimeUtil.nextQuickTimeToday(20, 0) },
                        label = { Text("今晚 20:00") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAtMillis = DateTimeUtil.tomorrowAt(9, 0) },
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
                    if (calendarPermissionGranted && (dueAtMillis != null || activeNlpSuggestion != null)) {
                        FilterChip(
                            selected = syncToCalendar,
                            onClick = { syncToCalendar = !syncToCalendar },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.EventAvailable,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text("同步日历", fontSize = 12.sp) }
                        )
                    }
                }

                if (dueAtMillis != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        val repText = if (repeatRule != RepeatRule.NONE) " · ${repeatRule.label}" else ""
                        Text(
                            text = "将在 ${DateTimeUtil.formatDueLabel(dueAtMillis!!)}$repText 提醒",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = performSave,
                    enabled = title.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(text = "保存并返回", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showCustomPicker) {
        CustomDateTimePickerFlow(
            initialMillis = dueAtMillis,
            onDismiss = { showCustomPicker = false },
            onConfirm = { picked ->
                dueAtMillis = picked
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
