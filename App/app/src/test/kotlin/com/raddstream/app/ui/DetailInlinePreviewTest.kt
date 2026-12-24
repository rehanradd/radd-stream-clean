package com.raddstream.app.ui
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.components.TrailerEmbed
import org.junit.Assert.*
import org.junit.Test
class DetailInlinePreviewTest {
 @Test fun previewDefaultsMutedAutoplay() { val d=AppDesignTokens(); assertTrue(d.trailerEnabled); assertTrue(d.trailerAutoplay); assertTrue(d.trailerMuted); assertEquals(1,d.detailHeroMode); assertTrue(d.trailerHeroOn("https://youtube.com/watch?v=abcdefghijk")) }
 @Test fun embedMutedAutoplayInline() { val u=TrailerEmbed.embedUrl("https://youtube.com/watch?v=abcdefghijk",true,true)!!; assertTrue(u.contains("autoplay=1")); assertTrue(u.contains("mute=1")); assertTrue(u.contains("playsinline=1")) }
}
