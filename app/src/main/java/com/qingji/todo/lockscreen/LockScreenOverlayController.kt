package com.qingji.todo.lockscreen

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleRedDark
import com.qingji.todo.util.DateTimeUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 真·锁屏悬浮苹果风待办小组件（运行于 IslandAccessibilityService 的 TYPE_ACCESSIBILITY_OVERLAY 图层）：
 * - 无需 startActivity，彻底绕过 OriginOS「后台弹出界面」拦截；
 * - 划掉关闭轻记待办后依然由系统托管常驻，按电源键亮屏 100% 直接浮现在原生锁屏时钟下方；
 * - 绝不遮挡原生锁屏时钟与底部超声波指纹，解锁瞬间（ACTION_USER_PRESENT）毫秒级自动消失。
 */
class LockScreenOverlayController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateOwner: SavedStateRegistryOwner
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var overlayView: FrameLayout? = null
    private var pendingItems by mutableStateOf<List<TodoItem>>(emptyList())

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun show(items: List<TodoItem>) {
        runOnMain {
            if (items.isEmpty()) {
                hideOnMain()
                return@runOnMain
            }
            pendingItems = items
            if (overlayView != null) return@runOnMain

            val density = context.resources.displayMetrics.density
            val screenHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                windowManager.currentWindowMetrics.bounds.height()
            } else {
                context.resources.displayMetrics.heightPixels
            }
            // 位于屏幕高度约 33% 处：完美落在原生锁屏大时钟下方、超声波指纹图标上方
            val targetTopY = (screenHeight * 0.33f).toInt()
            val cardWidthPx = (352f * density).toInt()

            val composeView = ComposeView(context).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(savedStateOwner)
                setContent {
                    LockScreenFloatingWidgetCard(
                        items = pendingItems,
                        onComplete = { item ->
                            val remaining = pendingItems.filterNot { it.id == item.id }
                            pendingItems = remaining
                            if (remaining.isEmpty()) {
                                hideOnMain()
                            }
                            scope.launch {
                                try {
                                    (context.applicationContext as TodoApplication).repository.markCompleted(item.id)
                                } catch (_: Exception) {
                                }
                            }
                        },
                        onClose = { hideOnMain() }
                    )
                }
            }

            val container = FrameLayout(context).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(savedStateOwner)
                addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED

            val params = WindowManager.LayoutParams(
                cardWidthPx,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = targetTopY
                windowAnimations = 0
            }

            try {
                windowManager.addView(container, params)
                overlayView = container
            } catch (_: Exception) {
            }
        }
    }

    fun hide() {
        runOnMain { hideOnMain() }
    }

    fun destroy() {
        runOnMain {
            hideOnMain()
            scope.cancel()
        }
    }

    private fun hideOnMain() {
        overlayView?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        overlayView = null
    }
}

@Composable
private fun LockScreenFloatingWidgetCard(
    items: List<TodoItem>,
    onComplete: (TodoItem) -> Unit,
    onClose: () -> Unit
) {
    if (items.isEmpty()) return
    val now = System.currentTimeMillis()
    val overdueCount = items.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, now) }
    val visible = items.take(4)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xDC1C1C1E),
        border = BorderStroke(0.7.dp, Color(0x30FFFFFF)),
        shadowElevation = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "提醒事项",
                    color = AppleBlueDark,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = items.size.toString(),
                    color = Color.White,
                    fontSize = 16.sp,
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
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C2E))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "暂时收起",
                        tint = Color(0xFFAEAEB2),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(thickness = 0.6.dp, color = Color(0xFF2E2E32))

            visible.forEachIndexed { idx, item ->
                val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, false, now)
                val dueLabel = item.dueAtMillis?.let {
                    val formatted = DateTimeUtil.formatDueLabel(it, now)
                    if (overdue) "逾期 $formatted" else formatted
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onComplete(item) }
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(19.dp)
                                .clip(CircleShape)
                                .border(
                                    1.8.dp,
                                    if (overdue) AppleRedDark else Color(0xFF8E8E93),
                                    CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (dueLabel != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = dueLabel,
                            color = if (overdue) AppleRedDark else Color(0xFF98989F),
                            fontSize = 11.sp,
                            fontWeight = if (overdue) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
                if (idx < visible.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 29.dp),
                        thickness = 0.5.dp,
                        color = Color(0xFF2E2E32)
                    )
                }
            }

            if (items.size > visible.size) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "还有 ${items.size - visible.size} 项待办 · 解锁查看全部",
                    color = Color(0xFF8E8E93),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 29.dp)
                )
            }
        }
    }
}
