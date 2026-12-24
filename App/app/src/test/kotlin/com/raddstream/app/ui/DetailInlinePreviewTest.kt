package com.raddstream.app.ui
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.components.TrailerEmbed
import com.raddstream.app.ui.screens.detailHeroTapEnabled
import org.junit.Assert.*
import org.junit.Test
class DetailInlinePreviewTest {
 @Test fun previewDefaultsMutedAutoplay() { val d=AppDesignTokens(); assertTrue(d.trailerEnabled); assertTrue(d.trailerAutoplay); assertTrue(d.trailerMuted); assertEquals(1,d.detailHeroMode); assertTrue(d.trailerHeroOn("https://youtube.com/watch?v=abcdefghijk")) }
 @Test fun heroTapQueuesWhileLoadingButStaysHonest() {
  // Loading optimistic hero: tap queues through playPrimary.
  assertTrue(detailHeroTapEnabled(playEnabled=false, optimisticLoading=true, kidsBlocked=false, playFeatureShown=true))
  // Loaded playable title: tap plays.
  assertTrue(detailHeroTapEnabled(playEnabled=true, optimisticLoading=false, kidsBlocked=false, playFeatureShown=true))
  // Known-unplayable loaded title: dead, no fake tap.
  assertFalse(detailHeroTapEnabled(playEnabled=false, optimisticLoading=false, kidsBlocked=false, playFeatureShown=true))
  // Kids-blocked and panel play-off always dead.
  assertFalse(detailHeroTapEnabled(playEnabled=true, optimisticLoading=true, kidsBlocked=true, playFeatureShown=true))
  assertFalse(detailHeroTapEnabled(playEnabled=true, optimisticLoading=true, kidsBlocked=false, playFeatureShown=false))
 }
 @Test fun embedMutedAutoplayInline() { val u=TrailerEmbed.embedUrl("https://youtube.com/watch?v=abcdefghijk",true,true)!!; assertTrue(u.contains("autoplay=1")); assertTrue(u.contains("mute=1")); assertTrue(u.contains("playsinline=1")) }
}
