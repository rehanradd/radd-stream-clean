package com.raddstream.app.ui.screens
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
class FullscreenGreySeriesGeneric20261227Test {
 private fun src(p:String)=listOf(File(p),File("App/$p"),File("../$p")).first{it.exists()}.readText()
 @Test fun fullscreenIntentTitleKeyedAndConsumed(){
  val s=src("app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
  assertTrue(s.contains("playerIntentExpanded by rememberSaveable(detailPostKey)"))
  assertTrue(s.contains("suppressRotateExpand by rememberSaveable(detailPostKey)"))
  assertTrue(s.split("playerIntentExpanded = false").size>=4)
 }
 @Test fun greyNoneRetryOnlyOnceAndWireQualityChoke(){
  val vm=src("app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt")
  assertTrue(vm.contains("downloadNoneAutoRetryScope != capturedPrepareScope"))
  assertTrue(vm.contains("prepareDownloadForDetail(autoRetry = true)"))
  val repo=src("app/src/main/kotlin/com/raddstream/app/repository/CatalogRepository.kt")
  assertTrue(repo.split("wireQualityOrNull(quality)").size>=3)
 }
}
