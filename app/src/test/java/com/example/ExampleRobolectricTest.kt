package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.browser.AppIconManager
import com.example.browser.BrowserDownloadHelper
import com.example.browser.isWebViewAlive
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

  @Test
  fun `extension runtime parses proxy bypass and background manifest`() {
    val proxyJson = """
      {
        "value": {
          "mode": "fixed_servers",
          "rules": {
            "singleProxy": {
              "scheme": "socks5",
              "host": "vpn.example.net",
              "port": 1080
            },
            "bypassList": ["*.internal.corp", "<local>", "direct.example.com"]
          }
        }
      }
    """.trimIndent()
    val parsedProxy = com.example.extensions.ExtensionRuntimeBus.parseProxyDetails("vpn_ext", "VPN Proxy", proxyJson)
    org.junit.Assert.assertNotNull(parsedProxy)
    assertTrue(parsedProxy!!.isActiveFixedProxy)
    assertEquals("socks5", parsedProxy.scheme)
    assertEquals("vpn.example.net", parsedProxy.host)
    assertEquals(1080, parsedProxy.port)

    assertTrue(com.example.browser.DohTunnelProxy.shouldBypassProxy("localhost", parsedProxy.bypassList))
    assertTrue(com.example.browser.DohTunnelProxy.shouldBypassProxy("intranet", parsedProxy.bypassList))
    assertTrue(com.example.browser.DohTunnelProxy.shouldBypassProxy("app.internal.corp", parsedProxy.bypassList))
    assertTrue(com.example.browser.DohTunnelProxy.shouldBypassProxy("direct.example.com", parsedProxy.bypassList))
    org.junit.Assert.assertFalse(com.example.browser.DohTunnelProxy.shouldBypassProxy("trickbd.com", parsedProxy.bypassList))

    val tempDir = java.nio.file.Files.createTempDirectory("aa_ext_bg_test").toFile()
    try {
      java.io.File(tempDir, "manifest.json").writeText(
        """
          {
            "manifest_version": 3,
            "name": "Test BG",
            "version": "1.0",
            "background": {
              "service_worker": "bg/worker.js",
              "type": "module"
            }
          }
        """.trimIndent()
      )
      val entity = com.example.data.local.ExtensionEntity(
        id = "test_bg",
        name = "Test BG",
        version = "1.0",
        description = "",
        installDir = tempDir.absolutePath,
        contentScriptsJson = "[]"
      )
      val bg = com.example.extensions.ChromeExtensionManager.parseBackgroundConfig(entity)
      assertTrue(bg.hasBackground)
      assertEquals("bg/worker.js", bg.serviceWorker)
      assertTrue(bg.isModule)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `speed dial folder migration adds Account and Weather idempotently for existing users`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.BrowserDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = com.example.data.BrowserRepository(
        tabDao = db.tabDao(),
        bookmarkDao = db.bookmarkDao(),
        historyDao = db.historyDao(),
        downloadDao = db.downloadDao(),
        shortcutDao = db.shortcutDao(),
        savedPageDao = db.savedPageDao(),
        userscriptDao = db.userscriptDao(),
        savedCredentialDao = db.savedCredentialDao(),
        customAdRuleDao = db.customAdRuleDao(),
        siteSettingDao = db.siteSettingDao(),
        cosmeticRuleDao = db.cosmeticRuleDao(),
        extensionDao = db.extensionDao()
      )
      // Simulate existing install with Media folder + custom shortcut
      val mediaId = db.shortcutDao().insert(
        com.example.data.local.ShortcutEntity(title = "Media", url = "", isFolder = true, sortOrder = 0)
      )
      db.shortcutDao().insert(
        com.example.data.local.ShortcutEntity(
          title = "Custom Site",
          url = "https://custom.example.com",
          isFolder = false,
          parentFolderId = null,
          sortOrder = 1
        )
      )

      repo.ensureSeededFoldersByTitle(setOf("Account", "Weather"))
      repo.ensureSeededFoldersByTitle(setOf("Account", "Weather"))

      val all = db.shortcutDao().getAllOnce()
      val rootFolders = all.filter { it.parentFolderId == null && it.isFolder }
      assertEquals(3, rootFolders.size)
      assertTrue(rootFolders.any { it.title == "Media" && it.id == mediaId })

      val accountFolder = rootFolders.first { it.title == "Account" }
      val weatherFolder = rootFolders.first { it.title == "Weather" }
      val accountChildren = all.filter { it.parentFolderId == accountFolder.id }
      val weatherChildren = all.filter { it.parentFolderId == weatherFolder.id }

      assertTrue(accountChildren.size >= 18)
      assertTrue(accountChildren.any { it.url == "https://www.seedr.cc/files" })
      assertTrue(accountChildren.any { it.url == "https://mail.com/" })
      assertTrue(weatherChildren.size >= 3)
      assertTrue(weatherChildren.any { it.url == "https://earthquakelist.org/bangladesh/" })
      assertTrue(weatherChildren.any { it.url == "https://met.gt.tc/" })

      // Custom site preserved after folders
      val custom = all.first { it.url == "https://custom.example.com" }
      assertTrue(custom.sortOrder > weatherFolder.sortOrder)
    } finally {
      db.close()
    }
  }

  @Test
  fun `extension tab url normalizer handles chrome-extension scheme and blocks unsafe schemes`() {
    val extId = "abcdefghijklmnopabcdefghijklmnop"
    assertEquals(
      "https://ext-$extId.aabrowse.local/options.html?tab=general",
      com.example.extensions.ChromeExtensionEngine.normalizeExtensionTabUrl(
        "chrome-extension://$extId/options.html?tab=general"
      )
    )
    assertEquals(
      "https://example.com/docs",
      com.example.extensions.ChromeExtensionEngine.normalizeExtensionTabUrl("  https://example.com/docs  ")
    )
    org.junit.Assert.assertNull(
      com.example.extensions.ChromeExtensionEngine.normalizeExtensionTabUrl("javascript:alert(1)")
    )
    org.junit.Assert.assertNull(
      com.example.extensions.ChromeExtensionEngine.normalizeExtensionTabUrl("file:///etc/passwd")
    )
  }

  @Test
  fun `extension polyfill isolates multi-extension dispatchers and avoids runtimeContext typo`() {
    val extDir = java.nio.file.Files.createTempDirectory("aa_ext_polyfill_fix").toFile()
    try {
      java.io.File(extDir, "manifest.json").writeText("""{"name":"PolyExt","version":"1.0","manifest_version":3}""")
      val ext = com.example.data.local.ExtensionEntity(
        id = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
        name = "PolyExt",
        version = "1.0",
        installDir = extDir.absolutePath
      )
      val script = com.example.extensions.ChromeExtensionEngine.buildChromePolyfillScript(
        ext = ext,
        bridgeToken = "tok",
        exposeOnWindow = false,
        runtimeContext = "tab"
      )
      org.junit.Assert.assertFalse(script.contains("runtimeContext !== 'tab'"))
      assertTrue(script.contains("runtimeCtx !== 'tab'"))
      assertTrue(script.contains("window.__aaExtPendingReplies"))
      assertTrue(script.contains("window.__aaExtStorageDispatchers[extId]"))
      assertTrue(script.contains("window.__aaExtOnExternalMessage = window.__aaExtOnExternalMessage ||"))
      assertTrue(script.contains("new URL(resolvedTabUrl, baseUrl).href"))
    } finally {
      extDir.deleteRecursively()
    }
  }

  @Test
  fun `multi-entry extension payload scopes guard per entry after polyfill check`() {
    val extDir = java.nio.file.Files.createTempDirectory("aa_ext_multi_entry").toFile()
    try {
      java.io.File(extDir, "a.js").writeText("window.__aRan = true;")
      java.io.File(extDir, "b.js").writeText("window.__bRan = true;")
      val scriptsJson = """
        [
          {"matches":["https://*.example.com/*"],"excludeMatches":[],"js":["a.js"],"css":[],"runAt":"document_end","allFrames":false},
          {"matches":["https://*.example.com/*"],"excludeMatches":[],"js":["b.js"],"css":[],"runAt":"document_end","allFrames":false}
        ]
      """.trimIndent()
      val ext = com.example.data.local.ExtensionEntity(
        id = "cccccccccccccccccccccccccccccccc",
        name = "MultiEntryExt",
        version = "1.0",
        installDir = extDir.absolutePath,
        contentScriptsJson = scriptsJson
      )
      val payload = com.example.extensions.ChromeExtensionEngine.buildInjectionPayloadForPage(
        ext = ext,
        pageUrl = "https://app.example.com/home",
        targetRunAt = "document_end",
        bridgeToken = "tok"
      )
      org.junit.Assert.assertNotNull(payload)
      val body = payload!!
      val checkIdx = body.indexOf("if (!__aaNeedInject) return;")
      val polyIdx = body.indexOf("var __aaLocalChrome =")
      assertTrue(checkIdx in 0 until polyIdx)
      assertTrue(body.contains("window.__aRan = true;"))
      assertTrue(body.contains("window.__bRan = true;"))
      assertTrue(body.contains("cccccccccccccccccccccccccccccccc:document_end:0"))
      assertTrue(body.contains("cccccccccccccccccccccccccccccccc:document_end:1"))
    } finally {
      extDir.deleteRecursively()
    }
  }

  @Test
  fun `uninstallExtensionFiles cleans empty parent wrapper directory only when empty`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val extRoot = java.io.File(ctx.filesDir, "extensions")
    val wrapper = java.io.File(extRoot, "testid1234")
    val nested = java.io.File(wrapper, "sub")
    nested.mkdirs()
    java.io.File(nested, "manifest.json").writeText("{}")

    com.example.extensions.ChromeExtensionManager.uninstallExtensionFiles(nested.absolutePath)
    org.junit.Assert.assertFalse(nested.exists())
    org.junit.Assert.assertFalse(wrapper.exists())

    // Preserve wrapper if sibling remains
    val wrapper2 = java.io.File(extRoot, "testid5678")
    val nested2 = java.io.File(wrapper2, "sub")
    val sibling = java.io.File(wrapper2, "keep")
    nested2.mkdirs()
    sibling.mkdirs()
    com.example.extensions.ChromeExtensionManager.uninstallExtensionFiles(nested2.absolutePath)
    org.junit.Assert.assertFalse(nested2.exists())
    assertTrue(wrapper2.exists())
    wrapper2.deleteRecursively()
  }

  @Test
  fun `buildAutofillLoginJs includes React valueTracker reset, shadow DOM, iframes, and search exclusion`() {
    val js = com.example.browser.buildAutofillLoginJs(
      username = "user@gmail.com",
      password = "s3cr3t\"pass",
      onlyEmpty = false
    )
    assertTrue(js.contains("var u = \"user@gmail.com\""))
    assertTrue(js.contains("onlyEmpty = false"))
    assertTrue(js.contains("_valueTracker"))
    assertTrue(js.contains("InputEvent"))
    assertTrue(js.contains("shadowRoot"))
    assertTrue(js.contains("contentDocument"))
    assertTrue(js.contains("searchbox"))
    assertTrue(js.contains("isUsableInput"))
  }

  @Test
  fun `safeDestroyWebView and AuthPopupSession disposeSafely are idempotent and clear autofill`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val popupWebView = android.webkit.WebView(context)
    assertTrue(popupWebView.isWebViewAlive())

    val session = com.example.browser.AuthPopupSession(
      webView = popupWebView,
      initialUrl = "https://accounts.google.com/v3/signin/identifier?service=mail"
    )
    assertTrue(!session.isDisposed && !session.isRendererGone)
    session.markRendererGone()
    assertTrue(session.isRendererGone)

    session.disposeSafely()
    session.disposeSafely() // second call must be a safe no-op
    assertTrue(session.isDisposed)
    org.junit.Assert.assertFalse(popupWebView.isWebViewAlive())
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
      assertEquals(android.view.View.IMPORTANT_FOR_AUTOFILL_NO, popupWebView.importantForAutofill)
    }

    // Drain posted main-looper teardown runnables cleanly without throwing
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
  }

  @Test
  fun `WebViewPool evicts dead WebView safely and ignores destroyed views in get and clearAllCaches`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pool = com.example.browser.WebViewPool()
    val tab = com.example.browser.BrowserTab(
      id = "gmail_tab_test",
      url = "https://mail.google.com/",
      title = "Gmail"
    )
    val created = pool.getOrCreate(
      context = context,
      tab = tab,
      backgroundPlay = false,
      configure = {}
    )
    assertTrue(created.isWebViewAlive())
    assertEquals(created, pool.get(tab.id))

    pool.evictDeadRendererTab(tab.id, preserveStateForRestore = false)
    org.junit.Assert.assertNull(pool.get(tab.id))
    org.junit.Assert.assertFalse(created.isWebViewAlive())

    // Operations after dead-renderer eviction should be safe no-ops
    pool.clearAllCaches()
    pool.prepareForBackground(backgroundPlay = false)
    pool.onAppForegrounded(activeTabId = tab.id, backgroundPlay = false)
    pool.destroyAll()

    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
  }
}
