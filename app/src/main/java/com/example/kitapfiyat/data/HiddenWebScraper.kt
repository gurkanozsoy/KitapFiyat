package com.example.kitapfiyat.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val LOG_TAG = "KitapScraper"
private const val STORE_TIMEOUT_MS = 9_000L
private const val INITIAL_POLL_AFTER_FINISH_MS = 500L
private const val FALLBACK_POLL_START_MS = 2_800L
private const val POLL_INTERVAL_MS = 700L
private const val MAX_POLL_ATTEMPTS = 4
private const val MAX_CONCURRENT_WEBVIEWS = 2

internal data class StoreConfig(
    val storeName: String,
    val condition: String,
    val searchUrlPrefix: String,
    val searchUrlSuffix: String = "",
    val cardSelectors: List<String>,
    val titleSelectors: List<String>,
    val authorSelectors: List<String> = emptyList(),
    val publisherSelectors: List<String> = emptyList(),
    val priceSelectors: List<String>,
    val maxOffers: Int = 1,
    val preferIsbn: Boolean = false
)

internal data class ScrapedStoreResult(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val thumbnailUrl: String? = null,
    val offers: List<PriceOffer> = emptyList(),
    val tags: List<String> = emptyList()
)

internal object HiddenWebScraper {
    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val webViewSemaphore = Semaphore(MAX_CONCURRENT_WEBVIEWS)

    private val allowedMainFrameHosts = setOf(
        "kitapyurdu.com",
        "nadirkitap.com",
        "bkmkitap.com",
        "dr.com.tr",
        "idefix.com"
    )

    private val blockedTrackerHosts = setOf(
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "facebook.net",
        "connect.facebook.net",
        "hotjar.com",
        "criteo.com",
        "clarity.ms",
        "yandex.ru",
        "mc.yandex.ru",
        "tiktok.com",
        "taboola.com",
        "outbrain.com",
        "insider.com",
        "useinsider.com",
        "onesignal.com"
    )

    private val blockedExtensions = listOf(
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico",
        ".css", ".woff", ".woff2", ".ttf", ".otf", ".mp4", ".webm", ".mp3"
    )

    val stores: List<StoreConfig> = listOf(
        StoreConfig(
            storeName = "Kitapyurdu",
            condition = "Sıfır",
            searchUrlPrefix = "https://www.kitapyurdu.com/index.php?route=product/search&filter_name=",
            cardSelectors = listOf(".product-cr", ".ky-product", ".product-grid .product-cr", "[data-product-id]"),
            titleSelectors = listOf(".name a span", ".name a", "h2", "h3", "a[title]"),
            authorSelectors = listOf(".author a span", ".author a", ".author span", "[class*='author'] a", "[class*='author']"),
            publisherSelectors = listOf(".publisher a span", ".publisher a", ".publisher span", "[class*='publisher'] a", "[class*='publisher']"),
            priceSelectors = listOf(".price-new .value", ".price .value", "[class*='price']"),
            maxOffers = 1,
            preferIsbn = false
        ),
        StoreConfig(
            storeName = "NadirKitap (Sahaf)",
            condition = "Sahaf",
            searchUrlPrefix = "https://www.nadirkitap.com/kitapara_sonuc.php?kelime=",
            searchUrlSuffix = "&tip=kitap",
            cardSelectors = listOf("ul.product-list > li", ".product-list li", "[class*='product-list'] > li"),
            titleSelectors = listOf("h4 a", ".product-list-title a", "h3 a", "a"),
            authorSelectors = listOf(".product-list-author", "p.author", "p"),
            publisherSelectors = listOf(".product-list-publisher", "[class*='publisher']"),
            priceSelectors = listOf(".product-list-price", "[class*='price']"),
            maxOffers = 3,
            preferIsbn = false
        ),
        StoreConfig(
            storeName = "BKM Kitap",
            condition = "Sıfır",
            searchUrlPrefix = "https://www.bkmkitap.com/arama?q=",
            cardSelectors = listOf(".product-item", ".catalogWrapper .col", "[data-product-id]", "[class*='product-card']"),
            titleSelectors = listOf(".product-title", "a[title]", "h1", "h2", "h3"),
            authorSelectors = listOf(".product-writer", ".writer", "[class*='writer']", "[class*='author']", "[itemprop='author']"),
            publisherSelectors = listOf(".product-publisher", ".publisher", "[class*='publisher']", "[itemprop='publisher']"),
            priceSelectors = listOf(".product-price", ".currentPrice", "[class*='price-sales']", "[class*='price']"),
            maxOffers = 1,
            preferIsbn = true
        ),
        StoreConfig(
            storeName = "D&R",
            condition = "Sıfır",
            searchUrlPrefix = "https://www.dr.com.tr/search?q=",
            cardSelectors = listOf(".prd-main-wrapper", ".prd-content", ".prd", "[data-product-id]", "[class*='product-card']"),
            titleSelectors = listOf(".prd-name a", ".prd-name", "a[title]", "h2", "h3"),
            authorSelectors = listOf(".prd-author", ".prd-writer", ".who", "[class*='author']", "[itemprop='author']"),
            publisherSelectors = listOf(".prd-publisher", "[class*='publisher']", "[itemprop='publisher']"),
            priceSelectors = listOf(".prd-price", "[class*='price-new']", "[class*='current-price']", "[class*='price']"),
            maxOffers = 1,
            preferIsbn = true
        ),
        StoreConfig(
            storeName = "İdefix",
            condition = "Sıfır",
            searchUrlPrefix = "https://www.idefix.com/arama?q=",
            cardSelectors = listOf("[data-testid*='product']", "[class*='product-card']", "[class*='ProductCard']", ".box-line-item", "article"),
            titleSelectors = listOf("a[title]", "h2", "h3", "[class*='title']", "[class*='name']"),
            authorSelectors = listOf("[data-testid*='author']", "[class*='author']", "[class*='writer']", "[itemprop='author']"),
            publisherSelectors = listOf("[data-testid*='publisher']", "[class*='publisher']", "[class*='brand']", "[itemprop='publisher']"),
            priceSelectors = listOf("[data-testid*='price']", "[class*='Price']", "[class*='price']"),
            maxOffers = 1,
            preferIsbn = true
        )
    )

    val metadataRichStores: List<StoreConfig> = stores.filter {
        it.storeName == "Kitapyurdu" || it.storeName == "D&R" || it.storeName == "BKM Kitap"
    }

    fun encodeQuery(value: String): String {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8.name())
    }

    suspend fun fetchStore(
        appContext: Context,
        config: StoreConfig,
        query: String,
        expectedTitle: String?,
        requireMetadata: Boolean = false
    ): ScrapedStoreResult? {
        val searchUrl = "${config.searchUrlPrefix}${encodeQuery(query)}${config.searchUrlSuffix}"
        if (UrlSecurity.sanitizeHttpsUrl(searchUrl) == null) return null

        val result = webViewSemaphore.withPermit {
            withTimeoutOrNull(STORE_TIMEOUT_MS) {
                scrapeOnce(appContext, config, searchUrl, expectedTitle, requireMetadata)
            }
        }

        if (result == null) {
            Log.w(LOG_TAG, "[${config.storeName}] Zaman aşımı veya boş sonuç")
        } else {
            Log.d(
                LOG_TAG,
                "[${config.storeName}] ${result.offers.size} fiyat | yazar=${result.authors.size} | yayinevi=${!result.publisher.isNullOrBlank()}"
            )
        }
        return result
    }

    private fun isHostInSet(host: String?, allowedSet: Set<String>): Boolean {
        val normalized = host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.isEmpty()) return false
        return allowedSet.any { allowed ->
            normalized == allowed || normalized.endsWith(".$allowed")
        }
    }

    private suspend fun scrapeOnce(
        appContext: Context,
        config: StoreConfig,
        searchUrl: String,
        expectedTitle: String?,
        requireMetadata: Boolean
    ): ScrapedStoreResult? = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        val cleanedUp = AtomicBoolean(false)
        val pollStarted = AtomicBoolean(false)
        var webView: WebView? = null
        var attempts = 0
        var bestResult: ScrapedStoreResult? = null

        lateinit var fallbackRunnable: Runnable
        lateinit var pollRunnable: Runnable

        val destroyAndResume: (ScrapedStoreResult?) -> Unit = { finalResult ->
            mainHandler.removeCallbacks(fallbackRunnable)
            mainHandler.removeCallbacks(pollRunnable)
            webView?.let { wv ->
                wv.stopLoading()
                wv.removeAllViews()
                wv.destroy()
            }
            webView = null
            if (cont.isActive) {
                cont.resume(finalResult)
            }
        }

        val finish: (ScrapedStoreResult?) -> Unit = { finalResult ->
            if (cleanedUp.compareAndSet(false, true)) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    destroyAndResume(finalResult)
                } else {
                    mainHandler.post { destroyAndResume(finalResult) }
                }
            }
        }

        val jsScript = buildExtractionScript(config, expectedTitle)

        pollRunnable = Runnable {
            val activeView = webView
            if (cleanedUp.get() || activeView == null) {
                finish(bestResult)
                return@Runnable
            }
            attempts += 1
            activeView.evaluateJavascript(jsScript) { rawValue ->
                if (cleanedUp.get()) return@evaluateJavascript
                val parsed = parseJsOutput(rawValue, config)
                if (parsed != null) {
                    if (parsed.offers.isNotEmpty() || bestResult == null) {
                        bestResult = parsed
                    }
                    val hasRichMetadata = parsed.authors.isNotEmpty() && !parsed.publisher.isNullOrBlank()
                    if (parsed.offers.isNotEmpty() && (!requireMetadata || hasRichMetadata)) {
                        finish(parsed)
                        return@evaluateJavascript
                    }
                }
                if (attempts < MAX_POLL_ATTEMPTS) {
                    mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
                } else {
                    finish(bestResult)
                }
            }
        }

        fallbackRunnable = Runnable {
            if (!cleanedUp.get() && pollStarted.compareAndSet(false, true)) {
                mainHandler.post(pollRunnable)
            }
        }

        cont.invokeOnCancellation { finish(null) }

        mainHandler.post {
            if (cleanedUp.get() || !cont.isActive) return@post
            try {
                // Güvenlik: WebView yalnızca izinli mağaza HTTPS hostlarını yükler, dosya/konum/popup kapalıdır.
                val wv = WebView(appContext)
                webView = wv

                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT
                    safeBrowsingEnabled = true
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    setGeolocationEnabled(false)
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url
                        if (!uri.scheme.equals("https", ignoreCase = true)) return true
                        if (request.isForMainFrame && !isHostInSet(uri.host, allowedMainFrameHosts)) {
                            return true
                        }
                        return false
                    }

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val uri = request.url
                        if (!uri.scheme.equals("https", ignoreCase = true)) {
                            return emptyResponse()
                        }
                        val host = uri.host
                        if (request.isForMainFrame && !isHostInSet(host, allowedMainFrameHosts)) {
                            return emptyResponse()
                        }
                        if (isHostInSet(host, blockedTrackerHosts)) {
                            return emptyResponse()
                        }
                        val path = (uri.path ?: "").lowercase(Locale.ROOT)
                        if (blockedExtensions.any { path.endsWith(it) }) {
                            return emptyResponse()
                        }
                        val accept = (request.requestHeaders["Accept"] ?: "").lowercase(Locale.ROOT)
                        if (accept.startsWith("image/") || accept.startsWith("text/css") || accept.startsWith("font/")) {
                            return emptyResponse()
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        if (!cleanedUp.get() && pollStarted.compareAndSet(false, true)) {
                            mainHandler.removeCallbacks(fallbackRunnable)
                            mainHandler.postDelayed(pollRunnable, INITIAL_POLL_AFTER_FINISH_MS)
                        }
                    }
                }

                mainHandler.postDelayed(fallbackRunnable, FALLBACK_POLL_START_MS)
                wv.loadUrl(searchUrl)
            } catch (exc: RuntimeException) {
                Log.w(LOG_TAG, "[${config.storeName}] WebView başlatılamadı: ${exc.javaClass.simpleName}")
                finish(null)
            }
        }
    }

    private fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
    }

    private fun buildExtractionScript(config: StoreConfig, expectedTitle: String?): String {
        val tokens = JSONArray()
        (expectedTitle ?: "")
            .lowercase(trLocale)
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .distinct()
            .take(5)
            .forEach { tokens.put(it) }

        val configJson = JSONObject().apply {
            put("store", config.storeName)
            put("condition", config.condition)
            put("maxOffers", config.maxOffers)
            put("cardSelectors", JSONArray(config.cardSelectors))
            put("titleSelectors", JSONArray(config.titleSelectors))
            put("authorSelectors", JSONArray(config.authorSelectors))
            put("publisherSelectors", JSONArray(config.publisherSelectors))
            put("priceSelectors", JSONArray(config.priceSelectors))
            put("titleTokens", tokens)
        }.toString()
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")

        return """
            (function() {
                var cfg = $configJson;
                var tlRegex = /(?:₺\s*(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?|\d+(?:,\d{1,2})?)|(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?|\d+(?:,\d{1,2})?)\s*(?:TL|₺))/ig;
                var plainPriceRegex = /(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?|\d+(?:,\d{1,2})?|\d+\.\d{2})/;
                var badPriceContext = ["üzeri", "kargo", "bedava", "puan", "kupon", "taksit", "hediye çeki"];
                var nonBookWords = ["ayraç", "ayrac", "poster", "kupa", "puzzle", "sticker", "defter", "çanta"];
                var skipLinkParts = ["/arama", "/search", "/sepet", "/uye", "/login", "/giris", "/kampanya", "/favori"];

                function cleanText(s) {
                    return String(s || "").replace(/\s+/g, " ").trim();
                }

                function cleanMetadataLabel(s) {
                    var t = cleanText(s);
                    t = t.replace(/^(?:yazar(?:ı|ları)?|yayınevi|yayın\s*evi|yayımcı)\s*[:\-]\s*/i, "");
                    return cleanText(t);
                }

                function splitAuthors(raw) {
                    var cleaned = cleanMetadataLabel(raw);
                    if (!cleaned) return [];
                    var parts = cleaned.split(/\s*[,;]\s*/);
                    var out = [];
                    for (var i = 0; i < parts.length; i++) {
                        var p = cleanText(parts[i]);
                        if (p && p.length <= 80) out.push(p);
                    }
                    return out;
                }

                function toLowerTr(s) {
                    return cleanText(s).toLocaleLowerCase("tr-TR");
                }

                function toHttps(raw) {
                    try {
                        var u = new URL(String(raw || ""), location.href);
                        if (u.protocol === "https:") return u.href;
                        if (u.protocol === "http:") {
                            u.protocol = "https:";
                            return u.href;
                        }
                    } catch (e) {}
                    return "";
                }

                function normalizeNumber(raw) {
                    var s = cleanText(raw);
                    if (!s) return null;
                    var normalized = s.indexOf(",") >= 0
                        ? s.replace(/\./g, "").replace(",", ".")
                        : (/^\d+\.\d{1,2}/.test(s) ? s : s.replace(/\./g, ""));
                    var val = parseFloat(normalized);
                    if (!isFinite(val) || val <= 1 || val >= 100000) return null;
                    return Math.round(val * 100) / 100;
                }

                function extractTlPriceFromText(text) {
                    var src = cleanText(text);
                    if (!src) return null;
                    var lower = src.toLocaleLowerCase("tr-TR");
                    tlRegex.lastIndex = 0;
                    var m;
                    while ((m = tlRegex.exec(src)) !== null) {
                        var start = Math.max(0, m.index - 20);
                        var end = Math.min(lower.length, m.index + m[0].length + 25);
                        var ctx = lower.slice(start, end);
                        var bad = false;
                        for (var i = 0; i < badPriceContext.length; i++) {
                            if (ctx.indexOf(badPriceContext[i]) >= 0) {
                                bad = true;
                                break;
                            }
                        }
                        if (bad) continue;
                        var num = normalizeNumber(m[1] || m[2]);
                        if (num !== null) return num;
                    }
                    return null;
                }

                function extractPlainPrice(text) {
                    var m = cleanText(text).match(plainPriceRegex);
                    return m ? normalizeNumber(m[1]) : null;
                }

                function firstText(root, selectors) {
                    if (!root || !selectors) return "";
                    for (var i = 0; i < selectors.length; i++) {
                        try {
                            var el = root.querySelector(selectors[i]);
                            if (!el) continue;
                            var t = cleanText(el.getAttribute("content") || el.getAttribute("title") || el.textContent);
                            if (t) return t;
                        } catch (e) {}
                    }
                    return "";
                }

                function matchesTitle(text) {
                    if (!cfg.titleTokens || cfg.titleTokens.length === 0) return true;
                    var lower = toLowerTr(text);
                    for (var i = 0; i < cfg.titleTokens.length; i++) {
                        if (lower.indexOf(cfg.titleTokens[i]) >= 0) return true;
                    }
                    return false;
                }

                function isAccessoryNoise(text) {
                    var lower = toLowerTr(text);
                    var tokenJoined = (cfg.titleTokens || []).join(" ");
                    for (var i = 0; i < nonBookWords.length; i++) {
                        var w = nonBookWords[i];
                        if (lower.indexOf(w) >= 0 && tokenJoined.indexOf(w) < 0) return true;
                    }
                    return false;
                }

                function pickProductLink(root) {
                    var links = root.querySelectorAll("a[href]");
                    for (var i = 0; i < links.length; i++) {
                        var href = toHttps(links[i].getAttribute("href"));
                        if (!href) continue;
                        var lower = href.toLowerCase();
                        var skip = false;
                        for (var j = 0; j < skipLinkParts.length; j++) {
                            if (lower.indexOf(skipLinkParts[j]) >= 0) {
                                skip = true;
                                break;
                            }
                        }
                        if (!skip) return href;
                    }
                    return toHttps(location.href);
                }

                function pickImage(root) {
                    var img = root.querySelector("img");
                    if (!img) return "";
                    var src = img.getAttribute("data-src") || img.getAttribute("data-original") || img.getAttribute("src") || "";
                    if (!src || src.indexOf("data:image") === 0) return "";
                    return toHttps(src);
                }

                function pickCardPrice(card) {
                    for (var i = 0; i < cfg.priceSelectors.length; i++) {
                        try {
                            var nodes = card.querySelectorAll(cfg.priceSelectors[i]);
                            for (var j = 0; j < nodes.length; j++) {
                                var node = nodes[j];
                                if (node.closest("del, s, [class*='old'], [class*='strike'], [class*='original'], [class*='list-price']")) {
                                    continue;
                                }
                                var t = cleanText(node.textContent);
                                var p = extractTlPriceFromText(t);
                                if (p === null && t.length <= 24) {
                                    p = extractPlainPrice(t);
                                }
                                if (p !== null) return p;
                            }
                        } catch (e) {}
                    }
                    return extractTlPriceFromText(card.textContent);
                }

                function extractNames(val) {
                    var out = [];
                    if (!val) return out;
                    if (typeof val === "string") {
                        return splitAuthors(val);
                    }
                    if (Array.isArray(val)) {
                        for (var i = 0; i < val.length; i++) {
                            var sub = extractNames(val[i]);
                            for (var j = 0; j < sub.length; j++) out.push(sub[j]);
                        }
                        return out;
                    }
                    if (typeof val === "object" && val.name) {
                        return splitAuthors(val.name);
                    }
                    return out;
                }

                function extractSingleName(val) {
                    if (!val) return "";
                    if (typeof val === "string") return cleanMetadataLabel(val);
                    if (Array.isArray(val) && val.length > 0) return extractSingleName(val[0]);
                    if (typeof val === "object" && val.name) return cleanMetadataLabel(val.name);
                    return "";
                }

                function fromJsonLd(node, outMeta) {
                    if (!node) return null;
                    if (Array.isArray(node)) {
                        var firstPrice = null;
                        for (var i = 0; i < node.length; i++) {
                            var res = fromJsonLd(node[i], outMeta);
                            if (firstPrice === null && res !== null) firstPrice = res;
                        }
                        return firstPrice;
                    }
                    if (typeof node !== "object") return null;

                    if (outMeta) {
                        if (!outMeta.title && typeof node.name === "string" && (node["@type"] === "Book" || node["@type"] === "Product" || node.offers)) {
                            outMeta.title = cleanText(node.name);
                        }
                        if (outMeta.authors.length === 0 && node.author) {
                            outMeta.authors = extractNames(node.author);
                        }
                        if (!outMeta.publisher && node.publisher) {
                            outMeta.publisher = extractSingleName(node.publisher);
                        }
                        if (!outMeta.publisher && node.brand) {
                            outMeta.publisher = extractSingleName(node.brand);
                        }
                        if (!outMeta.thumbnailUrl && node.image) {
                            var rawImg = Array.isArray(node.image) ? node.image[0] : (typeof node.image === "object" ? node.image.url : node.image);
                            if (typeof rawImg === "string") outMeta.thumbnailUrl = toHttps(rawImg);
                        }
                        if (outMeta.categories.length < 5) {
                            if (node.category) {
                                var cats = Array.isArray(node.category) ? node.category : [node.category];
                                for (var ci = 0; ci < cats.length && outMeta.categories.length < 5; ci++) {
                                    var cName = extractSingleName(cats[ci]);
                                    if (cName) outMeta.categories.push(cName);
                                }
                            }
                            if (node["@type"] === "BreadcrumbList" && Array.isArray(node.itemListElement)) {
                                var bcParts = [];
                                for (var bi = 0; bi < node.itemListElement.length; bi++) {
                                    var bItem = node.itemListElement[bi];
                                    var bName = cleanText((bItem && bItem.item && bItem.item.name) || (bItem && bItem.name) || "");
                                    if (bName) bcParts.push(bName);
                                }
                                if (bcParts.length > 0) {
                                    outMeta.categories.push(bcParts.join(" > "));
                                }
                            }
                        }
                    }

                    var foundPrice = null;
                    if (node.offers) {
                        var offerList = Array.isArray(node.offers) ? node.offers : [node.offers];
                        for (var j = 0; j < offerList.length; j++) {
                            var o = offerList[j];
                            if (o && typeof o === "object") {
                                var val = o.price !== undefined ? o.price : o.lowPrice;
                                if (val !== undefined) {
                                    var p = normalizeNumber(String(val));
                                    if (p !== null) {
                                        foundPrice = p;
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    if (foundPrice !== null) return foundPrice;

                    var keys = Object.keys(node);
                    for (var k = 0; k < keys.length; k++) {
                        var child = node[keys[k]];
                        if (child && typeof child === "object") {
                            var nested = fromJsonLd(child, outMeta);
                            if (nested !== null) return nested;
                        }
                    }
                    return null;
                }

                function fillDocumentMetadata(result) {
                    var ldScripts = document.querySelectorAll("script[type='application/ld+json']");
                    var ldPrice = null;
                    for (var ls = 0; ls < ldScripts.length; ls++) {
                        try {
                            var p = fromJsonLd(JSON.parse(ldScripts[ls].textContent || ""), result);
                            if (ldPrice === null && p !== null) ldPrice = p;
                        } catch (e) {}
                    }
                    if (result.authors.length === 0) {
                        var docAuthor = firstText(document, cfg.authorSelectors)
                            || firstText(document, ["meta[name='author']", "[itemprop='author']", "meta[property='book:author']"]);
                        if (docAuthor) result.authors = splitAuthors(docAuthor);
                    }
                    if (!result.publisher) {
                        var docPub = firstText(document, cfg.publisherSelectors)
                            || firstText(document, ["[itemprop='publisher']", "meta[name='publisher']"]);
                        if (docPub) result.publisher = cleanMetadataLabel(docPub);
                    }
                    if (result.categories.length < 5) {
                        var bcSelectors = [
                            ".breadcrumb a, .breadcrumb li",
                            "[class*='breadcrumb'] a",
                            "nav[aria-label*='breadcrumb'] a",
                            "[itemtype*='BreadcrumbList'] [itemprop='name']"
                        ];
                        for (var bcs = 0; bcs < bcSelectors.length; bcs++) {
                            try {
                                var bcNodes = document.querySelectorAll(bcSelectors[bcs]);
                                if (bcNodes && bcNodes.length > 0) {
                                    var bcNames = [];
                                    for (var bni = 0; bni < bcNodes.length && bni < 6; bni++) {
                                        var bt = cleanText(bcNodes[bni].textContent);
                                        if (bt && bt.length <= 40) bcNames.push(bt);
                                    }
                                    if (bcNames.length > 0) {
                                        result.categories.push(bcNames.join(" > "));
                                        break;
                                    }
                                }
                            } catch (e) {}
                        }
                        var hintSelectors = ["[itemprop='genre']", "meta[property='book:tag']", "[class*='category']"];
                        for (var hs = 0; hs < hintSelectors.length && result.categories.length < 5; hs++) {
                            var ht = firstText(document, [hintSelectors[hs]]);
                            if (ht && ht.length <= 60) result.categories.push(ht);
                        }
                    }
                    return ldPrice;
                }

                var result = { title: "", authors: [], publisher: "", thumbnailUrl: "", offers: [], categories: [] };
                var seenPrices = {};

                var cards = [];
                for (var s = 0; s < cfg.cardSelectors.length; s++) {
                    try {
                        var found = document.querySelectorAll(cfg.cardSelectors[s]);
                        if (found && found.length > 0) {
                            cards = Array.prototype.slice.call(found, 0, 12);
                            break;
                        }
                    } catch (e) {}
                }

                for (var c = 0; c < cards.length; c++) {
                    var card = cards[c];
                    var cardText = cleanText(card.textContent);
                    if (cardText.length < 5 || cardText.length > 700) continue;
                    if (!matchesTitle(cardText) || isAccessoryNoise(cardText)) continue;

                    var price = pickCardPrice(card);
                    if (price === null || seenPrices[String(price)]) continue;

                    if (!result.title) {
                        result.title = firstText(card, cfg.titleSelectors);
                    }
                    if (result.authors.length === 0) {
                        var authorText = firstText(card, cfg.authorSelectors);
                        if (authorText) result.authors = splitAuthors(authorText);
                    }
                    if (!result.publisher) {
                        var pubText = firstText(card, cfg.publisherSelectors);
                        if (pubText) result.publisher = cleanMetadataLabel(pubText);
                    }
                    if (!result.thumbnailUrl) {
                        result.thumbnailUrl = pickImage(card);
                    }

                    seenPrices[String(price)] = true;
                    result.offers.push({
                        store: cfg.store,
                        condition: cfg.condition,
                        price: price,
                        currency: "TRY",
                        url: pickProductLink(card)
                    });
                    if (result.offers.length >= cfg.maxOffers) break;
                }

                var ldDetailPrice = fillDocumentMetadata(result);

                if (result.offers.length === 0) {
                    var detailPrice = ldDetailPrice;
                    if (detailPrice === null) {
                        var meta = document.querySelector("meta[property='product:price:amount'], meta[itemprop='price']");
                        if (meta) detailPrice = normalizeNumber(meta.getAttribute("content") || "");
                    }
                    if (detailPrice !== null) {
                        var ogTitle = document.querySelector("meta[property='og:title']");
                        var ogImg = document.querySelector("meta[property='og:image']");
                        if (ogTitle && !result.title) result.title = cleanText(ogTitle.getAttribute("content"));
                        if (ogImg && !result.thumbnailUrl) result.thumbnailUrl = toHttps(ogImg.getAttribute("content"));
                        result.offers.push({
                            store: cfg.store,
                            condition: cfg.condition,
                            price: detailPrice,
                            currency: "TRY",
                            url: toHttps(location.href)
                        });
                    }
                }

                if (result.offers.length === 0 && cfg.titleTokens && cfg.titleTokens.length > 0) {
                    var genericNodes = document.querySelectorAll("[class*='product'], [class*='kitap'], [class*='book'], [class*='card'], li, article");
                    for (var g = 0; g < genericNodes.length && g < 80; g++) {
                        var gNode = genericNodes[g];
                        var gText = cleanText(gNode.textContent);
                        if (gText.length < 10 || gText.length > 500) continue;
                        if (!matchesTitle(gText) || isAccessoryNoise(gText)) continue;
                        var gPrice = extractTlPriceFromText(gText);
                        if (gPrice === null || seenPrices[String(gPrice)]) continue;
                        if (!result.title) result.title = firstText(gNode, cfg.titleSelectors);
                        if (result.authors.length === 0) {
                            var ga = firstText(gNode, cfg.authorSelectors);
                            if (ga) result.authors = splitAuthors(ga);
                        }
                        if (!result.publisher) {
                            var gp = firstText(gNode, cfg.publisherSelectors);
                            if (gp) result.publisher = cleanMetadataLabel(gp);
                        }
                        seenPrices[String(gPrice)] = true;
                        result.offers.push({
                            store: cfg.store,
                            condition: cfg.condition,
                            price: gPrice,
                            currency: "TRY",
                            url: pickProductLink(gNode)
                        });
                        if (result.offers.length >= cfg.maxOffers) break;
                    }
                }

                return JSON.stringify(result);
            })();
        """.trimIndent()
    }

    private fun parseJsOutput(rawValue: String?, config: StoreConfig): ScrapedStoreResult? {
        if (rawValue.isNullOrBlank() || rawValue == "null") return null
        return try {
            val unwrapped = JSONTokener(rawValue).nextValue() as? String ?: return null
            val root = JSONObject(unwrapped)

            val title = root.optString("title").trim().ifEmpty { null }
            val publisher = root.optString("publisher").trim().ifEmpty { null }
            val thumbnailUrl = UrlSecurity.sanitizeHttpsUrl(root.optString("thumbnailUrl"))

            val authorsArray = root.optJSONArray("authors")
            val authors = buildList {
                if (authorsArray != null) {
                    for (i in 0 until authorsArray.length()) {
                        val name = authorsArray.optString(i).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }.distinct()

            val offersArray = root.optJSONArray("offers")
            val offers = buildList {
                if (offersArray != null) {
                    for (i in 0 until offersArray.length()) {
                        val obj = offersArray.optJSONObject(i) ?: continue
                        val price = obj.optDouble("price", -1.0)
                        if (price <= 0.0 || !price.isFinite()) continue
                        val safeUrl = UrlSecurity.sanitizeHttpsUrl(obj.optString("url")).orEmpty()
                        add(
                            PriceOffer(
                                store = obj.optString("store").trim().ifEmpty { config.storeName },
                                condition = obj.optString("condition").trim().ifEmpty { config.condition },
                                price = price,
                                currency = obj.optString("currency").trim().ifEmpty { "TRY" },
                                url = safeUrl
                            )
                        )
                    }
                }
            }

            val rawCategories = root.optJSONArray("categories")
            val categoryList = buildList {
                if (rawCategories != null) {
                    for (i in 0 until rawCategories.length()) {
                        val cat = rawCategories.optString(i).trim()
                        if (cat.isNotEmpty()) add(cat)
                    }
                }
            }
            val tags = CategoryMapper.extractMainCategories(categoryList)

            if (title == null && authors.isEmpty() && publisher == null && offers.isEmpty()) null
            else ScrapedStoreResult(
                title = title,
                authors = authors,
                publisher = publisher,
                thumbnailUrl = thumbnailUrl,
                offers = offers,
                tags = tags
            )
        } catch (_: JSONException) {
            null
        }
    }
}
