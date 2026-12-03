package com.qingji.todo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.qingji.todo.ui.theme.AppleBlue
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreen
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleOrange
import com.qingji.todo.ui.theme.AppleOrangeDark
import com.qingji.todo.vivo.CheckableSetting
import com.qingji.todo.vivo.OriginOsHealthStatus
import com.qingji.todo.vivo.PermissionVerificationFeedback

/**
 * App 启动权限自动体检弹窗（发现缺失核心权限时自动弹出，每项点击返回后实时回检结果）
 */
@Composable
fun StartupPermissionCheckDialog(
    status: OriginOsHealthStatus,
    lastFeedback: PermissionVerificationFeedback?,
    onLaunchSetting: (CheckableSetting) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        StartupPermissionCheckCard(
            status = status,
            lastFeedback = lastFeedback,
            onLaunchSetting = onLaunchSetting,
            onDismiss = onDismiss
        )
    }
}

@Composable
fun StartupPermissionCheckCard(
    status: OriginOsHealthStatus,
    lastFeedback: PermissionVerificationFeedback?,
    onLaunchSetting: (CheckableSetting) -> Unit,
    onDismiss: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val blue = if (dark) AppleBlueDark else AppleBlue
    val green = if (dark) AppleGreenDark else AppleGreen
    val orange = if (dark) AppleOrangeDark else AppleOrange

    val items = listOf(
        CheckableSetting.NOTIFICATIONS,
        CheckableSetting.EXACT_ALARM,
        CheckableSetting.BATTERY_OPTIMIZATION,
        CheckableSetting.OVERLAY
    )
    val missingCount = status.missingCorePermissions.size

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background((if (missingCount == 0) green else blue).copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (missingCount == 0) green else blue,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (missingCount == 0) "核心权限已全部就绪" else "启动权限自动体检",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (missingCount == 0) {
                            "灵动岛、锁屏待办与准时提醒已完整激活"
                        } else {
                            "还差 $missingCount 项未开启，每项设置返回后自动验证结果"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (lastFeedback != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val fbColor = if (lastFeedback.succeeded) green else orange
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = fbColor.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (lastFeedback.succeeded) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = fbColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = lastFeedback.message,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = fbColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    items.forEachIndexed { index, setting ->
                        val granted = status.isSettingGranted(setting)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !granted) { onLaunchSetting(setting) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (granted) green else orange,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = setting.displayName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (granted) "已通过" else "去开启",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (granted) green else blue
                            )
                        }
                        if (index < items.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 43.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val nextMissing = status.missingCorePermissions.firstOrNull()
            if (nextMissing != null) {
                Button(
                    onClick = { onLaunchSetting(nextMissing) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "去开启「${nextMissing.displayName}」",
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "稍后在右上角设置中开启",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text("开始使用", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * 针对 vivo 后台高耗电/自启动（系统未暴露读取接口）返回后的确认弹窗
 */
@Composable
fun VivoManualConfirmDialog(
    onConfirmed: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认 vivo 后台权限设置", fontWeight = FontWeight.Bold) },
        text = {
            Text("由于 OriginOS 暂未开放系统级查询接口，请确认您刚才是否已在耗电管理中开启「允许后台高耗电」与「自启动」？")
        },
        confirmButton = {
            TextButton(onClick = onConfirmed) {
                Text("已确认开启", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onRetry) {
                Text("再去检查一下")
            }
        }
    )
}
