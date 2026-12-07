package com.qingji.todo

import com.qingji.todo.data.ImagePathCodec
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoItem
import com.qingji.todo.island.CutoutGeometryCalculator
import com.qingji.todo.island.IslandGestureClassifier
import com.qingji.todo.island.IslandGestureResult
import com.qingji.todo.island.IslandPlacementCalculator
import com.qingji.todo.lockscreen.LockScreenLayoutPolicy
import com.qingji.todo.lockscreen.LockScreenVisibilityGuard
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.DayPeriod
import com.qingji.todo.util.NaturalLanguageTodoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class IslandAndOtaTest {

    @Test
    fun topLayerCutoutGeometryWrapsCameraLensAndClearsExpandedContent() {
        // 无障碍顶层模式（TYPE_ACCESSIBILITY_OVERLAY）：包裹 vivo X300 物理挖孔 y=36..102px
        val placement = CutoutGeometryCalculator.calculate(
            lensTopPx = 36f,
            lensBottomPx = 102f,
            lensWidthPx = 72f,
            density = 3f,
            userOffsetDp = 0
        )
        assertEquals(21, placement.windowTopY)
        assertEquals(24, placement.holeWidthDp)
        assertEquals(22, placement.holeHeightDp)
        assertTrue("Expanded top clearance must stay below camera lens", placement.expandedTopClearanceDp >= 33)
    }

    @Test
    fun fallbackIslandPlacementSitsStrictlyBelowStatusBarAndCutout() {
        // 普通悬浮窗回退模式：确保位于状态栏正下方 4dp，绝不被遮挡
        val placement = IslandPlacementCalculator.calculateBelowStatusBar(
            statusBarTopPx = 126,
            cutoutSafeTopPx = 114,
            density = 3f,
            userOffsetDp = 0
        )
        assertEquals(126, placement.safeTopPx)
        assertEquals(138, placement.windowTopY)
        assertTrue("Fallback island window must sit below status bar", placement.windowTopY > placement.safeTopPx)
    }

    @Test
    fun islandGestureClassifierHandlesTapSwipeAndDismissAccurately() {
        val d = 3f

        assertEquals(
            IslandGestureResult.TAP_TOGGLE,
            IslandGestureClassifier.classify(dxPx = 3f * d, dyPx = 4f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_NEXT,
            IslandGestureClassifier.classify(dxPx = -42f * d, dyPx = 5f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_PREV,
            IslandGestureClassifier.classify(dxPx = 42f * d, dyPx = -4f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_UP,
            IslandGestureClassifier.classify(dxPx = 3f * d, dyPx = -36f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_DOWN,
            IslandGestureClassifier.classify(dxPx = -2f * d, dyPx = 36f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_DISMISS,
            IslandGestureClassifier.classify(dxPx = -90f * d, dyPx = 4f * d, density = d, taskCount = 1)
        )
        assertEquals(
            IslandGestureResult.NONE,
            IslandGestureClassifier.classify(dxPx = -35f * d, dyPx = 4f * d, density = d, taskCount = 1)
        )
    }

    @Test
    fun semverComparisonHandlesMultiDigitVersions() {
        assertTrue(OtaUpdateManager.compareSemver("1.5.2", "1.5.1") > 0)
        assertEquals(0, OtaUpdateManager.compareSemver("v1.5.2", "1.5.2"))
        assertTrue(OtaUpdateManager.compareSemver("1.10.0", "1.9.9") > 0)
        assertTrue(OtaUpdateManager.compareSemver("1.4.2", "1.5.2") < 0)
    }

    @Test
    fun realtimeOtaTagDiscoveryPicksHighestOtaTagAndExtractsRepo() {
        val repo1 = OtaUpdateManager.extractGithubOwnerRepo("https://cdn.jsdelivr.net/gh/sssjhn-998/qingji-todo@ota/version.json")
        assertEquals("sssjhn-998" to "qingji-todo", repo1)

        val repo2 = OtaUpdateManager.extractGithubOwnerRepo("https://cdn.jsdelivr.net/gh/sssjhn-998/qingji-todo@ota-v1.5.1/version.json")
        assertEquals("sssjhn-998" to "qingji-todo", repo2)

        val repo3 = OtaUpdateManager.extractGithubOwnerRepo("https://sssjhn-998.github.io/qingji-todo/version.json")
        assertEquals("sssjhn-998" to "qingji-todo", repo3)

        val latest = OtaUpdateManager.pickLatestOtaTag(
            listOf("1.5.2", "ota-v1.4.9", "ota-v1.5.2", "ota-v1.5.1", "ota-v1.10.0")
        )
        assertEquals("ota-v1.10.0", latest)
    }

    @Test
    fun lockScreenVisibilityGuardHidesImmediatelyOnBiometricAuth() {
        // 处于锁屏且未验证指纹：保持显示
        assertEquals(false, LockScreenVisibilityGuard.shouldHide(isKeyguardLocked = true, isDeviceSecure = true, isDeviceLocked = true))
        // 指纹/人脸刚通过瞬间（isDeviceLocked 立刻变 false，但锁屏动画还在播放 isKeyguardLocked=true）：必须立刻隐藏！
        assertEquals(true, LockScreenVisibilityGuard.shouldHide(isKeyguardLocked = true, isDeviceSecure = true, isDeviceLocked = false))
        // 无密码滑动锁屏：仍在锁屏界面保持显示，划开后立刻隐藏
        assertEquals(false, LockScreenVisibilityGuard.shouldHide(isKeyguardLocked = true, isDeviceSecure = false, isDeviceLocked = false))
        assertEquals(true, LockScreenVisibilityGuard.shouldHide(isKeyguardLocked = false, isDeviceSecure = false, isDeviceLocked = false))
    }

    @Test
    fun naturalLanguageParserRecognizesTimeAndRepeat() {
        val parsed1 = NaturalLanguageTodoParser.parse("明天下午3点开会")
        assertNotNull(parsed1)
        assertEquals("开会", parsed1!!.cleanedTitle)
        assertEquals(RepeatRule.NONE, parsed1.repeatRule)

        val parsed2 = NaturalLanguageTodoParser.parse("工作日9点打卡")
        assertNotNull(parsed2)
        assertEquals("打卡", parsed2!!.cleanedTitle)
        assertEquals(RepeatRule.WEEKDAYS, parsed2.repeatRule)
    }

    @Test
    fun dayPeriodClassifiesMorningAfternoonEveningAndGroupsInOrder() {
        val zone = ZoneId.of("Asia/Shanghai")
        fun ts(day: Int, hour: Int, minute: Int): Long =
            LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

        assertEquals(DayPeriod.MORNING, DateTimeUtil.getDayPeriod(ts(5, 0, 0), zone))
        assertEquals(DayPeriod.MORNING, DateTimeUtil.getDayPeriod(ts(5, 11, 59), zone))
        assertEquals(DayPeriod.AFTERNOON, DateTimeUtil.getDayPeriod(ts(5, 12, 0), zone))
        assertEquals(DayPeriod.AFTERNOON, DateTimeUtil.getDayPeriod(ts(5, 17, 59), zone))
        assertEquals(DayPeriod.EVENING, DateTimeUtil.getDayPeriod(ts(5, 18, 0), zone))
        assertEquals(DayPeriod.EVENING, DateTimeUtil.getDayPeriod(ts(5, 23, 59), zone))
        assertEquals(DayPeriod.UNSCHEDULED, DateTimeUtil.getDayPeriod(null, zone))

        val now = ts(5, 10, 0)
        assertEquals("09:30", DateTimeUtil.formatTimeOnly(ts(5, 9, 30), zone))
        assertNull(DateTimeUtil.formatShortDateTag(ts(5, 14, 0), now, zone))
        assertEquals("明天", DateTimeUtil.formatShortDateTag(ts(6, 9, 0), now, zone))
        assertEquals("昨天", DateTimeUtil.formatShortDateTag(ts(4, 20, 0), now, zone))

        val items = listOf(
            TodoItem(id = 1, title = "晚间复盘", dueAtMillis = ts(5, 21, 0), isCompleted = false),
            TodoItem(id = 2, title = "无定时灵感", dueAtMillis = null, isCompleted = false),
            TodoItem(id = 3, title = "上午已完成", dueAtMillis = ts(5, 8, 0), isCompleted = true),
            TodoItem(id = 4, title = "下午开会", dueAtMillis = ts(5, 15, 30), isCompleted = false),
            TodoItem(id = 5, title = "上午晨会", dueAtMillis = ts(5, 9, 30), isCompleted = false)
        )
        val groups = DateTimeUtil.groupByDayPeriod(items, zone)
        assertEquals(
            listOf(DayPeriod.MORNING, DayPeriod.AFTERNOON, DayPeriod.EVENING, DayPeriod.UNSCHEDULED),
            groups.map { it.period }
        )
        // 上午分组内未完成排在已完成前
        assertEquals(listOf(5L, 3L), groups[0].items.map { it.id })
        assertEquals(listOf(4L), groups[1].items.map { it.id })
        assertEquals(listOf(1L), groups[2].items.map { it.id })
        assertEquals(listOf(2L), groups[3].items.map { it.id })
    }

    @Test
    fun lockScreenOverlayBoundsStayStrictlyAboveFingerprintZone() {
        val devices = listOf(
            2400 to 3.0f, // 常见 1080×2400 全面屏
            2800 to 3.5f, // vivo X 系列 1.5K 屏
            3200 to 4.0f, // 2K 屏
            1920 to 3.0f  // 紧凑 16:9 屏
        )
        for ((heightPx, density) in devices) {
            val bounds = LockScreenLayoutPolicy.computeOverlayBounds(heightPx, density)
            val bottomPx = bounds.topYPx + bounds.maxHeightPx
            assertTrue(
                "Overlay top must clear lock screen clock/weather on ${heightPx}px",
                bounds.topYPx >= (heightPx * 0.35f).toInt()
            )
            assertTrue(
                "Overlay bottom ($bottomPx) must stay strictly above fingerprint zone (${bounds.safeBottomYPx}) on ${heightPx}px",
                bottomPx <= bounds.safeBottomYPx
            )
            assertTrue(
                "Overlay bottom must leave clear gap before 68% fingerprint ring on ${heightPx}px",
                bottomPx < (heightPx * 0.68f).toInt()
            )
            assertTrue("Max height must be positive", bounds.maxHeightDp > 100f)
        }
    }

    @Test
    fun imagePathCodecHandlesEncodeDecodeAndDeduplication() {
        assertEquals(emptyList<String>(), ImagePathCodec.decode(null))
        assertEquals(emptyList<String>(), ImagePathCodec.decode(""))
        assertEquals(emptyList<String>(), ImagePathCodec.decode("not-json"))

        val encoded = ImagePathCodec.encode(listOf("/a/1.jpg", " /a/1.jpg ", "", "/a/2.jpg"))
        assertEquals(listOf("/a/1.jpg", "/a/2.jpg"), ImagePathCodec.decode(encoded))
    }
}
