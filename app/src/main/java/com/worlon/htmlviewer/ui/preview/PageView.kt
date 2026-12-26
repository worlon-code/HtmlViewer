package com.worlon.htmlviewer.ui.preview

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.DataUrl
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** One message of a page, for the console. [source] is the file and line it came from. */
data class ConsoleLine(val level: Level, val text: String, val source: String) {
    enum class Level { MESSAGE, WARNING, ERROR }
}

/** A page's wish for one or more files. [answer] has to be called once, with null when the person chose none. */
class FileWish(val types: List<String>, val several: Boolean, val answer: (List<Uri>?) -> Unit)

/** A file that a page offers to save. */
class PageDownload(val name: String, val mimeType: String?, val size: Long?, val source: Source) {
    sealed interface Source {
        class Web(val url: String, val userAgent: String?, val cookies: String?) : Source
        class Beside(val uri: Uri) : Source
        class Made(val bytes: ByteArray) : Source
    }
}

/** The web view of the preview: shows a [Page], and stays inside the app's own rules for links and scrolling. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class PageView(context: Context) : WebView(context) {

    /** Whether the bars around the page should be out of the way, because the person reads on. */
    var onReading: (Boolean) -> Unit = {}
    var onCanGoBack: (Boolean) -> Unit = {}
    /** The part of Android that draws the page has stopped. This view can't be used any more. */
    var onStopped: () -> Unit = {}
    var onConsole: (ConsoleLine) -> Unit = {}
    /** A new page starts to load, which has said nothing yet. */
    var onNewPage: () -> Unit = {}
    var onFileWish: (FileWish) -> Unit = { it.answer(null) }
    var onDownload: (PageDownload) -> Unit = {}
    /** A tap on a file that the app has to turn into a page first. Gets its address, and the pages that led to it. */
    var onFollow: (address: Uri, trail: List<String>) -> Unit = { _, _ -> }

    /** Shows pages as wide as on a computer. */
    var isDesktop = false
        set(value) {
            if (field == value) return
            field = value
            settings.userAgentString = if (value) desktopUserAgent() else null
            addScripts()
            if (shown != null) reload()
        }

    private val main = Handler(Looper.getMainLooper())
    private val scripts = mutableListOf<ScriptHandler>()
    private val runsScriptsFirst = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    private var shown: Page? = null
    private var forgetHistory = false
    private var isReading = false
    private var changedAt = 0L
    /** Where the scrolling last changed direction. */
    private var turnedY = 0

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        // Needed to open a page from its folder. Pages still can't read other files, since that has settings of its own.
        settings.allowFileAccess = true
        clearCache(false) // a style sheet may have been edited since the last look
        webViewClient = Client()
        webChromeClient = Dialogs()
        addJavascriptInterface(MadeFiles(), PageScripts.BRIDGE)
        addScripts()
        setDownloadListener { url, userAgent, disposition, type, size -> offer(url, userAgent, disposition, type, size) }
        setOnScrollChangeListener { _, _, y, _, _ -> onScrolled(y) }
    }

    fun show(page: Page) {
        if (page === shown) return
        shown = page
        load(page)
    }

    private fun load(page: Page) {
        forgetHistory = true
        onNewPage()
        when (page) {
            is Page.Local -> {
                settings.defaultTextEncodingName = page.encoding
                loadUrl(page.address)
            }
            is Page.Made -> loadDataWithBaseURL(page.folder, page.html, "text/html", "UTF-8", page.folder)
        }
    }

    private fun desktopUserAgent(): String = WebSettings.getDefaultUserAgent(context)
        .replaceFirst(Regex("""\([^)]*\)"""), "(X11; Linux x86_64)")
        .replace(Regex("""Version/\S+ """), "")
        .replace(" Mobile ", " ")

    /** The scripts that have to run before those of the page. An older web view gets them a moment later. */
    private fun addScripts() {
        if (!runsScriptsFirst) return
        scripts.forEach { it.remove() }
        scripts.clear()
        val everywhere = setOf("*")
        scripts += WebViewCompat.addDocumentStartJavaScript(this, PageScripts.downloads, everywhere)
        if (isDesktop) scripts += WebViewCompat.addDocumentStartJavaScript(this, PageScripts.desktop, everywhere)
    }

    private fun runScripts() {
        if (runsScriptsFirst) return
        evaluateJavascript(PageScripts.downloads, null)
        if (isDesktop) evaluateJavascript(PageScripts.desktop, null)
    }

    /** Prints what is shown now, or saves it as a PDF, on Android's own screen for that. */
    fun print(name: String) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return tell("This phone can't print.")
        try {
            manager.print(name, createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
        } catch (e: RuntimeException) {
            tell("This page can't be printed.")
        }
    }

    // region Downloads

    private val picked: PickedPages? get() = shown?.picked

    private fun offer(url: String, userAgent: String?, disposition: String?, type: String?, size: Long) {
        val address = Uri.parse(url)
        val name = FileNames.clean(URLUtil.guessFileName(url, disposition, type))
        val knownSize = size.takeIf { it > 0 }
        when (address.scheme?.lowercase()) {
            "http", "https" -> {
                val pages = picked
                if (pages == null || !pages.holds(address)) {
                    val source = PageDownload.Source.Web(url, userAgent, CookieManager.getInstance().getCookie(url))
                    return onDownload(PageDownload(name, type, knownSize, source))
                }
                Thread {
                    val item = pages.fileAt(address)
                    main.post {
                        if (item == null) tell("The page offers a file that isn't there.")
                        else onDownload(PageDownload(item.name, item.mimeType, item.size, PageDownload.Source.Beside(item.uri)))
                    }
                }.start()
            }
            "file" -> {
                val file = File(address.path.orEmpty())
                if (!file.isFile) return tell("The page offers a file that isn't there.")
                val source = PageDownload.Source.Beside(Uri.fromFile(file))
                onDownload(PageDownload(file.name, type, file.length(), source))
            }
            "data" -> {
                val bytes = DataUrl.bytesOf(url) ?: return tell("The page offers a file that can't be read.")
                onDownload(PageDownload(name, type, bytes.size.toLong(), PageDownload.Source.Made(bytes)))
            }
            else -> tell("The page offers a file that the app can't save.")
        }
    }

    /** What a page can call. Every page can, so it only leads to a question to the person. */
    private inner class MadeFiles {
        @JavascriptInterface
        fun offer(name: String?, type: String?, content: String?) {
            val bytes = try {
                Base64.decode(content.orEmpty(), Base64.DEFAULT)
            } catch (e: IllegalArgumentException) {
                return failed(name)
            }
            val kind = type?.substringBefore(';')?.trim()?.ifEmpty { null }
            val given = name?.takeIf { it.isNotBlank() }
            val shownName = FileNames.clean(given ?: URLUtil.guessFileName("https://page/download", null, kind))
            main.post {
                onDownload(PageDownload(shownName, kind, bytes.size.toLong(), PageDownload.Source.Made(bytes)))
            }
        }

        @JavascriptInterface
        fun tooLarge(name: String?) {
            main.post { tell("The page offers a file that is too large to save.") }
        }

        @JavascriptInterface
        fun failed(name: String?) {
            main.post { tell("The page offers a file that can't be read.") }
        }
    }

    // endregion

    override fun reload() {
        onNewPage()
        super.reload()
    }

    override fun goBack() {
        onNewPage()
        val page = shown
        // Android does not keep pages that were handed over as text.
        if (page is Page.Made && copyBackForwardList().currentIndex <= 1) load(page) else super.goBack()
    }

    private fun setReading(reading: Boolean) {
        if (isReading == reading) return
        isReading = reading
        changedAt = SystemClock.uptimeMillis()
        onReading(reading)
    }

    /** Hides the bars after a bit of scrolling down, and brings them back after a bit of scrolling up. */
    private fun onScrolled(y: Int) {
        // The page moves by itself when the bars come and go.
        if (SystemClock.uptimeMillis() - changedAt < 600) {
            turnedY = y
            if (y > 0) return
        }
        val enough = 24 * resources.displayMetrics.density
        // On a page that is hardly longer than the screen, hiding the bars would end the scrolling that hid them.
        val isLong = computeVerticalScrollRange() > height * 1.5f
        if (isReading) {
            turnedY = maxOf(turnedY, y)
            if (y <= 0 || turnedY - y > enough) setReading(false)
        } else {
            turnedY = minOf(turnedY, y)
            if (isLong && y - turnedY > enough) setReading(true)
        }
    }

    private fun tell(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    private fun openOutside(address: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            tell("No app on this phone opens that link.")
        } catch (e: RuntimeException) {
            tell("That link can't be opened.")
        }
    }

    private inner class Client : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            if (needsMaking(request.url)) {
                val list = copyBackForwardList()
                val trail = (1..list.currentIndex).mapNotNull { list.getItemAtIndex(it)?.url }
                onFollow(request.url, trail)
                return true
            }
            return when (request.url.scheme?.lowercase()) {
                "file", "https", "about", "data", "blob", "javascript" -> {
                    // Another page starts its own console. A place on the same page doesn't.
                    val here = view.url?.substringBefore('#')
                    if (request.url.scheme != "javascript" && request.url.toString().substringBefore('#') != here) onNewPage()
                    false
                }
                // Those could start any part of another app.
                "intent", "android-app", "content" -> {
                    tell("The app doesn't open this kind of link.")
                    true
                }
                else -> {
                    // Only for a tap: a page must not start other apps by itself.
                    if (request.hasGesture()) openOutside(request.url)
                    true
                }
            }
        }

        /** Whether [url] is a Markdown text, a table or subtitles in the app's reach. */
        private fun needsMaking(url: Uri): Boolean {
            val name = url.lastPathSegment ?: return false
            return FileTypes.hasPreview(name) && !FileTypes.isPage(name) &&
                (url.scheme == "file" || picked?.holds(url) == true)
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val page = shown ?: return null
            val url = request.url
            val encoding = (page as? Page.Local)?.takeIf { it.isPicked && request.isForMainFrame && url.toString() == it.address }?.encoding
            val pages = page.picked
            return when {
                pages != null && pages.holds(url) -> pages.answer(url, encoding)
                PickedPages.isMadeUp(url) -> PickedPages.nothing()
                encoding != null && url.scheme == "file" -> try {
                    WebResourceResponse("text/html", encoding, FileInputStream(File(url.path.orEmpty())))
                } catch (e: IOException) {
                    null // the web view says what is wrong
                }
                else -> null
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame || request.url.path == "/favicon.ico") return
            val isMissing = error.errorCode == ERROR_FILE_NOT_FOUND || request.url.scheme == "file"
            noteMissing(request.url, if (isMissing) "was not found" else "didn't load (${error.description})")
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame || request.url.path == "/favicon.ico") return
            noteMissing(request.url, if (response.statusCode == 404) "was not found" else "didn't load (${response.statusCode})")
        }

        private fun noteMissing(address: Uri, what: String) {
            val folder = url?.substringBefore('#')?.substringBefore('?')?.substringBeforeLast('/')?.plus("/")
            val full = address.toString()
            val name = if (folder != null && full.startsWith(folder)) Uri.decode(full.removePrefix(folder)) else full
            onConsole(ConsoleLine(ConsoleLine.Level.ERROR, "$name $what", sourceOf(url, 0)))
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            runScripts()
            turnedY = 0
            setReading(false)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (forgetHistory) {
                forgetHistory = false
                clearHistory()
            }
            runScripts()
            onCanGoBack(canGoBack())
            (shown as? Page.Made)?.place?.let { place ->
                evaluateJavascript("(document.getElementById(${JSONObject.quote(place)}) || { scrollIntoView: function () {} }).scrollIntoView()", null)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (!forgetHistory) onCanGoBack(canGoBack())
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onStopped()
            return true
        }
    }

    private fun sourceOf(address: String?, line: Int): String {
        val name = address?.let { Uri.parse(it).lastPathSegment } ?: return ""
        return if (line > 0) "$name:$line" else name
    }

    private inner class Dialogs : WebChromeClient() {

        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            val text = message.message().orEmpty()
            // Files that are missing get a line of their own, with their name in it.
            if (text.startsWith("Failed to load resource")) return true
            val level = when (message.messageLevel()) {
                ConsoleMessage.MessageLevel.ERROR -> ConsoleLine.Level.ERROR
                ConsoleMessage.MessageLevel.WARNING -> ConsoleLine.Level.WARNING
                else -> ConsoleLine.Level.MESSAGE
            }
            onConsole(ConsoleLine(level, text, sourceOf(message.sourceId(), message.lineNumber())))
            return true
        }

        override fun onShowFileChooser(
            view: WebView, answer: ValueCallback<Array<Uri>>, wish: FileChooserParams
        ): Boolean {
            onFileWish(
                FileWish(
                    types = wish.acceptTypes.orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() },
                    several = wish.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
                    answer = { answer.onReceiveValue(it?.toTypedArray()) }
                )
            )
            return true
        }

        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean =
            ask(message, result, canCancel = false) { result.confirm() }

        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean =
            ask(message, result, canCancel = true) { result.confirm() }

        override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean {
            val field = EditText(context).apply { setText(defaultValue.orEmpty()) }
            return ask(message, result, canCancel = true, field) { result.confirm(field.text.toString()) }
        }

        override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
            result.confirm()
            return true
        }

        private fun ask(message: String?, result: JsResult, canCancel: Boolean, field: EditText? = null, onOk: () -> Unit): Boolean {
            if (!isAttachedToWindow) {
                result.cancel()
                return true
            }
            AlertDialog.Builder(context)
                .setTitle("The page says")
                .setMessage(message)
                .setView(field)
                .setPositiveButton(android.R.string.ok) { _, _ -> onOk() }
                .apply { if (canCancel) setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() } }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }
    }

    companion object {
        const val MAX_MADE_BYTES = 64 * 1024 * 1024
    }
}
