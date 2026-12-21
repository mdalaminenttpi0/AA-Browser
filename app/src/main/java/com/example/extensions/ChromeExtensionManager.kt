package com.example.extensions

import android.content.Context
import android.net.Uri
import com.example.browser.DohHttpTransport
import com.example.data.local.ExtensionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.Proxy
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class FeaturedChromeExtension(
    val id: String,
    val name: String,
    val summary: String,
    val category: String
)

val FEATURED_CHROME_EXTENSIONS = listOf(
    FeaturedChromeExtension(
        id = "eimadpbcbfnmbkopoojfekhnkhdbieeh",
        name = "Dark Reader",
        summary = "Dark theme for every website. Take care of your eyes using dark mode on web pages.",
        category = "Appearance"
    ),
    FeaturedChromeExtension(
        id = "ddkjiahejlhfcafbddmgiahcphecmpfh",
        name = "uBlock Origin Lite",
        summary = "An efficient content & ad blocker built for modern browsers.",
        category = "Privacy"
    ),
    FeaturedChromeExtension(
        id = "mnjggcdmjocbbbhaepdhchncahnbgone",
        name = "SponsorBlock",
        summary = "Skip sponsorships, intros, and outros on YouTube videos automatically.",
        category = "Video"
    ),
    FeaturedChromeExtension(
        id = "bcjindcccaagfpapjjmafapmmgkkhgoa",
        name = "JSON Formatter",
        summary = "Makes JSON responses easy to read with collapsible syntax highlighting.",
        category = "Developer"
    ),
    FeaturedChromeExtension(
        id = "clngdbkpkpeebahjckkjfobafhncgmne",
        name = "Stylus",
        summary = "Redesign the web with custom CSS userstyles and themes.",
        category = "Styling"
    ),
    FeaturedChromeExtension(
        id = "gebbhagfogifgggkldgodflihgfeippi",
        name = "Return YouTube Dislike",
        summary = "Restores dislike counts on YouTube video pages.",
        category = "Video"
    )
)

object ChromeExtensionManager {

    private const val CWS_STABLE_CHROME_VERSION = "134.0.6998.165"
    private const val CWS_FALLBACK_CHROME_VERSION = "131.0.6778.200"
    private const val CWS_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$CWS_STABLE_CHROME_VERSION Safari/537.36"

    private val EXT_ID_REGEX = Regex("""(?:^|[^a-p0-9])([a-p]{32})(?:[^a-p0-9]|$)""")
    private val CODEBASE_URL_REGEX = Regex("""codebase\s*=\s*["'](https://[^"']+)["']""", RegexOption.IGNORE_CASE)

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val resolved = runCatching { DohHttpTransport.resolveAddresses(hostname) }.getOrNull()
                    return if (!resolved.isNullOrEmpty()) resolved else Dns.SYSTEM.lookup(hostname)
                }
            })
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun extractChromeExtensionId(input: String): String? {
        val trimmed = input.trim().lowercase(Locale.ROOT)
        if (trimmed.matches(Regex("^[a-p]{32}$"))) return trimmed
        return EXT_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun isChromeWebStoreUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("chromewebstore.google.com") || lower.contains("chrome.google.com/webstore")
    }

    internal fun buildChromeWebStoreCandidateUrls(extId: String): List<String> {
        val cleanId = extId.trim().lowercase(Locale.ROOT)
        return listOf(
            "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=$CWS_STABLE_CHROME_VERSION&acceptformat=crx2,crx3&x=id%3D${cleanId}%26installsource%3Dondemand%26uc",
            "https://clients2.google.com/service/update2/crx?response=redirect&os=linux&arch=x86-64&os_arch=x86-64&nacl_arch=x86-64&prod=chromecrx&prodchannel=stable&prodversion=$CWS_STABLE_CHROME_VERSION&acceptformat=crx2,crx3&x=id%3D${cleanId}%26installsource%3Dondemand%26uc",
            "https://clients2.google.com/service/update2/crx?response=redirect&os=win&arch=x64&os_arch=x86-64&nacl_arch=x86-64&prod=chromecrx&prodchannel=stable&prodversion=$CWS_FALLBACK_CHROME_VERSION&acceptformat=crx2,crx3&x=id%3D${cleanId}%26uc",
            "https://clients2.google.com/service/update2/crx?response=redirect&os=linux&arch=x86-64&os_arch=x86-64&nacl_arch=x86-64&prod=chromiumcrx&prodchannel=stable&prodversion=$CWS_FALLBACK_CHROME_VERSION&acceptformat=crx2,crx3&x=id%3D${cleanId}%26uc"
        )
    }

    internal fun extractCodebaseFromUpdateXml(xmlBody: String): String? {
        return CODEBASE_URL_REGEX.find(xmlBody)?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
    }

    suspend fun installFromChromeWebStore(
        context: Context,
        idOrUrl: String
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val extId = extractChromeExtensionId(idOrUrl)
                ?: throw IllegalArgumentException("Invalid Chrome Web Store link or 32-char Extension ID")

            val tempFile = File(context.cacheDir, "cws_${extId}.crx")
            val candidates = buildChromeWebStoreCandidateUrls(extId)
            var lastError: Throwable? = null
            var downloaded = false

            for (url in candidates) {
                val attempt = runCatching {
                    downloadWithRedirects(url, tempFile)
                    detectZipOffset(tempFile)
                }
                if (attempt.isSuccess) {
                    downloaded = true
                    break
                }
                tempFile.delete()
                lastError = attempt.exceptionOrNull()
            }

            if (!downloaded) {
                val xmlUrl =
                    "https://clients2.google.com/service/update2/crx?prodversion=$CWS_STABLE_CHROME_VERSION&acceptformat=crx2,crx3&x=id%3D${extId}%26uc"
                val xmlAttempt = runCatching {
                    val xml = fetchTextWithRedirects(xmlUrl)
                    val codebaseUrl = extractCodebaseFromUpdateXml(xml)
                        ?: throw IllegalStateException("Chrome Web Store did not provide a downloadable package")
                    downloadWithRedirects(codebaseUrl, tempFile)
                    detectZipOffset(tempFile)
                }
                if (xmlAttempt.isSuccess) {
                    downloaded = true
                } else {
                    tempFile.delete()
                    lastError = xmlAttempt.exceptionOrNull() ?: lastError
                }
            }

            if (!downloaded) {
                throw (lastError ?: IllegalStateException("Unable to download extension from Chrome Web Store"))
            }

            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = extId,
                sourceUrl = "https://chromewebstore.google.com/detail/$extId"
            )
            tempFile.delete()
            entity
        }
    }

    suspend fun installFromLocalUri(
        context: Context,
        uri: Uri
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val tempFile = File(context.cacheDir, "local_ext_${System.currentTimeMillis()}.crx")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open selected extension file")

            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = null,
                sourceUrl = uri.toString()
            )
            tempFile.delete()
            entity
        }
    }

    suspend fun installFromDirectPackageUrl(
        context: Context,
        packageUrl: String
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val tempFile = File(context.cacheDir, "dl_ext_${System.currentTimeMillis()}.crx")
            downloadWithRedirects(packageUrl, tempFile)
            val extId = extractChromeExtensionId(packageUrl)
            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = extId,
                sourceUrl = packageUrl
            )
            tempFile.delete()
            entity
        }
    }

    fun uninstallExtensionFiles(installDir: String) {
        runCatching { File(installDir).deleteRecursively() }
    }

    private fun fetchTextWithRedirects(startUrl: String): String {
        var currentUrl = startUrl.trim()
        var redirects = 0
        while (redirects < 8) {
            val parsedUrl = URL(currentUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true) ||
                com.example.browser.WebSecurityPolicy.isPrivateOrLocalHost(parsedUrl.host)
            ) {
                throw IllegalStateException("Extension metadata must load over public HTTPS")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", CWS_USER_AGENT)
                .header("Accept", "application/xml,text/xml,*/*")
                .build()
            downloadClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code in 300..399) {
                    val loc = response.header("Location")
                        ?: throw IllegalStateException("Empty redirect from Chrome Web Store")
                    val nextUrl = URL(parsedUrl, loc)
                    if (!nextUrl.protocol.equals("https", ignoreCase = true) ||
                        com.example.browser.WebSecurityPolicy.isPrivateOrLocalHost(nextUrl.host)
                    ) {
                        throw IllegalStateException("Unsafe redirect blocked while fetching extension metadata")
                    }
                    currentUrl = nextUrl.toString()
                    redirects++
                    return@use
                }
                if (code == 204 || code !in 200..299) {
                    throw IllegalStateException("Chrome Web Store returned HTTP $code")
                }
                return response.body?.string().orEmpty()
            }
        }
        throw IllegalStateException("Too many redirects from Chrome Web Store")
    }

    private fun downloadWithRedirects(startUrl: String, targetFile: File) {
        var currentUrl = startUrl.trim()
        var redirects = 0
        while (redirects < 8) {
            val parsedUrl = URL(currentUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true) ||
                com.example.browser.WebSecurityPolicy.isPrivateOrLocalHost(parsedUrl.host)
            ) {
                throw IllegalStateException("Extension packages must load over public HTTPS")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", CWS_USER_AGENT)
                .header("Accept", "application/x-chrome-extension,application/octet-stream,*/*")
                .build()
            downloadClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code in 300..399) {
                    val loc = response.header("Location")
                        ?: throw IllegalStateException("Empty redirect from Chrome Web Store")
                    val nextUrl = URL(parsedUrl, loc)
                    if (!nextUrl.protocol.equals("https", ignoreCase = true) ||
                        com.example.browser.WebSecurityPolicy.isPrivateOrLocalHost(nextUrl.host)
                    ) {
                        throw IllegalStateException("Unsafe redirect blocked while downloading extension")
                    }
                    currentUrl = nextUrl.toString()
                    redirects++
                    return@use
                }
                if (code == 204 || code !in 200..299) {
                    throw IllegalStateException("Chrome Web Store returned HTTP $code")
                }
                val body = response.body
                    ?: throw IllegalStateException("Empty extension package response from Chrome Web Store")
                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            total += read
                            if (total > 80L * 1024L * 1024L) {
                                throw IllegalStateException("Extension package exceeds 80 MB limit")
                            }
                            output.write(buf, 0, read)
                        }
                    }
                }
                if (targetFile.length() < 32L) {
                    targetFile.delete()
                    throw IllegalStateException("Chrome Web Store returned an empty package")
                }
                return
            }
        }
        throw IllegalStateException("Too many redirects from Chrome Web Store")
    }

    private fun unpackAndParsePackage(
        context: Context,
        packageFile: File,
        explicitExtId: String?,
        sourceUrl: String
    ): ExtensionEntity {
        val extId = explicitExtId ?: ("local_" + UUID.randomUUID().toString().replace("-", "").take(16))
        val extensionsRoot = File(context.filesDir, "extensions").apply { mkdirs() }
        val targetDir = File(extensionsRoot, extId)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        val zipOffset = detectZipOffset(packageFile)
        FileInputStream(packageFile).use { rawFis ->
            var remaining = zipOffset
            while (remaining > 0) {
                val skipped = rawFis.skip(remaining)
                if (skipped <= 0) break
                remaining -= skipped
            }
            extractZipStream(BufferedInputStream(rawFis), targetDir)
        }

        // Flatten if archive wrapped files inside a single subfolder
        val effectiveDir = locateManifestRoot(targetDir)
        val manifestFile = File(effectiveDir, "manifest.json")
        if (!manifestFile.exists()) {
            targetDir.deleteRecursively()
            throw IllegalStateException("Package does not contain a valid manifest.json")
        }

        val manifest = JSONObject(manifestFile.readText())
        val locales = ChromeExtensionEngine.loadLocalesMap(effectiveDir)

        val rawName = manifest.optString("name", extId)
        val rawDesc = manifest.optString("description", "")
        val resolvedName = resolveMessage(rawName, locales).ifBlank { extId }
        val resolvedDesc = resolveMessage(rawDesc, locales)
        val version = manifest.optString("version", "1.0")

        val iconRel = findBestIconPath(manifest)
        val iconFullPath = iconRel?.let { ChromeExtensionEngine.resolveSafeFile(effectiveDir, it)?.takeIf { f -> f.exists() }?.absolutePath }

        val popupPath = findPopupPath(manifest)
        val optionsPath = findOptionsPath(manifest)

        val parsedScripts = JSONArray()
        val csArr = manifest.optJSONArray("content_scripts")
        if (csArr != null) {
            for (i in 0 until csArr.length()) {
                val item = csArr.optJSONObject(i) ?: continue
                val rawRunAt = item.optString("run_at", "document_idle").lowercase(Locale.ROOT)
                val normalizedRunAt = if (rawRunAt in setOf("document_start", "document_end", "document_idle")) {
                    rawRunAt
                } else {
                    "document_idle"
                }
                val normalized = JSONObject()
                    .put("matches", item.optJSONArray("matches") ?: JSONArray())
                    .put("excludeMatches", item.optJSONArray("exclude_matches") ?: JSONArray())
                    .put("js", item.optJSONArray("js") ?: JSONArray())
                    .put("css", item.optJSONArray("css") ?: JSONArray())
                    .put("runAt", normalizedRunAt)
                    .put("allFrames", item.optBoolean("all_frames", false))
                parsedScripts.put(normalized)
            }
        }

        val dnrCount = countDnrRules(effectiveDir, manifest)

        return ExtensionEntity(
            id = extId,
            name = resolvedName,
            version = version,
            description = resolvedDesc,
            installDir = effectiveDir.absolutePath,
            iconPath = iconFullPath,
            popupPath = popupPath,
            optionsPath = optionsPath,
            contentScriptsJson = parsedScripts.toString(),
            dnrRulesCount = dnrCount,
            enabled = true,
            sourceUrl = sourceUrl
        )
    }

    internal fun detectZipOffset(file: File): Long {
        FileInputStream(file).use { fis ->
            val header = ByteArray(16)
            val read = fis.read(header)
            if (read < 4) throw IllegalStateException("Corrupt or empty extension package")

            // Raw ZIP: "PK\x03\x04"
            if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
            ) {
                return 0L
            }

            // Chrome CRX magic: "Cr24"
            if (header[0] == 'C'.code.toByte() && header[1] == 'r'.code.toByte() &&
                header[2] == '2'.code.toByte() && header[3] == '4'.code.toByte() && read >= 12
            ) {
                val version = readLeInt(header, 4)
                val offset = when (version) {
                    2L -> {
                        if (read < 16) throw IllegalStateException("Invalid CRX2 header")
                        val pubKeyLen = readLeInt(header, 8)
                        val sigLen = readLeInt(header, 12)
                        16L + pubKeyLen + sigLen
                    }
                    3L -> {
                        val headerSize = readLeInt(header, 8)
                        12L + headerSize
                    }
                    else -> throw IllegalStateException("Unsupported CRX version: $version")
                }
                if (offset in 12L until file.length()) {
                    return offset
                }
            }
        }

        // Fallback scan for PK\x03\x04 within first 128 KB
        FileInputStream(file).use { fis ->
            val buf = ByteArray(128 * 1024)
            val len = fis.read(buf)
            for (i in 0 until (len - 4)) {
                if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4B.toByte() &&
                    buf[i + 2] == 0x03.toByte() && buf[i + 3] == 0x04.toByte()
                ) {
                    return i.toLong()
                }
            }
        }
        throw IllegalStateException("File is not a valid Chrome .crx or .zip extension")
    }

    private fun readLeInt(bytes: ByteArray, offset: Int): Long {
        val b0 = bytes[offset].toLong() and 0xFF
        val b1 = bytes[offset + 1].toLong() and 0xFF
        val b2 = bytes[offset + 2].toLong() and 0xFF
        val b3 = bytes[offset + 3].toLong() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun extractZipStream(stream: InputStream, destDir: File) {
        val destCanon = destDir.canonicalPath + File.separator
        ZipInputStream(stream).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(destCanon)) {
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
    }

    private fun locateManifestRoot(dir: File): File {
        if (File(dir, "manifest.json").exists()) return dir
        val subDirs = dir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        if (subDirs.size == 1 && File(subDirs.first(), "manifest.json").exists()) {
            return subDirs.first()
        }
        return dir
    }

    internal fun resolveMessage(raw: String, locales: Map<String, String>): String {
        val regex = Regex("""__MSG_([A-Za-z0-9_@]+)__""")
        return regex.replace(raw) { match ->
            val key = match.groupValues[1]
            locales[key]
                ?: locales.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: match.value
        }
    }

    private fun findBestIconPath(manifest: JSONObject): String? {
        val preferredSizes = listOf("128", "96", "64", "48", "32", "16")
        val iconsObj = manifest.optJSONObject("icons")
        if (iconsObj != null) {
            preferredSizes.forEach { size ->
                val p = iconsObj.optString(size)
                if (p.isNotBlank()) return p
            }
            val firstKey = iconsObj.keys().asSequence().firstOrNull()
            if (firstKey != null) return iconsObj.optString(firstKey)
        }
        val actionObj = manifest.optJSONObject("action") ?: manifest.optJSONObject("browser_action")
        val defaultIcon = actionObj?.opt("default_icon")
        return when (defaultIcon) {
            is String -> defaultIcon.takeIf { it.isNotBlank() }
            is JSONObject -> preferredSizes.firstNotNullOfOrNull { s ->
                defaultIcon.optString(s).takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    private fun findPopupPath(manifest: JSONObject): String? {
        val popup = manifest.optJSONObject("action")?.optString("default_popup")
            ?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("browser_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("page_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
        return popup?.trimStart('/', '.')?.trimStart('/')
    }

    private fun findOptionsPath(manifest: JSONObject): String? {
        val options = manifest.optJSONObject("options_ui")?.optString("page")
            ?.takeIf { it.isNotBlank() }
            ?: manifest.optString("options_page").takeIf { it.isNotBlank() }
        return options?.trimStart('/', '.')?.trimStart('/')
    }

    private fun countDnrRules(installDir: File, manifest: JSONObject): Int {
        val dnr = manifest.optJSONObject("declarative_net_request") ?: return 0
        val resources = dnr.optJSONArray("rule_resources") ?: return 0
        var count = 0
        for (i in 0 until resources.length()) {
            val resObj = resources.optJSONObject(i) ?: continue
            if (!resObj.optBoolean("enabled", true)) continue
            val path = resObj.optString("path")
            val f = ChromeExtensionEngine.resolveSafeFile(installDir, path) ?: continue
            if (f.exists()) {
                runCatching { count += JSONArray(f.readText()).length() }
            }
        }
        return count
    }

    fun extractDnrBlockPatterns(extensions: List<ExtensionEntity>): List<String> {
        val patterns = mutableListOf<String>()
        for (ext in extensions) {
            if (!ext.enabled || ext.dnrRulesCount <= 0) continue
            val dir = File(ext.installDir)
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.exists()) continue
            runCatching {
                val manifest = JSONObject(manifestFile.readText())
                val resources = manifest.optJSONObject("declarative_net_request")
                    ?.optJSONArray("rule_resources") ?: return@runCatching
                for (i in 0 until resources.length()) {
                    val res = resources.optJSONObject(i) ?: continue
                    if (!res.optBoolean("enabled", true)) continue
                    val ruleFile = ChromeExtensionEngine.resolveSafeFile(dir, res.optString("path")) ?: continue
                    if (!ruleFile.exists()) continue
                    val arr = JSONArray(ruleFile.readText())
                    val limit = minOf(arr.length(), 400)
                    for (j in 0 until limit) {
                        val rule = arr.optJSONObject(j) ?: continue
                        val actionType = rule.optJSONObject("action")?.optString("type") ?: continue
                        if (actionType != "block") continue
                        val filter = rule.optJSONObject("condition")?.optString("urlFilter") ?: continue
                        val clean = filter.removePrefix("||").removePrefix("|").removePrefix("http*://")
                            .substringBefore('^').substringBefore('*').trim()
                        if (clean.length >= 4 && clean.contains('.')) {
                            patterns.add(clean.lowercase(Locale.ROOT))
                        }
                    }
                }
            }
        }
        return patterns.distinct()
    }
}
