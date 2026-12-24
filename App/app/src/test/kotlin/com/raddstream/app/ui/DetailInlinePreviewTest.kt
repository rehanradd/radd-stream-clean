package com.raddstream.app.ui
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.components.TrailerEmbed
import com.raddstream.app.ui.screens.detailHeroTapEnabled
import com.raddstream.app.ui.screens.detailStorylineItemKey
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
 @Test fun startedTrailerPlaysAtOnceNoSecondTap() {
  // Poster tap loads a playing embed, not a paused one.
  val u=TrailerEmbed.startedEmbedUrl("https://youtube.com/watch?v=abcdefghijk",true)!!
  assertTrue(u.contains("autoplay=1")); assertTrue(u.contains("mute=1"))
 }
 @Test fun youtubeWrapperReportsErrorInsteadOfBlackPage() {
  // APK4673: direct embed load = black Error 153 page, no fallback.
  // Wrapper rides the IFrame API with a real origin; onError falls
  // back to poster art, onReady is when the player may show.
  val html=TrailerEmbed.embedHtml("https://youtube.com/watch?v=abcdefghijk",true)!!
  assertTrue(html.contains("iframe_api"))
  assertTrue(html.contains("videoId:'abcdefghijk'"))
  assertTrue(html.contains("RaddTrailer.onError"))
  assertTrue(html.contains("RaddTrailer.onReady"))
  assertTrue(html.contains("origin:'https://www.youtube-nocookie.com'"))
  assertEquals(
   "https://www.youtube-nocookie.com/",
   TrailerEmbed.embedBaseUrl("https://www.youtube-nocookie.com/embed/abcdefghijk"),
  )
  // Unrecognised trailer links never reach the WebView.
  assertEquals(null, TrailerEmbed.embedHtml("https://example.com/watch?v=abcdefghijk",true))
  assertEquals(null, TrailerEmbed.embedHtml(null,true))
 }
 @Test fun embedErrorWordsDetected() {
  assertTrue(TrailerEmbed.pageTextIsEmbedError("\"Video unavailable\""))
  assertTrue(TrailerEmbed.pageTextIsEmbedError("Error 153"))
  assertTrue(TrailerEmbed.pageTextIsEmbedError("Watch this video on YouTube"))
  assertFalse(TrailerEmbed.pageTextIsEmbedError("Official Trailer"))
  assertFalse(TrailerEmbed.pageTextIsEmbedError(null))
 }
 @Test fun storylineSlotPerTitle() {
  assertTrue(detailStorylineItemKey(1,"a") != detailStorylineItemKey(2,"b"))
 }
}
