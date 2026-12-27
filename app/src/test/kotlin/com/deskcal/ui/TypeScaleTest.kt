package com.deskcal.ui

import com.deskcal.ui.theme.DeskCalTypography
import org.junit.Assert.assertEquals
import org.junit.Test

class TypeScaleTest {

    @Test
    fun defaultScaleIsIdentity() {
        assertEquals(
            DeskCalTypography(1f).bodyLarge.fontSize,
            DeskCalTypography().bodyLarge.fontSize,
        )
    }

    @Test
    fun scaleMultipliesFontSizeAndLineHeight() {
        val base = DeskCalTypography(1f)
        val scaled = DeskCalTypography(1.25f)
        assertEquals(base.bodyLarge.fontSize.value * 1.25f, scaled.bodyLarge.fontSize.value, 0.001f)
        assertEquals(base.headlineSmall.lineHeight.value * 1.25f, scaled.headlineSmall.lineHeight.value, 0.001f)
        assertEquals(base.labelMedium.fontSize.value * 1.25f, scaled.labelMedium.fontSize.value, 0.001f)
    }
}
