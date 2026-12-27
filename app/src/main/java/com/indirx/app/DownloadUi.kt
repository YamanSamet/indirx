package com.indirx.app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.view.isVisible
import kotlin.math.roundToInt

/** Shared styling and layout for the four steps on the download page. */
internal class DownloadUi(private val context: Activity) {
    private val accent = 0xff9cbcff.toInt()
    private val ink = 0xffedf2ff.toInt()
    private val muted = 0xffb0c0dc.toInt()
    private val field = 0xff101a2b.toInt()
    private val edge = 0xff3c5376.toInt()
    private val navy = 0xff0e192e.toInt()
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val config = context.resources.configuration
    private val textWidth = config.screenWidthDp / config.fontScale
    private val narrow = textWidth < 350
    private val largeText = textWidth < 290
    private val margin = dp(if (narrow) 10 else 14)
    private val inset = dp(if (narrow) 10 else 12)
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()

    private fun surface(top: Int, bottom: Int = top, radius: Int = 11, stroke: Int = 0) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    // The brighter top edge and the wider lower edge keep their shape even without hardware shadows.
    private fun raised(top: Int, bottom: Int, light: Int, shadow: Int, radius: Int) =
        LayerDrawable(arrayOf(surface(light, shadow, radius), surface(top, bottom, radius - 1))).apply {
            setLayerInset(1, dp(1), dp(1), dp(1), dp(2))
        }

    private fun actionFace() = raised(0xffb0ccff.toInt(), 0xff7597f5.toInt(), 0xffd6e5ff.toInt(), 0xff3d5ca5.toInt(), 12)
    private fun secondaryFace() = raised(0xff344d74.toInt(), 0xff243652.toInt(), 0xff52698d.toInt(), 0xff081222.toInt(), 12)
    private fun text(value: String, size: Float = 14f, color: Int = ink) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        includeFontPadding = false
    }

    private fun row(stack: Boolean = false) = LinearLayout(context).apply {
        orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun LinearLayout.add(child: View, top: Int = 0, height: Int = -2, weight: Float = 0f) {
        addView(child, LinearLayout.LayoutParams(-1, if (height > 0) dp(height) else height, weight).apply {
            topMargin = dp(top)
        })
    }

    private fun LinearLayout.share(child: View, weight: Float = 1f, gap: Int = 0) {
        if (orientation == LinearLayout.VERTICAL) add(child, gap)
        else addView(child, LinearLayout.LayoutParams(0, -2, weight).apply { marginStart = dp(gap) })
    }

    /** Center the label and glyph together, including when the label changes or wraps. */
    private inner class ActionButton(iconId: Int) : Button(context) {
        private val icon = if (iconId == 0) null else context.getDrawable(iconId)?.mutate()
        private val space = icon?.let { it.intrinsicWidth + dp(7) } ?: 0
        var iconOnly = false
        init {
            val inset = dp(if (narrow) 6 else 9)
            setPadding(inset + space, dp(7), inset, dp(7))
        }

        override fun onDraw(canvas: Canvas) {
            if (!iconOnly) super.onDraw(canvas)
            if (icon == null || layout == null) return
            val left = if (iconOnly) (width - icon.intrinsicWidth) / 2 else
                paddingLeft - space + (0 until layout.lineCount).minOf { layout.getLineLeft(it) }.roundToInt()
            val top = (height - icon.intrinsicHeight) / 2
            icon.setTint(currentTextColor)
            icon.setBounds(left, top, left + icon.intrinsicWidth, top + icon.intrinsicHeight)
            icon.draw(canvas)
        }
    }

    private fun button(label: String, icon: Int = 0, primary: Boolean = false, tab: Boolean = false): Button {
        val disabled = intArrayOf(-android.R.attr.state_enabled)
        val active = if (tab) intArrayOf(android.R.attr.state_selected) else intArrayOf(android.R.attr.state_enabled)
        val faces = StateListDrawable().apply {
            if (tab) addState(intArrayOf(-android.R.attr.state_enabled, android.R.attr.state_selected),
                surface(0xff405986.toInt(), 0xff31486d.toInt(), 12, 0xff5f7db1.toInt()))
            addState(disabled, if (tab) surface(field) else surface(0xff2c405f.toInt(), 0xff21314b.toInt(), 12, edge))
            if (tab || primary) addState(active, actionFace())
            addState(intArrayOf(), if (tab) surface(field) else secondaryFace())
        }
        return ActionButton(icon).apply {
            text = label
            typeface = medium
            isAllCaps = false
            textSize = 14f
            minHeight = dp(48)
            minWidth = 0
            stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(0x38c8dcff), faces, surface(Color.WHITE, radius = 12))
            setTextColor(ColorStateList(arrayOf(disabled, active, intArrayOf()),
                intArrayOf(muted, if (tab || primary) navy else ink, if (tab) muted else ink)))
        }
    }

    val page: ScrollView = object : ScrollView(context) {
        override fun measureChildWithMargins(child: View, widthSpec: Int, widthUsed: Int, heightSpec: Int, heightUsed: Int) {
            val available = MeasureSpec.getSize(heightSpec) - paddingTop - paddingBottom - heightUsed
            if (available > 0) fitChrome(available)
            // ScrollView first measures the natural page, before fillViewport shares any spare
            // space. Reserve the real heights of the controls, including wrapped labels.
            super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed)
            if (available <= 0 || !contentSection.isVisible || !results.isVisible) return
            val room = available - (child.measuredHeight - results.measuredHeight)
            if (results.fitIn(room)) {
                contentSection.forceLayout()
                child.forceLayout()
                super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed)
            }
        }
    }.apply {
        id = R.id.page_scroll
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        clipToPadding = true
        setBackgroundColor(0xff0f1520.toInt())
    }
    val root = row(stack = true).apply {
        id = R.id.main_content
        isFocusableInTouchMode = true
        gravity = Gravity.TOP
        background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(154).toFloat()
            setGradientCenter(.5f, .04f)
            colors = intArrayOf(0xff20355b.toInt(), 0xff0f1520.toInt())
        }
        setPadding(margin, dp(8), margin, dp(11))
        page.addView(this)
    }

    private fun brand(small: Boolean): LinearLayout {
        val header = row().apply { gravity = Gravity.CENTER }
        val size = if (small) 38 else 58
        fun wave(mirror: Boolean) = ImageView(context).apply {
            setImageResource(R.drawable.ic_wave)
            scaleX = if (mirror) -1f else 1f
            scaleType = ImageView.ScaleType.FIT_END
        }
        header.share(wave(false))
        header.addView(ImageView(context).apply {
            setImageResource(R.drawable.logo)
            background = surface(edge, 0xff263650.toInt(), 12)
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }, LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(12), 0, dp(12), 0) })
        header.share(wave(true))
        val wordmark = text("İNDİRX", if (small) 18f else 23f).apply {
            text = SpannableString(text).apply { setSpan(ForegroundColorSpan(0xff8cacff.toInt()), length - 1, length, 0) }
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = .045f
        }
        return row(stack = true).apply {
            add(header, height = size)
            add(wordmark, if (small) 2 else 4)
        }
    }

    private val fullBrand = brand(false)
    private val smallBrand = brand(true)
    private val linkSection: LinearLayout
    private val linkControls = row(stack = true)
    private val linkActions = row(largeText)
    private val preferences: LinearLayout
    private var tightSpacing = false

    private fun fitChrome(available: Int) {
        val active = contentSection.isVisible
        val playlist = active && selectionRow.isVisible
        val hasStatus = active && downloadStatus.isVisible
        // A completed download has a details button above the results.
        val space = available - if (hasStatus && results.isVisible) dp(48 + 6) else 0
        val small = playlist || hasStatus || space < dp(680)
        val short = active && space < dp(730)
        fullBrand.isVisible = !small
        smallBrand.isVisible = small && (!active || space >= dp(600))
        // On the shortest screens reclaim only the margins around the controls.
        val tight = available < dp(524)
        if (tightSpacing != tight) {
            tightSpacing = tight
            val gap = if (tight) 4 else 8
            for (card in listOf(linkSection, contentSection, preferences)) {
                (card.layoutParams as LinearLayout.LayoutParams).topMargin = dp(gap)
                card.setPadding(inset, dp(gap - 1), inset, dp(gap + 1))
            }
        }
        val top = if (fullBrand.isVisible || smallBrand.isVisible) dp(8) else 0
        root.setPadding(margin, top, margin, dp(if (tight) 8 else 11))
        linkSection.getChildAt(0).isVisible = !playlist && !hasStatus && !short
        preferences.getChildAt(0).isVisible = !active || space >= dp(770)
        formatHint.isVisible = space >= dp(if (active) 660 else 540)
        separator.isVisible = formatHint.isVisible
        val lines = if (short) 1 else 2
        if (collectionName.maxLines != lines) collectionName.maxLines = lines
        fitLinkBar(short && !largeText)
    }

    // Retain the same editable field and accessible buttons when the link bar needs one row.
    private fun fitLinkBar(singleRow: Boolean) {
        if ((linkControls.orientation == LinearLayout.HORIZONTAL) == singleRow) return
        linkControls.orientation = if (singleRow) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        link.layoutParams = if (singleRow) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-1, -2)
        linkActions.layoutParams = if (singleRow) LinearLayout.LayoutParams(dp(106), -2).apply { marginStart = dp(8) }
            else LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        for (button in listOf(paste, find)) {
            (button as ActionButton).iconOnly = singleRow
            button.maxLines = if (singleRow) 1 else Int.MAX_VALUE
            button.tooltipText = if (singleRow) button.text else null
            (button.layoutParams as LinearLayout.LayoutParams).weight = if (singleRow || button === paste) 1f else 1.34f
            button.invalidate()
        }
    }

    private fun section(id: Int, icon: Int, title: TextView) = row(stack = true).apply {
        this.id = id
        background = raised(0xff202e46.toInt(), 0xff151e2f.toInt(), 0xff526783.toInt(), 0xff060d19.toInt(), 18)
        elevation = dp(3).toFloat()
        setPadding(inset, dp(7), inset, dp(9))
        addView(row().apply {
            addView(ImageView(context).apply {
                setImageResource(icon)
                scaleType = ImageView.ScaleType.CENTER
                background = surface(0xff2c436a.toInt(), radius = 9, stroke = 0xff435e8e.toInt())
            }, dp(30), dp(30))
            share(title.apply {
                typeface = medium
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, gap = 10)
        }, LinearLayout.LayoutParams(-1, -2).apply { if (id != R.id.found_contents) bottomMargin = dp(6) })
        root.add(this, 8, weight = if (id == R.id.found_contents) 0f else 1f)
    }

    val link = EditText(context).apply {
        id = R.id.link_input
        hint = "Video veya çalma listesi bağlantısı"
        setTextColor(ink)
        setHintTextColor(muted)
        textSize = 14f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        setSingleLine()
        setHorizontallyScrolling(false)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setOnFocusChangeListener { _, editing ->
            setHorizontallyScrolling(editing)
            maxLines = if (editing) 1 else 2
        }
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), surface(field, stroke = accent))
            addState(intArrayOf(), surface(field, stroke = edge))
        }
        minHeight = dp(50)
        setPadding(dp(12), dp(7), dp(12), dp(7))
    }
    val paste = button("Yapıştır", R.drawable.ic_paste).apply { contentDescription = "Panodan yapıştır" }
    val find = button("İçerikleri bul", R.drawable.ic_search, primary = true).apply { id = R.id.content_action }
    val collectionName = text("Bulunan içerikler", 17f).apply { id = R.id.collection_name }
    val contentSection: LinearLayout
    val count = text("", 13f, muted).apply { id = R.id.selection_count }
    val selectAll = button("Tümünü seç").apply { id = R.id.select_all }
    val selectionRow = row().apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        share(selectAll, .86f)
        share(count, gap = 10)
    }
    val results = ResultList(context)
    val status = text("", 16f).apply { id = R.id.download_status_text; typeface = medium }
    val percent = text("", 16f, accent).apply { id = R.id.progress_percent; typeface = medium }
    val detail = text("", 14f, muted).apply {
        id = R.id.download_detail
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        id = R.id.download_progress
        max = 100
        progressTintList = ColorStateList.valueOf(accent)
        progressBackgroundTintList = ColorStateList.valueOf(edge)
        indeterminateTintList = ColorStateList.valueOf(accent)
    }
    val cancel = button("İptal").apply {
        id = R.id.cancel_download
        contentDescription = "İndirmeyi iptal et"
    }
    val history = text("", 13f, muted).apply {
        id = R.id.download_history
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    val allHistory = button("Ayrıntılar")
    val operationInfo = row(stack = true).apply {
        setPadding(0, 0, 0, dp(6))
        add(row().apply { share(status); addView(percent) })
        add(detail, 4)
        add(progress, 4, 12)
        add(history, 4)
    }
    val downloadStatus = row(stack = true).apply {
        id = R.id.download_status
        isVisible = false
        add(operationInfo)
        add(row(largeText).apply {
            share(allHistory)
            share(cancel, gap = 6)
        })
    }

    val videoTab = button("Video", if (largeText) 0 else R.drawable.ic_video, tab = true)
    val audioTab = button("Ses", if (largeText) 0 else R.drawable.ic_audio, tab = true)
    val format = button("").apply { id = R.id.choose_format }
    val formatHint = text("", 13f, muted)
    private val separator = View(context).apply { setBackgroundColor(0xff34445f.toInt()) }
    val folder = button("Kayıt klasörünü seç", R.drawable.ic_folder).apply {
        id = R.id.choose_folder
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val download = button("İndir", R.drawable.ic_download, primary = true).apply {
        id = R.id.start_download
        isEnabled = false
        textSize = 16f
        minHeight = dp(54)
    }

    init {
        root.add(fullBrand, weight = 2f)
        root.add(smallBrand, weight = 2f)
        smallBrand.isVisible = false
        linkSection = section(R.id.link_section, R.drawable.ic_link, text("Bağlantı ekle", 17f)).apply {
            linkActions.apply {
                share(paste)
                share(find, 1.34f, 10)
            }
            linkControls.add(link)
            linkControls.add(linkActions, 6)
            add(linkControls)
        }
        contentSection = section(R.id.found_contents, R.drawable.ic_playlist, collectionName).apply {
            isVisible = false
            add(downloadStatus, 6)
            add(selectionRow, 6)
            add(results, 6)
        }
        preferences = section(R.id.download_preferences, R.drawable.ic_preferences, text("İndirme tercihleri", 17f)).apply {
            val tabs = row().apply {
                background = surface(field, radius = 14, stroke = edge)
                setPadding(dp(3), dp(3), dp(3), dp(3))
                share(videoTab)
                share(audioTab, gap = 3)
            }
            add(row(largeText).apply {
                share(tabs, 2.15f)
                share(format, gap = 10)
            })
            add(formatHint, 4)
            add(separator, 6, 1)
            add(folder, 6)
        }
        root.add(row(stack = true).apply {
            id = R.id.footer_panel
            gravity = Gravity.BOTTOM
            addView(download, LinearLayout.LayoutParams(-1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            add(text("İNDİRX ${BuildConfig.VERSION_NAME}", 11f, muted).apply {
                id = R.id.version_text
                gravity = Gravity.CENTER
                letterSpacing = .045f
            }, 6)
        }, 8, weight = 1f)
    }

    fun showResults(items: List<MediaItem>, playlist: Boolean, selected: Set<Int>, onChange: (Int, Boolean) -> Unit) {
        results.setPadding(0, 0, 0, 0)
        results.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int) = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView as? ResultRow ?: ResultRow(playlist)
                view.bind(items[position], position in selected) { onChange(position, it) }
                return view
            }
        }
    }

    fun refreshSelection() {
        (results.adapter as? BaseAdapter)?.notifyDataSetChanged()
    }

    private inner class ResultRow(playlist: Boolean) : LinearLayout(context) {
        private val duration = text("", 13f, muted)
        private val normal = surface(field, radius = 10, stroke = 0xff2a3c57.toInt())
        private val highlighted = surface(0xff2a4065.toInt(), 0xff223553.toInt(), 10, 0xff5173a9.toInt())
        private val label = if (playlist) CheckBox(context).apply {
            buttonTintList = ColorStateList.valueOf(accent)
            minHeight = results.rowHeight
            textSize = 15f
            isSingleLine = false
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setTextColor(ink)
            setPadding(dp(6), dp(8), dp(6), dp(8))
        } else text("").apply { setPadding(0, dp(9), dp(6), dp(9)) }
        private var title = ""
        private var stacked: CharSequence = ""

        init {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = results.rowHeight
            setPadding(dp(7), 0, dp(11), 0)
            if (playlist) {
                setOnClickListener { label.performClick() }
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            } else {
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_video)
                    setColorFilter(accent)
                }, dp(28), dp(20))
            }
            share(label, gap = if (playlist) 0 else 6)
            addView(duration)
        }

        private fun highlight(checked: Boolean) {
            background = if (checked) highlighted else normal
        }

        fun bind(item: MediaItem, selected: Boolean, onChange: (Boolean) -> Unit) {
            val time = item.duration.takeUnless { it == "Video / ses" }.orEmpty()
            if (title != item.title || duration.text != time) {
                title = item.title
                label.text = title
                duration.text = time
                duration.isVisible = time.isNotBlank()
                stacked = if (label is CheckBox && duration.isVisible) SpannableString("$title\n$time").apply {
                    setSpan(ForegroundColorSpan(muted), title.length + 1, length, 0)
                    setSpan(RelativeSizeSpan(.86f), title.length + 1, length, 0)
                } else title
            }
            highlight(selected)
            if (label is CheckBox) {
                label.setOnCheckedChangeListener(null)
                label.isChecked = selected
                label.jumpDrawablesToCurrentState()
                label.setOnCheckedChangeListener { _, checked -> highlight(checked); onChange(checked) }
            }
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            // Measure before ListView decides how many rows fit, including a recycled long title.
            if (label is CheckBox && duration.text.isNotBlank()) {
                val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight -
                    label.compoundPaddingLeft - label.compoundPaddingRight - duration.paint.measureText(duration.text.toString())
                val stack = label.paint.measureText(title) > available || '\n' in title
                if (stack == duration.isVisible) {
                    duration.isVisible = !stack
                    label.text = if (stack) stacked else title
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}
