package com.qingji.todo

import com.qingji.todo.data.RepeatRule
import com.qingji.todo.island.CutoutGeometryCalculator
import com.qingji.todo.island.IslandGestureClassifier
import com.qingji.todo.island.IslandGestureResult
import com.qingji.todo.island.IslandPlacementCalculator
import com.qingji.todo.lockscreen.LockScreenVisibilityGuard
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.util.NaturalLanguageTodoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
