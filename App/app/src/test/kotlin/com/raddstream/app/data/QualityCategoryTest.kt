package com.raddstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityCategoryTest {
    @Test fun spansMapActualHeightsToUserLabels() {
        assertEquals("144p", QualityCategory.labelForHeight(144))
        assertEquals("240p", QualityCategory.labelForHeight(240))
        assertEquals("360p", QualityCategory.labelForHeight(360))
        assertEquals("480p", QualityCategory.labelForHeight(421))
        assertEquals("480p", QualityCategory.labelForHeight(540))
        assertEquals("480p", QualityCategory.labelForHeight(600))
        assertEquals("720p", QualityCategory.labelForHeight(601))
        assertEquals("720p", QualityCategory.labelForHeight(692))
        assertEquals("720p", QualityCategory.labelForHeight(900))
        assertEquals("1080p", QualityCategory.labelForHeight(901))
        assertEquals("1080p", QualityCategory.labelForHeight(1040))
        assertEquals("1080p", QualityCategory.labelForHeight(1260))
        assertEquals("1440p", QualityCategory.labelForHeight(1440))
        assertEquals("2160p", QualityCategory.labelForHeight(2160))
    }
    @Test fun sameCategoryNeverExactFilters() {
        assertTrue(QualityCategory.sameCategory("540p", "480p"))
        assertTrue(QualityCategory.sameCategory("692p", "HD"))
        assertTrue(QualityCategory.sameCategory("1040p", "1080p"))
        assertFalse(QualityCategory.sameCategory("540p", "720p"))
        assertFalse(QualityCategory.sameCategory("unspecified", "720p"))
    }

    @Test fun wireQualityUnknownNeverSent() {
        assertNull(QualityCategory.wireQualityOrNull("unknown"))
        assertNull(QualityCategory.wireQualityOrNull("unspecified"))
        assertNull(QualityCategory.wireQualityOrNull("standard"))
        assertNull(QualityCategory.wireQualityOrNull("quality unknown"))
        assertNull(QualityCategory.wireQualityOrNull(""))
        assertEquals("720p", QualityCategory.wireQualityOrNull("720p"))
        assertEquals("480p", QualityCategory.labelOf("480p_or_lower"))
        assertTrue(QualityCategory.sameCategory("480p_or_lower", "480p"))
    }
}
