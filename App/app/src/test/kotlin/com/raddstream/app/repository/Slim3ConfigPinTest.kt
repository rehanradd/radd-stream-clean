package com.raddstream.app.repository
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
class Slim3ConfigPinTest {
 @Test fun remoteConfigRequestsSlim3() {
  val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "App/app/src/main").exists() }
  val repo = File(root, "App/app/src/main/kotlin/com/raddstream/app/repository/CatalogRepository.kt").readText()
  val api = File(root, "App/app/src/main/kotlin/com/raddstream/app/network/RaddStreamApi.kt").readText()
  assertTrue(repo.contains("getRemoteConfig(3, etag)"))
  assertTrue(api.contains("slim: Int = 3"))
 }
}
