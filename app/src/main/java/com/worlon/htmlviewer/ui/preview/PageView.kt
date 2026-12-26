package com.worlon.htmlviewer.ui.preview

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast

/** The web view of the preview: shows a [Page], and stays inside the app's own rules for links and scrolling. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class PageView(context: Context) : WebView(context) {

    /** Whether the bars around the page should be out of the way, because the person reads on. */
    var onReading: (Boolean) -> Unit = {}
    var onCanGoBack: (Boolean) -> Unit = {}
    /** The part of Android that draws the page has stopped. This view can't be used any more. */
    var onStopped: () -> Unit = {}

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
        setDownloadListener { _, _, _, _, _ -> tell("This link is a download, which the app can't save.") }
        setOnScrollChangeListener { _, _, y, _, _ -> onScrolled(y) }
    }

    fun show(page: Page) {
        if (page === shown) return
        shown = page
        load(page)
    }

    private fun load(page: Page) {
        forgetHistory = true
        when (page) {
            is Page.Local -> {
                settings.defaultTextEncodingName = page.encoding
                loadUrl(page.address)
            }
            is Page.Made -> loadDataWithBaseURL(page.folder, page.html, "text/html", "UTF-8", page.folder)
        }
    }

    override fun goBack() {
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
            return when (request.url.scheme?.lowercase()) {
                "file", "https", "about", "data", "blob", "javascript" -> false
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

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            turnedY = 0
            setReading(false)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (forgetHistory) {
                forgetHistory = false
                clearHistory()
            }
            onCanGoBack(canGoBack())
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (!forgetHistory) onCanGoBack(canGoBack())
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onStopped()
            return true
        }
    }

    private inner class Dialogs : WebChromeClient() {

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
}
