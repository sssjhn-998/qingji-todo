package com.qingji.todo

import com.qingji.todo.data.RepeatRule
import com.qingji.todo.island.IslandGestureClassifier
import com.qingji.todo.island.IslandGestureResult
import com.qingji.todo.island.IslandPlacementCalculator
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.util.NaturalLanguageTodoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandAndOtaTest {

    @Test
    fun islandPlacementSitsStrictlyBelowStatusBarAndCutout() {
        // 模拟 vivo X300 状态栏高 126px (42dp), 挖孔安全区 114px (38dp), density=3.0
        val placement = IslandPlacementCalculator.calculateBelowStatusBar(
            statusBarTopPx = 126,
            cutoutSafeTopPx = 114,
            density = 3f,
            userOffsetDp = 0
        )
        assertEquals(126, placement.safeTopPx)
        // 默认必须位于状态栏下方 4dp (126 + 12 = 138px)，绝不被状态栏遮挡或抢夺触控
        assertEquals(138, placement.windowTopY)
        assertTrue("Island window must sit below status bar", placement.windowTopY > placement.safeTopPx)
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
        assertTrue(OtaUpdateManager.compareSemver("1.4.6", "1.4.5") > 0)
        assertEquals(0, OtaUpdateManager.compareSemver("v1.4.6", "1.4.6"))
        assertTrue(OtaUpdateManager.compareSemver("1.10.0", "1.9.9") > 0)
        assertTrue(OtaUpdateManager.compareSemver("1.4.2", "1.4.6") < 0)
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
