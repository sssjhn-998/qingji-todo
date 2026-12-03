package com.qingji.todo

import com.qingji.todo.data.RepeatRule
import com.qingji.todo.island.CutoutGeometryCalculator
import com.qingji.todo.island.IslandGestureClassifier
import com.qingji.todo.island.IslandGestureResult
import com.qingji.todo.ota.OtaUpdateManager
import com.qingji.todo.util.NaturalLanguageTodoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandAndOtaTest {

    @Test
    fun cutoutGeometryCentersPillAndClearsExpandedContent() {
        // 模拟 vivo X300 挖孔：density=3.0, 物理镜头位于 y=36px..102px (12dp..34dp), 宽 72px (24dp)
        val placement = CutoutGeometryCalculator.calculate(
            lensTopPx = 36f,
            lensBottomPx = 102f,
            lensWidthPx = 72f,
            density = 3f,
            userOffsetDp = 0
        )
        // 镜头高 22dp -> 紧凑胶囊高 32dp(96px), 镜头中心 69px -> 窗口顶部应约 69 - 48 = 21px
        assertEquals(21, placement.windowTopY)
        assertEquals(24, placement.holeWidthDp)
        assertEquals(22, placement.holeHeightDp)
        // 镜头底边在窗口内位于 (102 - 21)/3 = 27dp，展开顶部避让应 >= 33dp（完全绕开镜头）
        assertTrue("Expanded clearance must sit below camera lens", placement.expandedTopClearanceDp >= 33)
    }

    @Test
    fun islandGestureClassifierHandlesTapSwipeAndDismissAccurately() {
        val d = 3f // 420dpi / 3x density

        // 轻微抖动点击 -> 稳定识别为 TAP_TOGGLE（不因 3-5dp 手指抖动失效）
        assertEquals(
            IslandGestureResult.TAP_TOGGLE,
            IslandGestureClassifier.classify(dxPx = 3f * d, dyPx = 4f * d, density = d, taskCount = 3)
        )

        // 多任务左滑 / 右滑 -> 切换上下条（外壳不位移，仅内部切页）
        assertEquals(
            IslandGestureResult.SWIPE_NEXT,
            IslandGestureClassifier.classify(dxPx = -42f * d, dyPx = 5f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_PREV,
            IslandGestureClassifier.classify(dxPx = 42f * d, dyPx = -4f * d, density = d, taskCount = 3)
        )

        // 上滑 / 下滑 -> 收起或展开
        assertEquals(
            IslandGestureResult.SWIPE_UP,
            IslandGestureClassifier.classify(dxPx = 3f * d, dyPx = -36f * d, density = d, taskCount = 3)
        )
        assertEquals(
            IslandGestureResult.SWIPE_DOWN,
            IslandGestureClassifier.classify(dxPx = -2f * d, dyPx = 36f * d, density = d, taskCount = 3)
        )

        // 单任务大幅横滑 -> 关闭灵动岛；单任务轻横滑 -> NONE（不误关）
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
        assertTrue(OtaUpdateManager.compareSemver("1.4.5", "1.4.4") > 0)
        assertEquals(0, OtaUpdateManager.compareSemver("v1.4.5", "1.4.5"))
        assertTrue(OtaUpdateManager.compareSemver("1.10.0", "1.9.9") > 0)
        assertTrue(OtaUpdateManager.compareSemver("1.4.2", "1.4.5") < 0)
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
