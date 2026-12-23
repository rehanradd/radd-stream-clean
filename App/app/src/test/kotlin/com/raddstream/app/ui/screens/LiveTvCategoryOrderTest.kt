package com.raddstream.app.ui.screens
import org.junit.Assert.assertEquals
import org.junit.Test
class LiveTvCategoryOrderTest {
 @Test fun userFirstOrder() {
  assertEquals(listOf("news","sports","entertainment","movies","kids","music","religious","education","travel","other"),
   liveTvCategoryOrder(listOf("education","travel","news","other","movies","sports","religious","music","kids","entertainment")))
 }
}
