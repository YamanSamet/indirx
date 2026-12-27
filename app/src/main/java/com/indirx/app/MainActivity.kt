package com.indirx.app

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.net.Uri
import android.os.*
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    companion object {
        internal var updateBackendFactory: (Context) -> UpdateBackend = { GitHubUpdates(it) }
        private const val PAGE_SIZE = 5
        private const val PICK_FOLDER = 41
        private const val PICK_AND_DOWNLOAD = 44
    }
    private lateinit var updateBackend: UpdateBackend
    private var nextUpdateCheck = 0L
    private var checkingUpdates = false
    private var foreground = false
    private var pendingOffer: UpdateOffer? = null
    private var pendingInstaller: Pair<java.io.File, AppUpdate>? = null
    private val appInstaller by lazy { AppInstaller(this) }
    private lateinit var ui: DownloadUi
    private val link get() = ui.link
    private var items: List<MediaItem> = emptyList()
    // Keep selection independent of the visible page, including repeated URLs.
    private val selected = mutableSetOf<Int>()
    private var pageIndex = 0
    private var resultsTitle = "Bulunan içerikler"
    private var isPlaylist = false
    private var videoFormat = 8
    private var audioFormat = 0
    private var selectedFormat = 0
    private var loading = false
    private var inspecting = false
    private var downloadStarting = false
    private var folderRequestRevision: Long? = null
    private var resolvedLink: String? = null
    internal var linkRevision = 0L
        private set
    private val prefs by lazy { getSharedPreferences("indirx", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private val formatNames = arrayOf("Ses · MP3", "Ses · M4A", "Ses · FLAC", "Ses · OPUS", "Ses · OGG", "Ses · WAV", "Ses · AAC", "Ses · ALAC", "Video · MP4", "Video · MKV", "Video · WEBM", "Video · MOV", "Video · AVI", "Video · FLV")
    private val formatValues = arrayOf("audio:mp3", "audio:m4a", "audio:flac", "audio:opus", "audio:vorbis", "audio:wav", "audio:aac", "audio:alac", "video:mp4", "video:mkv", "video:webm", "video:mov", "video:avi", "video:flv")
    private val refresh = object : Runnable {
        override fun run() {
            refreshDownloadUi()
            checkAutomaticUpdates()
            handler.postDelayed(this, 400)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { finish() }
        }
        ui = DownloadUi(this)
        setContentView(ui.page)
        ViewCompat.setOnApplyWindowInsetsListener(ui.page) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        ui.paste.setOnClickListener {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip
            val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.trim()
            if (pasted.isNullOrBlank()) toast("Panoda bağlantı bulunamadı.") else link.setText(pasted)
        }
        ui.find.setOnClickListener { inspect() }
        link.setOnEditorActionListener { _, action, event ->
            val search = action == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (search && ui.find.isEnabled) inspect()
            search
        }
        ui.selectAll.setOnClickListener {
            val select = selected.size < items.size
            if (select) selected.addAll(items.indices) else selected.clear()
            ui.checkPage(select)
            updateCount()
        }
        ui.previous.setOnClickListener { changePage(-1) }
        ui.next.setOnClickListener { changePage(1) }
        ui.allHistory.setOnClickListener {
            AlertDialog.Builder(this).setTitle("İndirme ayrıntıları")
                .setMessage(DownloadState.history.trimEnd()).setPositiveButton("Kapat", null).show()
        }
        ui.cancel.setOnClickListener {
            if (DownloadState.running.get() && !DownloadState.cancelled) {
                DownloadState.cancelled = true
                refreshDownloadUi()
                startService(Intent(this, DownloadService::class.java).setAction("cancel"))
            }
        }
        val previous = readFormat("format", 8)
        videoFormat = readFormat("video_format", if (previous >= 8) previous else 8).coerceIn(8, 13)
        audioFormat = readFormat("audio_format", if (previous < 8) previous else 0).coerceIn(0, 7)
        selectedFormat = previous
        ui.videoTab.setOnClickListener { changeMode(true) }
        ui.audioTab.setOnClickListener { changeMode(false) }
        ui.format.setOnClickListener { chooseFormat() }
        updateFormatUI()
        ui.folder.setOnClickListener { pickFolder(PICK_FOLDER) }
        showFolder()
        ui.download.setOnClickListener { startDownload() }
        // Önceki indirme kayıtları uygulama yeniden açıldığında gösterilmez.
        prefs.edit().remove("history").apply()
        // Search results are session-only. Remove data persisted by older versions.
        prefs.edit().remove("link").remove("items").remove("collection").remove("playlist").apply()
        updateBackend = updateBackendFactory(applicationContext)
        link.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                linkRevision++
                inspecting = false
                if (DownloadState.running.get() || DownloadState.hasOperation) downloadStarting = false
                DownloadState.clearCompletedOperation()
                clearResults()
                refreshDownloadUi()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        receive(intent)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
    }
    private fun receive(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val url = intent.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("https?://[^\\s]+").find(it)?.value }
        if (url != null && Engine.validUrl(url)) link.setText(url)
        else toast(SupportedPlatforms.message)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }
    @Suppress("DEPRECATION")
    override fun onBackPressed() { finish() }
    override fun onStart() {
        super.onStart()
        DownloadState.beginVisibleSession()
        refreshDownloadUi()
    }
    override fun onResume() { super.onResume(); foreground = true; handler.post(refresh) }
    override fun onPause() { foreground = false; handler.removeCallbacks(refresh); prefs.edit().putBoolean("format_schema2", true).putInt("format", selectedFormat).putInt("video_format", videoFormat).putInt("audio_format", audioFormat).apply(); super.onPause() }
    private fun updateCount() {
        ui.count.text = "${items.size} içerik • ${selected.size} seçili"
        ui.selectAll.text = if (selected.size == items.size) "Tümünü kaldır" else "Tümünü seç"
        updateAction()
    }
    private fun hasCurrentResults() = items.isNotEmpty() && resolvedLink == link.text.toString()
    private fun TextView.showText(value: String) {
        if (text != value) text = value
    }
    private fun updateAction() {
        val ready = hasCurrentResults() && selected.isNotEmpty()
        val idle = !updateBusy()
        ui.find.isEnabled = idle && link.text.isNotBlank()
        ui.find.showText(if (inspecting) "Aranıyor…" else "İçerikleri bul")
        ui.download.isEnabled = idle && ready
        ui.download.showText(when {
            !ready -> "İndir"
            !prefs.contains("tree") -> "Klasör seç ve indir"
            isPlaylist -> "${selected.size} içerik indir"
            else -> "İndir"
        })
        val editable = !DownloadState.running.get() && !downloadStarting
        ui.folder.isEnabled = editable
        ui.videoTab.isEnabled = editable
        ui.audioTab.isEnabled = editable
        ui.format.isEnabled = editable
    }
    private fun readFormat(key: String, fallback: Int): Int {
        if (!prefs.contains(key)) return fallback
        val value = prefs.getInt(key, fallback)
        val migrated = if (prefs.getBoolean("format_schema2", false)) value else when {
            value == 8 -> 0
            value == 9 -> 8
            value >= 10 -> value - 2
            else -> value
        }
        return migrated.coerceIn(formatValues.indices)
    }
    private fun changeMode(video: Boolean) {
        selectedFormat = if (video) videoFormat else audioFormat
        updateFormatUI()
    }
    private fun chooseFormat() {
        val available = if (selectedFormat >= 8) (8..13).toList() else (0..7).toList()
        val labels = available.map { formatNames[it].substringAfter(" · ") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(if (selectedFormat >= 8) "Video biçimi" else "Ses biçimi")
            .setSingleChoiceItems(labels, available.indexOf(selectedFormat)) { dialog, index ->
                selectedFormat = available[index]
                if (selectedFormat >= 8) videoFormat = selectedFormat else audioFormat = selectedFormat
                updateFormatUI(); dialog.dismiss()
            }.setNegativeButton("Vazgeç", null).show()
    }
    private fun updateFormatUI() {
        val video = selectedFormat >= 8
        ui.videoTab.isSelected = video
        ui.audioTab.isSelected = !video
        ui.format.text = formatNames[selectedFormat].substringAfter(" · ") + "  ▾"
        ui.format.contentDescription = "Dosya biçimi: ${formatNames[selectedFormat]}"
        ui.formatHint.text = when {
            video -> "Mevcut en yüksek video kalitesi"
            selectedFormat in 0..4 -> "En yüksek ses kalitesi · Varsa kapak eklenir"
            else -> "Mevcut en yüksek ses kalitesi"
        }
    }

    private fun clearResults() {
        resolvedLink = null
        isPlaylist = false
        resultsTitle = "Bulunan içerikler"
        items = emptyList()
        selected.clear()
        pageIndex = 0
        ui.resetPage()
    }

    private fun changePage(delta: Int) {
        val target = pageIndex + delta
        if (target * PAGE_SIZE !in items.indices) return
        pageIndex = target
        renderPage()
        scrollToFound()
    }

    private fun renderPage() {
        ui.resetPage()
        val start = pageIndex * PAGE_SIZE
        val end = minOf(start + PAGE_SIZE, items.size)
        for (index in start until end) {
            if (isPlaylist) {
                ui.addResult(items[index], index in selected) { checked ->
                    val changed = if (checked) selected.add(index) else selected.remove(index)
                    if (changed) updateCount()
                }
            } else ui.addResult(items[index], true)
        }
        ui.previous.isEnabled = pageIndex > 0
        ui.next.isEnabled = end < items.size
        ui.pageNumber.text = "${pageIndex + 1} / ${(items.size + PAGE_SIZE - 1) / PAGE_SIZE}"
        updateCount()
    }
    private fun inspect() {
        if (updateBusy()) return
        val url = link.text.toString().trim()
        if (!Engine.validUrl(url)) { toast(SupportedPlatforms.message); return }
        val revision = linkRevision
        loading = true
        inspecting = true
        DownloadState.clearCompletedOperation()
        clearResults()
        dismissKeyboard()
        refreshDownloadUi()
        Thread {
            val result = try { Result.success(Engine.inspect(applicationContext, url)) }
                catch (e: Exception) { Result.failure(e) }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                loading = false
                inspecting = false
                result.onSuccess { completeInspection(it, revision) }
                    .onFailure {
                        if (revision == linkRevision) AlertDialog.Builder(this).setTitle("İçerik bulunamadı")
                            .setMessage(Errors.message(it as Exception)).setPositiveButton("Tamam", null).show()
                    }
                refreshDownloadUi()
            }
        }.start()
    }
    internal fun completeInspection(found: MediaResult, revision: Long) {
        if (!isDestroyed && revision == linkRevision) displayFound(found)
    }
    internal fun displayFound(found: MediaResult) {
        clearResults()
        resolvedLink = link.text.toString()
        isPlaylist = found.isPlaylist && found.items.size > 1
        items = found.items
        if (isPlaylist && found.title.isNotBlank()) resultsTitle = found.title
        if (!isPlaylist) selected.addAll(items.indices)
        renderPage()
        refreshDownloadUi()
        scrollToFound()
    }

    private fun dismissKeyboard() {
        link.clearFocus()
        ui.root.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(link.windowToken, 0)
    }

    private fun scrollToFound() {
        val revision = linkRevision
        val pageScroll = ui.page
        dismissKeyboard()
        pageScroll.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                pageScroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                if (!isDestroyed && revision == linkRevision && hasCurrentResults() && ui.contentSection.isVisible)
                    pageScroll.scrollTo(0, ui.contentSection.top)
            }
        })
        pageScroll.requestLayout()
    }

    private fun refreshDownloadUi() {
        val running = DownloadState.running.get()
        val showOperation = running || DownloadState.hasOperation
        if (showOperation) downloadStarting = false
        val active = running || downloadStarting
        val showItems = !active && items.isNotEmpty()
        ui.contentSection.isVisible = showItems || inspecting || active || showOperation
        ui.collectionName.showText(when {
            inspecting -> "Bağlantı çözümleniyor…"
            downloadStarting -> "İndirme hazırlanıyor…"
            running -> "İndirme durumu"
            showOperation && !showItems -> "İndirme sonucu"
            else -> resultsTitle
        })
        ui.results.isVisible = showItems
        ui.selectionRow.isVisible = showItems && isPlaylist
        ui.pager.isVisible = showItems && items.size > PAGE_SIZE
        ui.downloadStatus.isVisible = showOperation
        ui.cancel.isVisible = running
        if (showOperation) with(ui) {
            status.showText(DownloadState.status)
            detail.showText(DownloadState.detail)
            val value = DownloadState.progress
            progress.isIndeterminate = running && value < 0
            progress.isVisible = running || value == 100
            percent.isVisible = progress.isVisible && value >= 0
            if (percent.isVisible) {
                percent.showText("%${value.coerceIn(0, 100)}")
                progress.setProgress(value.coerceIn(0, 100), true)
            }
            cancel.isEnabled = running && !DownloadState.cancelled
            cancel.showText(if (DownloadState.cancelled && running) "İptal ediliyor…" else "İndirmeyi iptal et")
            history.isVisible = DownloadState.history.isNotBlank()
            allHistory.isVisible = history.isVisible
            history.showText(DownloadState.history)
        }
        updateAction()
    }
    private fun startDownload() {
        if (updateBusy() || !hasCurrentResults() || selected.isEmpty()) return
        val tree = prefs.getString("tree", null) ?: return pickFolder(PICK_AND_DOWNLOAD)
        val queue = JSONArray()
        items.forEachIndexed { index, item ->
            if (index in selected) queue.put(JSONObject().put("title", item.title).put("url", item.url))
        }
        // Avoid Binder size limits for large playlists.
        val file = java.io.File(filesDir, "pending-${System.nanoTime()}.json")
        DownloadState.clearCompletedOperation()
        downloadStarting = true
        refreshDownloadUi()
        try {
            file.writeText(queue.toString())
            startForegroundService(Intent(this, DownloadService::class.java).putExtra("queuePath", file.absolutePath).putExtra("tree", tree).putExtra("format", formatValues[selectedFormat]))
            scrollToFound()
        } catch (e: Exception) {
            file.delete(); downloadStarting = false; refreshDownloadUi(); toast(Errors.message(e))
        }
    }
    private fun updateBusy() = loading || downloadStarting || folderRequestRevision != null ||
        UpdateState.applying.get() || DownloadState.running.get()
    private fun checkAutomaticUpdates() {
        if (!foreground || isDestroyed || isFinishing || updateBusy()) return
        pendingInstaller?.let { ready ->
            pendingInstaller = null
            try { appInstaller.prepare(ready.first, ready.second) }
            catch (e: Exception) { updateError(e.message ?: "Güncelleme kurulamadı.") }
            return
        }
        pendingOffer?.let { offer -> pendingOffer = null; presentUpdateOffer(offer); return }
        if (checkingUpdates || System.currentTimeMillis() < nextUpdateCheck) return
        checkingUpdates = true
        nextUpdateCheck = System.currentTimeMillis() + 6 * 60 * 60 * 1000L
        Thread {
            val offer = runCatching { updateBackend.check() }.getOrDefault(UpdateOffer())
            runOnUiThread {
                checkingUpdates = false
                if (!isDestroyed && !isFinishing && offer.available) {
                    pendingOffer = offer
                    if (foreground && !updateBusy()) { pendingOffer = null; presentUpdateOffer(offer) }
                }
            }
        }.start()
    }
    internal fun presentUpdateOffer(offer: UpdateOffer) {
        if (!offer.available || isDestroyed || isFinishing) return
        if (!foreground || updateBusy()) { pendingOffer = offer; return }
        val message = listOfNotNull(offer.app?.let { "İndirX ${it.version} mevcut." }, offer.engine?.let { "İndirme altyapısı $it mevcut." })
            .joinToString("\n") + "\n\nGüncellemeler yüklensin mi? Uygulama için Android'in kurulum onayı da istenir."
        AlertDialog.Builder(this).setTitle("Güncelleme mevcut").setMessage(message)
            .setNegativeButton("Daha sonra", null)
            .setPositiveButton("Yükle") { _, _ -> applyUpdates(offer) }.show()
    }
    private fun applyUpdates(offer: UpdateOffer) {
        if (updateBusy()) { pendingOffer = offer; return }
        if (!UpdateState.applying.compareAndSet(false, true)) { pendingOffer = offer; return }
        loading = true; updateAction(); toast("Onaylanan güncellemeler hazırlanıyor…")
        Thread {
            var error: String? = null
            if (offer.engine != null) runCatching { updateBackend.updateEngine() }.onFailure { error = Errors.message(it as? Exception ?: Exception(it)) }
            val file = offer.app?.let { app -> runCatching { updateBackend.download(app) }.onFailure { error = Errors.message(it as? Exception ?: Exception(it)) }.getOrNull() }
            runOnUiThread {
                UpdateState.applying.set(false)
                loading = false
                if (!isDestroyed && !isFinishing) {
                    refreshDownloadUi()
                    if (file != null) pendingInstaller = file to requireNotNull(offer.app)
                    else if (error == null) toast("İndirme altyapısı güncellendi.")
                    error?.let { if (file != null) toast("İndirme altyapısı güncellenemedi: $it") else updateError(it) }
                    if (file != null || error == null) checkAutomaticUpdates()
                }
            }
        }.start()
    }
    private fun updateError(message: String) {
        AlertDialog.Builder(this).setTitle("Güncelleme yüklenemedi").setMessage(message).setPositiveButton("Tamam", null).show()
    }
    private fun showFolder() {
        val path = prefs.getString("tree", null)?.let { Uri.parse(it).lastPathSegment?.removePrefix("primary:") }
        ui.folder.text = if (path.isNullOrBlank()) "Kayıt klasörünü seç" else "Kayıt yeri: $path"
        ui.folder.contentDescription = if (path.isNullOrBlank()) "Kayıt klasörünü seç" else "Kayıt klasörünü değiştir: $path"
    }
    private fun pickFolder(request: Int) {
        if (folderRequestRevision != null) return
        folderRequestRevision = linkRevision
        updateAction()
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION), request)
        } catch (e: ActivityNotFoundException) {
            folderRequestRevision = null
            updateAction()
            toast("Klasör seçici açılamadı.")
        }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == AppInstaller.PERMISSION_REQUEST) {
            try { appInstaller.continueInstall(false) } catch (e: Exception) { updateError(e.message ?: "Kurulum başlatılamadı.") }
        }
        if (requestCode != PICK_FOLDER && requestCode != PICK_AND_DOWNLOAD) return
        val continueDownload = requestCode == PICK_AND_DOWNLOAD && folderRequestRevision == linkRevision
        folderRequestRevision = null
        updateAction()
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val required = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            check((data.flags and required) == required)
            contentResolver.takePersistableUriPermission(uri, required)
            prefs.edit().putString("tree", uri.toString()).apply()
        } catch (e: Exception) {
            toast("Klasör izni alınamadı. Başka bir klasör seç.")
            return
        }
        showFolder()
        updateAction()
        if (continueDownload) startDownload()
    }
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
}
