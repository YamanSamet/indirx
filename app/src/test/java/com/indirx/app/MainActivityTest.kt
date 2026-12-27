package com.indirx.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import java.util.concurrent.TimeUnit
import java.io.File
import org.json.JSONArray

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityTest {
    private var controller: ActivityController<MainActivity>? = null

    @Before fun reset() {
        UpdateState.applying.set(false)
        MainActivity.updateBackendFactory = { object : UpdateBackend {
            override fun check() = UpdateOffer()
            override fun updateEngine() = error("Unexpected engine update in UI test")
            override fun download(update: AppUpdate): File = error("Unexpected application download in UI test")
        } }
        DownloadState.running.set(false)
        DownloadState.beginVisibleSession()
    }

    @After fun finish() {
        controller?.pause()?.stop()?.destroy()
        DownloadState.running.set(false)
        DownloadState.beginVisibleSession()
        MainActivity.updateBackendFactory = { GitHubUpdates(it) }
    }

    private fun launch(): MainActivity {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller!!.get()
    }

    private fun tick() = shadowOf(Looper.getMainLooper()).idleFor(450, TimeUnit.MILLISECONDS)

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun inside(child: View, ancestor: View): Boolean {
        var current: View? = child
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }

    private fun assertSinglePanel(activity: MainActivity) {
        val found = activity.findViewById<View>(R.id.found_contents)
        for (id in listOf(R.id.found_results, R.id.download_status, R.id.download_status_text,
                R.id.download_detail, R.id.download_progress, R.id.cancel_download, R.id.download_history)) {
            assertTrue("Control $id must stay inside found contents", inside(activity.findViewById(id), found))
        }
        val texts = descendants(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertFalse("There must be no standalone bottom Downloads section", texts.contains("İndirmeler"))
        assertEquals(1, descendants(activity.window.decorView).count { it.id == R.id.found_contents })
        val heading = activity.findViewById<TextView>(R.id.collection_name)
        assertTrue(inside(heading, found) && heading.text.isNotBlank())
    }

    private fun showMedia(activity: MainActivity, playlist: Boolean = false) {
        activity.findViewById<EditText>(R.id.link_input).setText("https://youtu.be/BaW_jenozKc")
        val items = (1..if (playlist) 2 else 1).map { MediaItem("Test video $it", "https://youtu.be/BaW_jenozKc", "0:30") }
        activity.displayFound(MediaResult("Test collection", items, playlist))
    }

    @Test fun initialScreenHasNoBottomDownloadsOrIdleProgressPanel() {
        val application: android.app.Application = RuntimeEnvironment.getApplication()
        val prefs = application.getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().putString("history", "old history").putString("tree", "content://test/folder").commit()
        val activity = launch()
        assertSinglePanel(activity)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.found_contents).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.download_status).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancel_download).visibility)
        val download = activity.findViewById<Button>(R.id.start_download)
        assertEquals(View.VISIBLE, download.visibility)
        assertFalse(download.isEnabled)
        assertEquals("İNDİRX ${BuildConfig.VERSION_NAME}", activity.findViewById<TextView>(R.id.version_text).text.toString())
        download.performClick()
        assertNull(shadowOf(activity.application).nextStartedService)
        assertFalse(prefs.contains("history"))
        assertEquals("content://test/folder", prefs.getString("tree", null))
    }

    private fun layoutPage(page: ScrollView, width: Int, height: Int, bottomInset: Int) {
        page.setPadding(0, 24, 0, bottomInset)
        page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, width, height)
        page.viewTreeObserver.dispatchOnGlobalLayout()
    }

    private fun assertPageFits(page: ScrollView) {
        val root = page.findViewById<LinearLayout>(R.id.main_content)
        val footer = page.findViewById<LinearLayout>(R.id.footer_panel)
        val download = page.findViewById<Button>(R.id.start_download)
        val version = page.findViewById<TextView>(R.id.version_text)
        val link = page.findViewById<View>(R.id.link_section)
        val preferences = page.findViewById<View>(R.id.download_preferences)
        assertEquals(page.height - page.paddingTop - page.paddingBottom, root.height)
        assertEquals(0, page.scrollY)
        assertFalse(page.canScrollVertically(1))
        assertTrue(link.bottom <= preferences.top && preferences.bottom <= footer.top)
        for (panel in listOf(link, preferences, footer, page.findViewById(R.id.found_contents))) {
            if (panel.isShown) assertEquals(panel.left, root.width - panel.right)
        }
        assertTrue(download.height >= 48 && download.bottom <= version.top)
        assertTrue(root.paddingBottom in 8..20)
        assertEquals(page.height - page.paddingBottom - root.paddingBottom,
            root.top + footer.top + version.bottom)
    }

    @Test fun startPageFillsTheSafeAreaAfterResizingClearingResultsAndClosingTheKeyboard() {
        val activity = launch()
        val page = activity.findViewById<ScrollView>(R.id.page_scroll)
        for (height in listOf(852, 1024, 740)) {
            layoutPage(page, 393, height, 48)
            assertPageFits(page)
        }
        layoutPage(page, 393, 852, 380)
        page.scrollTo(0, page.height)
        assertTrue(page.scrollY > 0)
        val root = page.findViewById<View>(R.id.main_content)
        assertEquals(page.height - page.paddingBottom, root.bottom - page.scrollY)
        layoutPage(page, 393, 852, 24)
        assertPageFits(page)
        showMedia(activity, playlist = true)
        layoutPage(page, 393, 852, 48)
        assertTrue(page.findViewById<View>(R.id.found_contents).isShown)
        page.findViewById<EditText>(R.id.link_input).text.clear()
        layoutPage(page, 393, 852, 48)
        assertPageFits(page)
    }

    @Test @Config(qualifiers = "w320dp-h620dp-mdpi")
    fun shortPhoneFitsTheStartPageWithoutShrinkingTouchTargets() {
        val page = launch().findViewById<ScrollView>(R.id.page_scroll)
        layoutPage(page, 320, 620, 48)
        assertPageFits(page)
        for (id in listOf(R.id.link_input, R.id.content_action, R.id.choose_folder, R.id.choose_format)) {
            assertTrue(page.findViewById<View>(id).height >= 48)
        }
    }

    @Test fun playlistAndDownloadStatesKeepTheFooterAtItsStartupPosition() {
        checkPlaylistViewport(393, 852, 3)
    }

    @Test @Config(qualifiers = "w320dp-h620dp-mdpi")
    fun compactPlaylistKeepsFullSizeRowsAndControlsInTheSafeArea() {
        checkPlaylistViewport(320, 620, 2)
    }

    @Test fun resizingTheListUsesTheSpaceForWholeRowsAndPreservesTheSelection() {
        val activity = launch()
        val page = activity.findViewById<ScrollView>(R.id.page_scroll)
        val list = page.findViewById<ListView>(R.id.found_results)
        val url = "https://www.youtube.com/playlist?list=PLtest"
        page.findViewById<EditText>(R.id.link_input).setText(url)
        activity.displayFound(MediaResult("Liste", List(500) { MediaItem("Video $it", url, "0:45") }, true))
        layoutPage(page, 393, 852, 48)
        descendants(list).filterIsInstance<CheckBox>().first().performClick()
        for ((height, rows) in listOf(852 to 3, 922 to 4, 982 to 5, 852 to 3)) {
            layoutPage(page, 393, height, 48)
            assertPageFits(page)
            assertEquals(rows, list.childCount)
            assertEquals(list.height, list.getChildAt(rows - 1).bottom)
            assertTrue(descendants(list).filterIsInstance<CheckBox>().first().isChecked)
        }
    }

    private fun checkPlaylistViewport(width: Int, height: Int, expectedRows: Int) {
        val activity = launch()
        val page = activity.findViewById<ScrollView>(R.id.page_scroll)
        val list = page.findViewById<ListView>(R.id.found_results)
        val footer = page.findViewById<View>(R.id.footer_panel)
        val button = page.findViewById<Button>(R.id.start_download)
        layoutPage(page, width, height, 48)
        assertPageFits(page)
        val startY = footer.top + button.top
        fun checkLayout() {
            layoutPage(page, width, height, 48)
            page.scrollTo(0, height)
            assertPageFits(page)
            assertEquals(startY, footer.top + button.top)
            for (id in listOf(R.id.content_action, R.id.choose_folder, R.id.choose_format)) {
                val control = page.findViewById<View>(id)
                assertTrue(control.isShown && control.width >= 48 && control.height >= 48)
            }
        }
        val url = "https://www.youtube.com/playlist?list=PLtest"
        page.findViewById<EditText>(R.id.link_input).setText(url)
        activity.displayFound(MediaResult("Liste", List(500) { MediaItem("Video $it", url, "2:25") }, true))
        checkLayout()
        assertEquals(expectedRows, list.childCount)
        assertEquals(52, list.getChildAt(0).height)
        assertEquals(list.height, list.getChildAt(expectedRows - 1).bottom)
        assertTrue(list.canScrollList(1))
        page.findViewById<Button>(R.id.select_all).performClick()
        list.setSelection(499)
        checkLayout()
        assertEquals(499, list.lastVisiblePosition)
        assertTrue(button.isEnabled)

        DownloadState.running.set(true)
        DownloadState.status = "300 / 500 • İndiriliyor"
        DownloadState.detail = "Çok uzun bir içerik başlığı ".repeat(8)
        DownloadState.record("Video 299 indirildi")
        tick()
        checkLayout()
        assertTrue(page.findViewById<Button>(R.id.cancel_download).isShown)
        DownloadState.running.set(false)
        DownloadState.status = "Tamamlandı"
        DownloadState.detail = "500 içerik indirildi • 0 hata"
        tick()
        checkLayout()
        assertTrue(list.isShown && (list.canScrollList(-1) || list.canScrollList(1)))
        descendants(page).filterIsInstance<Button>().single { it.text == "Tamamlandı · Ayrıntılar" }.performClick()
        val message = shadowOf(ShadowAlertDialog.getLatestAlertDialog()).message.toString()
        assertTrue(message.contains(DownloadState.detail) && message.contains("Video 299 indirildi"))
    }

    @Test fun foundSingleVideoAndPlaylistUseTheSamePanel() {
        val activity = launch()
        for (playlist in listOf(false, true)) {
            showMedia(activity, playlist)
            layoutPhone(activity)
            assertSinglePanel(activity)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.found_contents).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.found_results).visibility)
            assertEquals(View.GONE, activity.findViewById<View>(R.id.download_status).visibility)
            val expected = if (playlist) 2 else 1
            assertEquals(expected, (activity.findViewById<ViewGroup>(R.id.found_results)).childCount)
            assertEquals(if (playlist) "Test collection" else "Bulunan içerikler",
                activity.findViewById<TextView>(R.id.collection_name).text.toString())
        }
    }

    @Test @Config(qualifiers = "w480dp-h980dp-mdpi")
    fun resultsGrowOnlyUntilTheViewportIsFullAndShrinkForASingleAvailableItem() {
        val activity = launch()
        val link = activity.findViewById<EditText>(R.id.link_input)
        val found = activity.findViewById<ViewGroup>(R.id.found_contents)
        val rows = activity.findViewById<ListView>(R.id.found_results)
        val all = activity.findViewById<Button>(R.id.select_all)
        val download = activity.findViewById<Button>(R.id.start_download)
        val url = "https://www.youtube.com/playlist?list=PLtest"
        link.setText(url)
        val items = (1..500).map { MediaItem("Video $it", url, "2:25") }
        fun show(count: Int, playlist: Boolean = true): Int {
            activity.displayFound(MediaResult("Liste", items.take(count), playlist))
            layoutPhone(activity)
            return found.height
        }
        val single = show(1, playlist = false)
        val singleRowHeight = rows.height
        assertTrue(singleRowHeight > 0)
        assertEquals(single, show(1))
        assertEquals(1, rows.childCount)
        assertFalse(all.isShown)
        assertFalse(rows.canScrollList(1))
        assertEquals(0, rows.paddingRight)
        assertTrue(download.isEnabled)
        var previousHeight = single
        for (count in 2..5) {
            val height = show(count)
            assertEquals(count, rows.count)
            assertTrue("$count items: $height after $previousHeight, viewport=${rows.height}", height > previousHeight)
            // Some font metrics make even a single-line row taller than the 52 dp minimum.
            val content = count * rows.getChildAt(0).height + (count - 1) * rows.dividerHeight
            assertEquals(minOf(284, content), rows.height)
            assertEquals(content > 284, rows.canScrollList(1))
            previousHeight = height
        }
        val full = show(6)
        assertEquals(previousHeight, full)
        assertEquals(full, show(500))
        assertEquals(500, rows.count)
        assertTrue(rows.childCount in 1..5)
        assertTrue(rows.canScrollList(1))
        assertTrue(rows.paddingRight > 0)
        assertFalse(descendants(found).filterIsInstance<Button>().any { it.text in listOf("Önceki", "Sonraki") })
        rows.setSelection(499)
        layoutPhone(activity)
        assertEquals(499, rows.lastVisiblePosition)
        assertEquals(full, found.height)
        assertEquals(single, show(1))
        assertEquals(singleRowHeight, rows.height)
        assertEquals(0, rows.paddingRight)
        assertEquals(0, rows.firstVisiblePosition)
        link.text.clear()
        assertEquals(View.GONE, found.visibility)
    }

    @Test fun downloadConversionAndCompletionStayInsideFoundContents() {
        val activity = launch()
        showMedia(activity)
        DownloadState.running.set(true)
        DownloadState.hasOperation = true
        DownloadState.status = "İndiriliyor"
        DownloadState.detail = "Test video 1"
        DownloadState.progress = 37
        tick()
        assertSinglePanel(activity)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.download_status).visibility)
        assertEquals("İndiriliyor", activity.findViewById<TextView>(R.id.download_status_text).text.toString())
        assertEquals(37, activity.findViewById<ProgressBar>(R.id.download_progress).progress)
        assertEquals("%37", activity.findViewById<TextView>(R.id.progress_percent).text.toString())
        assertFalse(activity.findViewById<Button>(R.id.choose_format).isEnabled)
        assertTrue(activity.findViewById<Button>(R.id.cancel_download).isEnabled)
        assertFalse(activity.findViewById<Button>(R.id.content_action).isEnabled)
        assertFalse(activity.findViewById<Button>(R.id.start_download).isEnabled)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.start_download).visibility)

        DownloadState.status = "Dönüştürülüyor / kapak ekleniyor"
        DownloadState.progress = -1
        tick()
        assertTrue(activity.findViewById<ProgressBar>(R.id.download_progress).isIndeterminate)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.progress_percent).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.cancel_download).visibility)

        DownloadState.status = "Tamamlandı"
        DownloadState.progress = 100
        DownloadState.record("test.mp4 — İndirildi")
        DownloadState.running.set(false)
        tick()
        assertEquals("Tamamlandı", activity.findViewById<TextView>(R.id.download_status_text).text.toString())
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancel_download).visibility)
        assertTrue(activity.findViewById<Button>(R.id.choose_format).isEnabled)
        assertTrue(activity.findViewById<TextView>(R.id.download_history).text.contains("test.mp4"))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.start_download).visibility)
        assertSinglePanel(activity)
    }

    @Test fun reopeningDuringDownloadStillShowsProgressAndSendsCancellation() {
        DownloadState.running.set(true)
        DownloadState.hasOperation = true
        DownloadState.status = "İndiriliyor"
        DownloadState.detail = "Background video"
        DownloadState.progress = -1
        val activity = launch()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.found_contents).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.download_status).visibility)
        assertTrue(activity.findViewById<ProgressBar>(R.id.download_progress).isIndeterminate)
        val cancel = activity.findViewById<Button>(R.id.cancel_download)
        assertTrue(cancel.isEnabled)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.start_download).visibility)
        assertFalse(activity.findViewById<Button>(R.id.start_download).isEnabled)
        cancel.performClick()
        assertTrue(DownloadState.cancelled)
        assertFalse(cancel.isEnabled)
        val command = requireNotNull(shadowOf(activity.application).nextStartedService)
        assertEquals("cancel", command.action)
        assertEquals(DownloadService::class.java.name, command.component!!.className)
        assertSinglePanel(activity)
    }

    @Test fun preferencesHaveNoSeparateDownloadButtonAndKeepFormatAndFolder() {
        val activity = launch()
        val preferences = activity.findViewById<View>(R.id.download_preferences)
        val action = activity.findViewById<Button>(R.id.content_action)
        assertFalse(inside(action, preferences))
        val buttons = descendants(preferences).filterIsInstance<Button>().map { it.text.toString() }
        assertFalse(buttons.any { it == "İndir" || it.startsWith("Seçilenleri indir") })
        assertTrue(buttons.containsAll(listOf("Video", "Ses", "Kayıt klasörünü seç")))
        assertEquals(1, descendants(activity.window.decorView).count { it.id == R.id.content_action })
        assertEquals("İçerikleri bul", action.text.toString())
        assertFalse(action.isEnabled)
        val texts = descendants(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertFalse(texts.any { it.contains("İndirme altyapısını güncelle") || it.contains("Geçmiş yalnızca bu oturumda gösterilir") })
        assertFalse((texts + SupportedPlatforms.message).any { it.contains("YouTube") || it.contains("Instagram") })
    }

    @Test fun bottomButtonStartsDownloadWithSelectedFormatAndBlocksDoubleTap() {
        val application: android.app.Application = RuntimeEnvironment.getApplication()
        val prefs = application.getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().putString("tree", "content://test/folder").putBoolean("format_schema2", true)
            .putInt("format", 8).putInt("video_format", 8).commit()
        val activity = launch()
        val link = activity.findViewById<EditText>(R.id.link_input)
        val find = activity.findViewById<Button>(R.id.content_action)
        val action = activity.findViewById<Button>(R.id.start_download)
        link.setText("https://youtu.be/BaW_jenozKc")
        assertEquals("İçerikleri bul", find.text.toString())
        assertTrue(find.isEnabled)
        assertEquals(View.VISIBLE, action.visibility)
        assertFalse(action.isEnabled)
        showMedia(activity)
        assertEquals("İçerikleri bul", find.text.toString())
        assertEquals(View.VISIBLE, action.visibility)
        assertEquals("İndir", action.text.toString())
        assertTrue(action.isEnabled)
        action.performClick()
        val command = requireNotNull(shadowOf(activity.application).nextStartedService)
        assertEquals(DownloadService::class.java.name, command.component!!.className)
        assertEquals("content://test/folder", command.getStringExtra("tree"))
        assertEquals("video:mp4", command.getStringExtra("format"))
        val queueFile = File(requireNotNull(command.getStringExtra("queuePath")))
        try {
            val queue = JSONArray(queueFile.readText())
            assertEquals(1, queue.length())
            assertEquals("Test video 1", queue.getJSONObject(0).getString("title"))
        } finally { queueFile.delete() }
        assertFalse(action.isEnabled)
        action.performClick()
        assertNull(shadowOf(activity.application).nextStartedService)
        DownloadState.hasOperation = true
        DownloadState.status = "Tamamlandı"
        tick()
        assertEquals("İndir", action.text.toString())
        assertTrue(action.isEnabled)
    }

    @Test @Config(qualifiers = "w320dp-h620dp-mdpi")
    fun selectAllStartsAtTheLeftEdgeOfTheListWithTheCountBesideIt() {
        val activity = launch()
        showMedia(activity, playlist = true)
        val all = activity.findViewById<Button>(R.id.select_all)
        val count = activity.findViewById<TextView>(R.id.selection_count)
        val list = activity.findViewById<ListView>(R.id.found_results)
        fun left(view: View) = IntArray(2).also { view.getLocationInWindow(it) }[0]
        fun checkRow(label: String, selected: Int) {
            layoutPhone(activity)
            assertTrue(all.isShown && count.isShown)
            assertEquals(label, all.text.toString())
            assertEquals("2 içerik • $selected seçili", count.text.toString())
            assertEquals(left(list), left(all))
            assertTrue(left(count) - (left(all) + all.width) in 1..16)
            assertTrue(count.top < all.bottom && count.bottom > all.top)
        }
        checkRow("Tümünü seç", 0)
        all.performClick()
        checkRow("Tümünü kaldır", 2)
        all.performClick()
        checkRow("Tümünü seç", 0)
    }

    @Test fun playlistRequiresSelectionOnTheBottomDownloadButton() {
        val activity = launch()
        showMedia(activity, playlist = true)
        layoutPhone(activity)
        val action = activity.findViewById<Button>(R.id.start_download)
        fun boxes() = descendants(activity.findViewById(R.id.found_results)).filterIsInstance<CheckBox>()
        assertEquals("İndir", action.text.toString())
        assertFalse(action.isEnabled)
        assertEquals("İçerikleri bul", activity.findViewById<Button>(R.id.content_action).text.toString())
        assertTrue(activity.findViewById<Button>(R.id.content_action).isEnabled)
        boxes()[0].isChecked = true
        assertTrue(action.isEnabled)
        activity.findViewById<Button>(R.id.select_all).performClick()
        layoutPhone(activity)
        assertTrue(boxes().all { it.isChecked })
        activity.findViewById<Button>(R.id.select_all).performClick()
        layoutPhone(activity)
        assertFalse(boxes().any { it.isChecked })
        assertFalse(action.isEnabled)
    }

    @Test fun formatCanBeChosenBeforeLinkAndChangedAfterSelectionWithoutLosingResults() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().putString("tree", "content://test/folder").commit()
        val activity = launch()
        val preferences = activity.findViewById<View>(R.id.download_preferences)
        val format = activity.findViewById<Button>(R.id.choose_format)
        val modes = descendants(preferences).filterIsInstance<Button>()
        fun setMode(name: String) = modes.single { it.text.toString() == name }.performClick()
        fun choose(position: Int) {
            format.performClick()
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            dialog.listView.performItemClick(null, position, position.toLong())
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue(format.isEnabled)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.found_contents).visibility)
        setMode("Ses")
        choose(5)
        assertTrue(format.text.startsWith("WAV"))
        showMedia(activity, playlist = true)
        layoutPhone(activity)
        assertTrue(format.text.startsWith("WAV"))
        val check = descendants(activity.findViewById(R.id.found_results)).filterIsInstance<CheckBox>().last()
        check.performClick()
        setMode("Video")
        choose(1)
        assertTrue(format.text.startsWith("MKV"))
        setMode("Ses")
        assertTrue(format.text.startsWith("WAV"))
        setMode("Video")
        assertTrue(check.isChecked)
        activity.findViewById<Button>(R.id.start_download).performClick()
        val command = requireNotNull(shadowOf(activity.application).nextStartedService)
        assertEquals("video:mkv", command.getStringExtra("format"))
        val queue = File(requireNotNull(command.getStringExtra("queuePath")))
        try {
            val items = JSONArray(queue.readText())
            assertEquals(1, items.length())
            assertEquals("Test video 2", items.getJSONObject(0).getString("title"))
        } finally { queue.delete() }
    }

    @Test fun recyclingPlaylistRowsPreservesSelectionAndQueueOrderIncludingDuplicateLinks() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().putString("tree", "content://test/folder").commit()
        val activity = launch()
        val url = "https://www.youtube.com/playlist?list=PLtest"
        activity.findViewById<EditText>(R.id.link_input).setText(url)
        activity.displayFound(MediaResult("Örnek liste", (1..12).map { MediaItem("Video $it", url, "5:15") }, true))
        val rows = activity.findViewById<ListView>(R.id.found_results)
        val action = activity.findViewById<Button>(R.id.start_download)
        val all = activity.findViewById<Button>(R.id.select_all)
        fun boxes() = descendants(rows).filterIsInstance<CheckBox>()
        fun scrollTo(index: Int) {
            rows.setSelectionFromTop(index, 0)
            layoutPhone(activity)
        }
        layoutPhone(activity)
        assertEquals(12, rows.count)
        scrollTo(5)
        val position = rows.firstVisiblePosition
        all.performClick()
        layoutPhone(activity)
        assertEquals(position, rows.firstVisiblePosition)
        assertEquals("12 içerik indir", action.text.toString())
        scrollTo(11)
        assertEquals("Video 12", boxes().last().text.toString())
        assertTrue(boxes().all { it.isChecked })
        all.performClick()
        layoutPhone(activity)
        assertFalse(action.isEnabled)
        boxes().last().performClick()
        scrollTo(0)
        assertTrue(boxes().none { it.isChecked })
        boxes().first().performClick()
        scrollTo(11)
        assertTrue(boxes().last().isChecked)
        scrollTo(0)
        assertTrue(boxes().first().isChecked)
        assertEquals("2 içerik indir", action.text.toString())
        action.performClick()
        val command = requireNotNull(shadowOf(activity.application).nextStartedService)
        val queue = File(requireNotNull(command.getStringExtra("queuePath")))
        try {
            val array = JSONArray(queue.readText())
            assertEquals(listOf("Video 1", "Video 12"), (0 until array.length()).map {
                array.getJSONObject(it).getString("title")
            })
        } finally { queue.delete() }
    }

    @Test fun swipingRowsAndDraggingTheRightScrollbarLeaveThePageAndDownloadButtonInPlace() {
        val activity = launch()
        val url = "https://www.youtube.com/playlist?list=PLtest"
        activity.findViewById<EditText>(R.id.link_input).setText(url)
        val items = (1..500).map { MediaItem("Video $it", url, "0:45") }
        activity.displayFound(MediaResult("Liste", items, true))
        layoutPhone(activity)
        val rows = activity.findViewById<ListView>(R.id.found_results)
        val page = activity.findViewById<ScrollView>(R.id.page_scroll)
        val button = activity.findViewById<Button>(R.id.start_download)
        fun y(view: View) = IntArray(2).also { view.getLocationInWindow(it) }[1]
        val offset = page.scrollY
        val footer = y(button)
        val listTop = y(rows)
        val height = rows.height
        val end = rows.height - 4f
        fun drag(x: Float, from: Float, to: Float) {
            val location = IntArray(2).also { rows.getLocationInWindow(it) }
            val origin = IntArray(2).also { page.getLocationInWindow(it) }
            val start = SystemClock.uptimeMillis()
            for (i in 0..6) {
                val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; 6 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
                val event = MotionEvent.obtain(start, start + i * 50L, action,
                    location[0] - origin[0] + x, location[1] - origin[1] + from + (to - from) * minOf(i, 5) / 5f, 0)
                try { page.dispatchTouchEvent(event) } finally { event.recycle() }
                layoutPhone(activity)
            }
            assertEquals(offset, page.scrollY)
            assertEquals(listTop, y(rows))
            assertEquals(height, rows.height)
            assertEquals(footer, y(button))
            assertFalse(button.isEnabled)
        }
        drag(rows.width / 2f, end, 4f)
        assertTrue(rows.firstVisiblePosition > 0)
        drag(rows.width - 3f, 12f, end)
        assertEquals(499, rows.lastVisiblePosition)
        assertFalse(rows.canScrollList(1))
        drag(rows.width / 2f, end, 4f)
        assertFalse(rows.canScrollList(1))
        drag(rows.width - 3f, end - 10f, 4f)
        assertEquals(0, rows.firstVisiblePosition)
        assertFalse(rows.canScrollList(-1))
    }

    @Test fun missingFolderPromptsBeforeDownloadAndCancelPreservesSelection() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().remove("tree").commit()
        val activity = launch()
        showMedia(activity)
        val download = activity.findViewById<Button>(R.id.start_download)
        assertEquals("Klasör seç ve indir", download.text.toString())
        download.performClick()
        val picker = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker.intent.action)
        assertNull(shadowOf(activity.application).nextStartedService)
        shadowOf(activity).receiveResult(picker.intent, android.app.Activity.RESULT_CANCELED, null)
        assertTrue(download.isEnabled)
        assertNull(shadowOf(activity.application).nextStartedService)
        download.performClick()
        val second = shadowOf(activity).nextStartedActivityForResult
        val tree = Uri.parse("content://test/tree/music")
        val answer = Intent().setData(tree).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        shadowOf(activity).receiveResult(second.intent, android.app.Activity.RESULT_OK, answer)
        val command = requireNotNull(shadowOf(activity.application).nextStartedService)
        assertEquals(tree.toString(), command.getStringExtra("tree"))
        File(requireNotNull(command.getStringExtra("queuePath"))).delete()
    }

    @Test fun folderChangeOrStaleFolderResponseCannotStartADownload() {
        val activity = launch()
        val folder = activity.findViewById<Button>(R.id.choose_folder)
        showMedia(activity)
        val tree = Uri.parse("content://test/tree/music")
        val answer = Intent().setData(tree).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        folder.performClick()
        val picker = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(picker.intent, android.app.Activity.RESULT_OK, answer)
        assertNull(shadowOf(activity.application).nextStartedService)
        assertTrue(folder.text.contains("music"))
        activity.getSharedPreferences("indirx", Context.MODE_PRIVATE).edit().remove("tree").commit()
        activity.findViewById<Button>(R.id.start_download).performClick()
        val again = shadowOf(activity).nextStartedActivityForResult
        showMedia(activity)
        shadowOf(activity).receiveResult(again.intent, android.app.Activity.RESULT_OK, answer)
        assertNull(shadowOf(activity.application).nextStartedService)
    }

    @Test fun changingOrClearingLinkResetsResultsAndCompletedStatusWithoutChangingPreferences() {
        val application: android.app.Application = RuntimeEnvironment.getApplication()
        val prefs = application.getSharedPreferences("indirx", Context.MODE_PRIVATE)
        prefs.edit().putString("tree", "content://test/folder").putBoolean("format_schema2", true)
            .putInt("format", 0).putInt("audio_format", 0).commit()
        val activity = launch()
        showMedia(activity, playlist = true)
        DownloadState.record("previous.mp3")
        DownloadState.status = "Tamamlandı"
        tick()
        val link = activity.findViewById<EditText>(R.id.link_input)
        val action = activity.findViewById<Button>(R.id.content_action)
        link.setText("")
        assertEquals("İçerikleri bul", action.text.toString())
        assertFalse(action.isEnabled)
        assertEquals(0, activity.findViewById<ViewGroup>(R.id.found_results).childCount)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.found_contents).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.download_status).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.start_download).visibility)
        assertFalse(activity.findViewById<Button>(R.id.start_download).isEnabled)
        assertFalse(DownloadState.hasOperation)
        assertTrue(DownloadState.history.contains("previous.mp3"))
        link.setText("https://www.instagram.com/reel/example/")
        assertEquals("İçerikleri bul", action.text.toString())
        assertTrue(action.isEnabled)
        showMedia(activity)
        link.setText("https://youtube.com/playlist?list=example")
        assertEquals("İçerikleri bul", action.text.toString())
        assertEquals(0, activity.findViewById<ViewGroup>(R.id.found_results).childCount)
        link.setText("   ")
        assertFalse(action.isEnabled)
        assertEquals("content://test/folder", prefs.getString("tree", null))
        assertEquals(0, prefs.getInt("format", -1))
    }

    @Test fun staleInspectionCannotRestoreResultsEvenAfterPastingTheSameLinkAgain() {
        val activity = launch()
        val link = activity.findViewById<EditText>(R.id.link_input)
        link.setText("https://youtu.be/BaW_jenozKc")
        val revision = activity.linkRevision
        link.setText("")
        link.setText("https://youtu.be/BaW_jenozKc")
        val found = MediaResult("Old result", listOf(MediaItem("Old video", link.text.toString(), "0:30")), false)
        activity.completeInspection(found, revision)
        assertEquals(0, activity.findViewById<ViewGroup>(R.id.found_results).childCount)
        assertEquals("İçerikleri bul", activity.findViewById<Button>(R.id.content_action).text.toString())
        activity.completeInspection(found, activity.linkRevision)
        assertEquals(1, activity.findViewById<ListView>(R.id.found_results).count)
        assertEquals("İçerikleri bul", activity.findViewById<Button>(R.id.content_action).text.toString())
        assertEquals(View.VISIBLE, activity.findViewById<Button>(R.id.start_download).visibility)
    }

    @Test fun newSharedLinkResetsTheDownloadAction() {
        val activity = launch()
        showMedia(activity)
        controller!!.newIntent(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "https://www.instagram.com/reel/example/"))
        assertEquals("İçerikleri bul", activity.findViewById<Button>(R.id.content_action).text.toString())
        assertEquals(0, activity.findViewById<ViewGroup>(R.id.found_results).childCount)
        assertTrue(activity.findViewById<Button>(R.id.content_action).isEnabled)
    }

    @Test fun editingLinkDoesNotInterruptAnActiveDownloadOrHideItsCancellation() {
        val activity = launch()
        showMedia(activity)
        DownloadState.running.set(true)
        DownloadState.hasOperation = true
        DownloadState.status = "İndiriliyor"
        DownloadState.detail = "Active music"
        DownloadState.progress = 42
        val link = activity.findViewById<EditText>(R.id.link_input)
        link.setText("https://www.instagram.com/reel/example/")
        assertTrue(DownloadState.running.get())
        assertEquals("Active music", DownloadState.detail)
        assertEquals(42, DownloadState.progress)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.download_status).visibility)
        assertTrue(activity.findViewById<Button>(R.id.cancel_download).isEnabled)
        assertFalse(activity.findViewById<Button>(R.id.content_action).isEnabled)
    }

    private fun layoutPhone(activity: MainActivity) {
        val decor = activity.window.decorView
        val metrics = activity.resources.displayMetrics
        decor.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        decor.viewTreeObserver.dispatchOnGlobalLayout()
    }

    @Test fun resultsOpenBetweenLinkAndPreferencesWithDownloadAtTheEndOfThePage() {
        val activity = launch()
        val root = activity.findViewById<LinearLayout>(R.id.main_content)
        val preferences = activity.findViewById<View>(R.id.download_preferences)
        val link = activity.findViewById<View>(R.id.link_section)
        val found = activity.findViewById<View>(R.id.found_contents)
        val download = activity.findViewById<Button>(R.id.start_download)
        val version = activity.findViewById<TextView>(R.id.version_text)
        val footer = activity.findViewById<LinearLayout>(R.id.footer_panel)
        val page = activity.findViewById<ScrollView>(R.id.page_scroll)
        assertSame(root, footer.parent)
        assertSame(footer, root.getChildAt(root.childCount - 1))
        assertSame(version, footer.getChildAt(footer.childCount - 1))
        assertSame(download, footer.getChildAt(footer.childCount - 2))
        assertEquals("İNDİRX ${BuildConfig.VERSION_NAME}", version.text.toString())
        assertEquals(View.VISIBLE, download.visibility)
        assertFalse(download.isEnabled)
        layoutPhone(activity)
        assertEquals(View.VISIBLE, preferences.visibility)
        assertEquals(View.GONE, found.visibility)
        assertTrue(preferences.top >= link.bottom)
        assertTrue(footer.top >= preferences.bottom)
        for (playlist in listOf(false, true)) {
            showMedia(activity, playlist)
            layoutPhone(activity)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(root.indexOfChild(link) + 1, root.indexOfChild(found))
            assertEquals(root.indexOfChild(found) + 1, root.indexOfChild(preferences))
            assertSame(download, footer.getChildAt(footer.childCount - 2))
            assertSame(version, footer.getChildAt(footer.childCount - 1))
            assertEquals(android.view.Gravity.CENTER_HORIZONTAL, (download.layoutParams as LinearLayout.LayoutParams).gravity)
            assertTrue(kotlin.math.abs(footer.width / 2 - download.left - download.width / 2) <= 1)
            assertTrue(found.top >= link.bottom)
            assertTrue(preferences.top >= found.bottom)
            assertTrue(footer.top >= preferences.bottom)
            assertTrue(version.top >= download.bottom)
            assertEquals(View.VISIBLE, download.visibility)
            assertEquals("İçerikleri bul", activity.findViewById<Button>(R.id.content_action).text.toString())
            page.scrollTo(0, page.height)
            assertPageFits(page)
        }
    }

    @Test fun onlyAConstrainedViewportNeedsToScrollToTheResultsAndStaleCallbacksDoNotScroll() {
        val activity = launch()
        val scroll = activity.findViewById<ScrollView>(R.id.page_scroll)
        val found = activity.findViewById<View>(R.id.found_contents)
        layoutPage(scroll, 393, 852, 48)
        showMedia(activity)
        layoutPage(scroll, 393, 852, 48)
        assertPageFits(scroll)
        showMedia(activity)
        layoutPage(scroll, 393, 852, 480)
        assertTrue(scroll.scrollY > 0)
        // Insets/IME and the next traversal can change the exact scroll range;
        // the required result is that the found-content heading is on screen.
        assertTrue(found.top - scroll.scrollY >= 0)
        assertTrue(found.top - scroll.scrollY < scroll.height - scroll.paddingBottom)
        scroll.scrollTo(0, 0)
        showMedia(activity)
        activity.findViewById<EditText>(R.id.link_input).setText("https://www.instagram.com/reel/another/")
        layoutPage(scroll, 393, 852, 480)
        assertEquals(0, scroll.scrollY)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.start_download).visibility)
        assertFalse(activity.findViewById<Button>(R.id.start_download).isEnabled)
    }
}
