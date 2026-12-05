package com.qingji.todo.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ui.QuickAddActivity
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleRedDark
import com.qingji.todo.ui.theme.QingJiTheme
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.DayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 真·锁屏苹果风待办小组件页（基于 showWhenLocked + 系统锁屏壁纸透传）：
 * - 按电源键亮屏瞬间直接呈现在锁屏壁纸上，不依赖系统是否拦截锁屏通知；
 * - 无需解锁即可逐条点击圆圈勾选待办，支持右上角 + 快捷新建；
 * - 上滑或点击底部按钮立即关闭返回系统解锁，一旦指纹/人脸解锁成功（ACTION_USER_PRESENT）自动销毁不打扰。
 */
class LockScreenWidgetActivity : ComponentActivity() {

    private var isPreviewMode = false
    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && !isPreviewMode) {
                finishWithoutAnimation()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPreviewMode = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(false)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        enableEdgeToEdge()

        if (!isPreviewMode) {
            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_EXPORTED
            )
            unlockReceiverRegistered = true
        }

        val repo = (application as TodoApplication).repository

        setContent {
            QingJiTheme(darkTheme = true) {
                val allItems by repo.todosFlow.collectAsState(initial = emptyList())
                val pendingItems = remember(allItems) { allItems.filter { !it.isCompleted } }

                LockScreenWidgetScreen(
                    pendingItems = pendingItems,
                    isPreviewMode = isPreviewMode,
                    onComplete = { item ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            repo.markCompleted(item.id)
                        }
                    },
                    onQuickAdd = {
                        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                        if (km.isKeyguardLocked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                                override fun onDismissSucceeded() {
                                    openQuickAddAndFinish()
                                }
                            })
                        } else {
                            openQuickAddAndFinish()
                        }
                    },
                    onDismiss = { finishWithoutAnimation() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 非预览模式下如果此时已经处于解锁状态，立即自动收起，绝不挡住桌面
        if (!isPreviewMode) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (!km.isKeyguardLocked) {
                finishWithoutAnimation()
            }
        }
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) {
            try {
                unregisterReceiver(unlockReceiver)
            } catch (_: Exception) {
            }
            unlockReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun openQuickAddAndFinish() {
        startActivity(
            Intent(this, QuickAddActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        finishWithoutAnimation()
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_PREVIEW_MODE = "extra_preview_mode"

        fun createIntent(context: Context, previewMode: Boolean = false): Intent {
            return Intent(context, LockScreenWidgetActivity::class.java).apply {
                putExtra(EXTRA_PREVIEW_MODE, previewMode)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }
        }
    }
}

@Composable
fun LockScreenWidgetScreen(
    pendingItems: List<TodoItem>,
    isPreviewMode: Boolean = false,
    onComplete: (TodoItem) -> Unit,
    onQuickAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val dateTime = remember(nowMillis) { LocalDateTime.now() }
    val dateLabel = remember(dateTime.toLocalDate()) {
        dateTime.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA))
    }
    val timeLabel = remember(dateTime.hour, dateTime.minute) {
        dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val overdueCount = remember(pendingItems, nowMillis) {
        pendingItems.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, nowMillis) }
    }

    var accumulatedUpDrag = 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0x780A1224),
                        Color(0x9A0D162B),
                        Color(0xB8090F1E)
                    )
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { accumulatedUpDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        accumulatedUpDrag += dragAmount
                        if (accumulatedUpDrag < -110f) {
                            onDismiss()
                        }
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 24.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isPreviewMode) "$dateLabel · 锁屏小组件预览" else dateLabel,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = timeLabel,
                color = Color.White,
                fontSize = 68.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2).sp
            )

            Spacer(modifier = Modifier.height(22.dp))

            // 苹果风毛玻璃待办小组件卡片
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xDC1C1C1E),
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                shadowElevation = 14.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "提醒事项",
                            color = AppleBlueDark,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = pendingItems.size.toString(),
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (overdueCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AppleRedDark.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "$overdueCount 项逾期",
                                    color = AppleRedDark,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(AppleBlueDark)
                                .clickable(onClick = onQuickAdd),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "快速新建",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(thickness = 0.6.dp, color = Color(0xFF2E2E32))

                    if (pendingItems.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = AppleGreenDark,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "今日待办已全部完成",
                                color = Color(0xFFAEAEB2),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        val periodGroups = remember(pendingItems) { DateTimeUtil.groupByDayPeriod(pendingItems) }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 276.dp)
                        ) {
                            periodGroups.forEachIndexed { groupIdx, group ->
                                val periodAccent = when (group.period) {
                                    DayPeriod.MORNING -> Color(0xFFFFD166)
                                    DayPeriod.AFTERNOON -> Color(0xFFFFB36B)
                                    DayPeriod.EVENING -> Color(0xFF9F9EFF)
                                    DayPeriod.UNSCHEDULED -> Color(0xFF8E8E93)
                                }
                                item(key = "ls_period_${group.period.name}") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = if (groupIdx == 0) 8.dp else 10.dp, bottom = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(periodAccent)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = group.period.sectionLabel,
                                            color = periodAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                itemsIndexed(group.items, key = { _, item -> item.id }) { idx, item ->
                                    val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, false, nowMillis)
                                    val timeOnly = item.dueAtMillis?.let { DateTimeUtil.formatTimeOnly(it) }
                                    val shortDateTag = item.dueAtMillis?.let { DateTimeUtil.formatShortDateTag(it, nowMillis) }
                                    val periodLine = when {
                                        timeOnly == null -> "未定时"
                                        shortDateTag != null -> "$shortDateTag·${group.period.shortLabel}"
                                        else -> group.period.shortLabel
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onComplete(item) }
                                            .padding(vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // 左侧：时间 + 上午/下午/晚上
                                        Column(
                                            modifier = Modifier.width(50.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = timeOnly ?: "全天",
                                                color = if (overdue) AppleRedDark else Color.White,
                                                fontSize = if (timeOnly != null) 13.5.sp else 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = periodLine,
                                                color = if (overdue) AppleRedDark else periodAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(2.dp)
                                                .height(26.dp)
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(if (overdue) AppleRedDark else periodAccent)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        // 中间：标题与备注
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (item.note.isNotBlank()) {
                                                Text(
                                                    text = item.note,
                                                    color = Color(0xFF8E8E93),
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        // 右侧：完成状态胶囊
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (overdue) Color(0x38FF453A) else Color(0x26FFFFFF)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clip(CircleShape)
                                                        .border(
                                                            1.5.dp,
                                                            if (overdue) AppleRedDark else Color(0xFFAEAEB2),
                                                            CircleShape
                                                        )
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = if (overdue) "已逾期" else "未完成",
                                                    color = if (overdue) AppleRedDark else Color(0xFFE5E5EA),
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                    if (idx < group.items.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 70.dp),
                                            thickness = 0.5.dp,
                                            color = Color(0xFF2E2E32)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 底部留白给超声波指纹区，同时提供清晰的点击/上滑返回解锁胶囊
            Surface(
                onClick = onDismiss,
                shape = RoundedCornerShape(22.dp),
                color = Color(0x55FFFFFF),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isPreviewMode) "上滑或点击关闭预览" else "上滑或点击返回解锁",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
