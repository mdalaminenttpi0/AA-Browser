package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.browser.AppIconManager
import com.example.browser.BrowserDownloadHelper
import com.example.data.prefs.BrowserIconEffect
import org.junit.Assert.assertEquals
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
    assertEquals("AA browse", appName)
  }

  @Test
  fun `launch intro raw resource is bundled and readable`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    context.resources.openRawResource(R.raw.launch_intro).use { stream ->
      val header = ByteArray(16)
      val bytesRead = stream.read(header)
      assertTrue(bytesRead > 0)
    }
  }

  @Test
  fun `app icon manager switches launcher activity aliases cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager

    // Switching away from NORMAL and then back through all icon aliases exercises every transition
    val sequence = BrowserIconEffect.entries.filter { it != BrowserIconEffect.NORMAL } + BrowserIconEffect.NORMAL
    sequence.forEach { targetEffect ->
      assertTrue(AppIconManager.applyLauncherAppIcon(context, targetEffect))
      val targetState = pm.getComponentEnabledSetting(
        ComponentName(context.packageName, AppIconManager.aliasClassNameFor(targetEffect))
      )
      assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, targetState)

      BrowserIconEffect.entries
        .filter { it != targetEffect }
        .forEach { otherEffect ->
          val otherState = pm.getComponentEnabledSetting(
            ComponentName(context.packageName, AppIconManager.aliasClassNameFor(otherEffect))
          )
          assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, otherState)
        }
    }
  }

  @Test
  fun `download helper validates scheme and creates unique entity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val invalid = BrowserDownloadHelper.prepareDownloadEntity(context, "javascript:alert(1)")
    assertTrue(invalid.isFailure)

    val valid = BrowserDownloadHelper.prepareDownloadEntity(
      context = context,
      url = "https://example.com/files/guide.pdf",
      mimeType = "application/pdf"
    )
    assertTrue(valid.isSuccess)
    val entity = valid.getOrThrow()
    assertTrue(entity.fileName.endsWith(".pdf"))
    assertEquals("application/pdf", entity.mimeType)
  }

  @Test
  fun `extension engine shares lexical scope, serves CORS assets, and bootstraps CSP-safe popups`() {
    val extDir = java.nio.file.Files.createTempDirectory("aa_ext_robolectric").toFile()
    try {
      java.io.File(extDir, "manifest.json").writeText("""{"name":"TestExt","version":"1.0","manifest_version":3}""")
      java.io.File(extDir, "lib.js").writeText("const sharedHelper = () => 42;")
      java.io.File(extDir, "content.js").writeText("console.log(sharedHelper());")
      java.io.File(extDir, "style.css").writeText("body { background: url('chrome-extension://__MSG_@@extension_id__/bg.png'); }")
      java.io.File(extDir, "data.json").writeText("""{"ok":true}""")
      java.io.File(extDir, "popup.html").writeText("""<html><head><title>Pop</title></head><body>Hi</body></html>""")

      val extEntity = com.example.data.local.ExtensionEntity(
        id = "abcdefghijklmnopabcdefghijklmnop",
        name = "TestExt",
        version = "1.0",
        installDir = extDir.absolutePath,
        popupPath = "popup.html",
        contentScriptsJson = """[{"matches":["https://example.com/*"],"excludeMatches":[],"js":["lib.js","content.js"],"css":["style.css"],"runAt":"document_idle","allFrames":false}]"""
      )

      val payload = com.example.extensions.ChromeExtensionEngine.buildInjectionPayloadForPage(
        ext = extEntity,
        pageUrl = "https://example.com/page",
        targetRunAt = "document_idle",
        bridgeToken = "tok-1"
      )
      org.junit.Assert.assertNotNull(payload)
      assertEquals(1, Regex("""\(function\(chrome,\s*browser\)\s*\{""").findAll(payload!!).count())
      assertTrue(payload.contains("window.__aaExtInjected"))
      org.junit.Assert.assertFalse(payload.contains("__MSG_@@extension_id__"))
      assertTrue(payload.replace("\\/", "/").contains("chrome-extension://abcdefghijklmnopabcdefghijklmnop/bg.png"))

      val jsonAsset = com.example.extensions.ChromeExtensionEngine.interceptExtensionAssetRequest(
        ext = extEntity,
        requestUrl = "${com.example.extensions.ChromeExtensionEngine.extensionVirtualBaseUrl(extEntity.id)}data.json",
        bridgeToken = "tok-1"
      )
      org.junit.Assert.assertNotNull(jsonAsset)
      assertEquals("*", jsonAsset!!.responseHeaders["Access-Control-Allow-Origin"])

      val chromeExtSchemeAsset = com.example.extensions.ChromeExtensionEngine.interceptExtensionAssetRequest(
        ext = extEntity,
        requestUrl = "chrome-extension://${extEntity.id}/data.json",
        bridgeToken = "tok-1"
      )
      org.junit.Assert.assertNotNull(chromeExtSchemeAsset)
      assertEquals(200, chromeExtSchemeAsset!!.statusCode)

      val popupHtmlResp = com.example.extensions.ChromeExtensionEngine.interceptExtensionAssetRequest(
        ext = extEntity,
        requestUrl = "${com.example.extensions.ChromeExtensionEngine.extensionVirtualBaseUrl(extEntity.id)}popup.html",
        bridgeToken = "tok-1"
      )
      org.junit.Assert.assertNotNull(popupHtmlResp)
      val popupHtmlText = popupHtmlResp!!.data.bufferedReader().readText()
      assertTrue(popupHtmlText.contains("""<script src="/__aa_ext_bootstrap.js"></script>"""))

      val bootstrapResp = com.example.extensions.ChromeExtensionEngine.interceptExtensionAssetRequest(
        ext = extEntity,
        requestUrl = "${com.example.extensions.ChromeExtensionEngine.extensionVirtualBaseUrl(extEntity.id)}__aa_ext_bootstrap.js",
        bridgeToken = "tok-1"
      )
      org.junit.Assert.assertNotNull(bootstrapResp)
      val bootstrapJs = bootstrapResp!!.data.bufferedReader().readText()
      assertTrue(bootstrapJs.contains("window.chrome = window.__aaExtChrome"))
      assertTrue(bootstrapJs.contains("if (typeof keys === 'function')"))
    } finally {
      extDir.deleteRecursively()
    }
  }
}
