package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `lunar calendar handles standard and far-future boundaries`() {
    val normal = com.example.core.tools.DomainToolsEngine.toLunarDate(2026, 12, 27)
    org.junit.Assert.assertNull(normal.boundaryNote)
    val farFuture = com.example.core.tools.DomainToolsEngine.toLunarDate(2500, 1, 1)
    org.junit.Assert.assertNotNull(farFuture.boundaryNote)
  }

  @Test
  fun `fx error formatting produces clear fallback messages`() {
    val timeoutMsg = com.example.data.remote.FxRateFetcher.readableNetworkError(java.net.SocketTimeoutException())
    val hostMsg = com.example.data.remote.FxRateFetcher.readableNetworkError(java.net.UnknownHostException())
    org.junit.Assert.assertTrue(timeoutMsg.contains("超时"))
    org.junit.Assert.assertTrue(hostMsg.contains("网络"))
  }

  @Test
  fun `ai translator parses markdown json and verifies via local engine while catching bad dimensions`() {
    val preset = com.example.core.engine.CalcPresetConfig()
    val rawValid = """
      ```json
      {
        "mode": "expression",
        "expression": "(3 kg + 200 g) to lb",
        "csv": "",
        "unitNote": "公斤转磅",
        "explanation": "先统一为质量再换算"
      }
      ```
    """.trimIndent()
    val validOut = com.example.core.ai.AiTranslatorEngine.parseAiResponseJson(rawValid, preset)
    assertTrue(validOut.verifiedResult is com.example.core.engine.EvaluationResult.Success)

    val rawBadDim = """{"mode":"expression","expression":"3 m + 2 kg","csv":"","unitNote":"","explanation":"bad"}"""
    val badOut = com.example.core.ai.AiTranslatorEngine.parseAiResponseJson(rawBadDim, preset)
    assertTrue(badOut.verifiedResult is com.example.core.engine.EvaluationResult.Error)

    org.junit.Assert.assertEquals(
      com.example.core.ai.AiProviderPreset.DISABLED,
      com.example.core.ai.AiProviderPreset.fromId("DISABLED")
    )
    org.junit.Assert.assertFalse(com.example.core.ai.AiProviderPreset.LOCAL_OLLAMA.requiresApiKey)
  }
}
