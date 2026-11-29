package com.example.freebook

import com.example.freebook.ui.reader.sanitizeTocDisplayTitle
import org.junit.Assert.assertEquals
import org.junit.Test

class TocTitleSanitizerUnitTest {

    @Test
    fun stripsStandardLeadingBulletAndSpaces() {
        assertEquals(
            "We (Abraham) Describe Ourselves as Teachers",
            sanitizeTocDisplayTitle("\u2022 We (Abraham) Describe Ourselves as Teachers")
        )
        assertEquals(
            "You Have an Inner Being",
            sanitizeTocDisplayTitle("  \u2022\u00A0 You Have an Inner Being  ")
        )
        assertEquals(
            "You Are Valuable to All-That-Is",
            sanitizeTocDisplayTitle("\u2022You Are Valuable to All-That-Is")
        )
    }

    @Test
    fun stripsAlternativeAndRepeatedUnicodeBullets() {
        assertEquals("Subtopic One", sanitizeTocDisplayTitle("\u25E6 Subtopic One"))
        assertEquals("Subtopic Two", sanitizeTocDisplayTitle("\u00B7 Subtopic Two"))
        assertEquals("Subtopic Three", sanitizeTocDisplayTitle("\u25AA Subtopic Three"))
        assertEquals("Subtopic Four", sanitizeTocDisplayTitle("\u25CF \u2022 Subtopic Four"))
        assertEquals("Subtopic Five", sanitizeTocDisplayTitle("\uFEFF\u200B\u2022 Subtopic Five"))
    }

    @Test
    fun preservesNumbersEllipsesAndMidTitleDots() {
        assertEquals("1.2 Overview", sanitizeTocDisplayTitle("1.2 Overview"))
        assertEquals("...And Then It Began", sanitizeTocDisplayTitle("...And Then It Began"))
        assertEquals("Part I \u00B7 Introduction", sanitizeTocDisplayTitle("Part I \u00B7 Introduction"))
        assertEquals("Stage Two: Interrupted Attention", sanitizeTocDisplayTitle("Stage Two: Interrupted Attention"))
    }

    @Test
    fun fallsBackSafelyWhenTitleIsOnlyBulletsOrBlank() {
        assertEquals("\u2022", sanitizeTocDisplayTitle("\u2022"))
        assertEquals("", sanitizeTocDisplayTitle("   "))
    }
}
