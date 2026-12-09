package com.example

import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun appVersion_is150WithAutoBuildNumber() {
    assertEquals("1.5.0", BuildConfig.VERSION_NAME)
    assertTrue(BuildConfig.BUILD_NUMBER >= 1)
    assertTrue(BuildConfig.VERSION_CODE >= 10_500_001)
    assertTrue(BuildConfig.FULL_VERSION_LABEL.startsWith("1.5.0"))
  }
}
