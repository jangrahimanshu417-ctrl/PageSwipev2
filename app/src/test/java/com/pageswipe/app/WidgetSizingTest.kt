package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSizingTest {

    @Test
    fun shortLandscapeCellsGetTheOneRowLayouts() {
        assertEquals(WidgetForm.SHORT, WidgetSizing.dosePlan(250f, 80f).form)
        assertEquals(WidgetForm.SHORT, WidgetSizing.tonightPlan(250f, 110f).form)
    }

    @Test
    fun wideShortWidgetsGetTheLedgerLayouts() {
        assertEquals(WidgetForm.WIDE, WidgetSizing.dosePlan(520f, 110f).form)
        assertEquals(WidgetForm.WIDE, WidgetSizing.tonightPlan(520f, 90f).form)
        assertEquals(WidgetForm.STANDARD, WidgetSizing.dosePlan(520f, 260f).form)
    }

    @Test
    fun bodyLinesNeverExceedTheHeight() {
        var h = 140f
        while (h <= 400f) {
            val plan = WidgetSizing.dosePlan(300f, h)
            assertTrue(82f + plan.bodyLines * 21f <= h || plan.bodyLines == 2)
            h += 10f
        }
        assertEquals(0, WidgetSizing.tonightPlan(250f, 60f).bodyLines)
        assertEquals(0, WidgetSizing.dosePlan(250f, 44f).bodyLines)
    }

    @Test
    fun unknownSizesFallBackToTheStandardSlip() {
        assertEquals(WidgetForm.STANDARD, WidgetSizing.dosePlan(0f, 0f).form)
    }
}
