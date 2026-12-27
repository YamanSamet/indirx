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

    private fun LinearLayout.add(child: View, top: Int = 0, height: Int = -2) {
        addView(child, LinearLayout.LayoutParams(-1, if (height > 0) dp(height) else height).apply { topMargin = dp(top) })
    }

    private fun LinearLayout.share(child: View, weight: Float = 1f, gap: Int = 0) {
        if (orientation == LinearLayout.VERTICAL) add(child, gap)
        else addView(child, LinearLayout.LayoutParams(0, -2, weight).apply { marginStart = dp(gap) })
    }

    /** Center the label and glyph together, including when the label changes or wraps. */
    private inner class ActionButton(iconId: Int) : Button(context) {
        private val icon = if (iconId == 0) null else context.getDrawable(iconId)?.mutate()
        private val space = icon?.let { it.intrinsicWidth + dp(7) } ?: 0
        init {
            val inset = dp(if (narrow) 6 else 9)
            setPadding(inset + space, dp(7), inset, dp(7))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (icon == null || layout == null) return
            val left = paddingLeft - space + (0 until layout.lineCount).minOf { layout.getLineLeft(it) }.roundToInt()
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

    val page = ScrollView(context).apply {
        id = R.id.page_scroll
        isFillViewport = true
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
        setPadding(margin, dp(14), margin, dp(20))
        page.addView(this)
    }

    private fun brand() {
        val header = row().apply { gravity = Gravity.CENTER }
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
        }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { setMargins(dp(12), 0, dp(12), 0) })
        header.share(wave(true))
        root.add(header)
        root.add(text("İNDİRX", 23f).apply {
            text = SpannableString(text).apply { setSpan(ForegroundColorSpan(0xff8cacff.toInt()), length - 1, length, 0) }
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = .045f
        }, 4)
    }

    private fun section(id: Int, icon: Int, title: TextView, note: String? = null) = row(stack = true).apply {
        this.id = id
        background = raised(0xff202e46.toInt(), 0xff151e2f.toInt(), 0xff526783.toInt(), 0xff060d19.toInt(), 18)
        elevation = dp(3).toFloat()
        setPadding(inset, dp(13), inset, dp(15))
        add(row().apply {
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
            if (note != null && !largeText) addView(text(note, 12f, muted))
        })
        root.add(this, 12)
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
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }
    val paste = button("Yapıştır", R.drawable.ic_paste).apply { contentDescription = "Panodan yapıştır" }
    val find = button("İçerikleri bul", R.drawable.ic_search, primary = true).apply { id = R.id.content_action }
    val collectionName = text("Bulunan içerikler", 17f).apply { id = R.id.collection_name }
    val contentSection: LinearLayout
    val count = text("", 13f, muted)
    val selectAll = button("Tümünü seç").apply { id = R.id.select_all }
    val selectionRow = row(largeText).apply {
        share(count)
        share(selectAll, .86f, 8)
    }
    val results = row(stack = true).apply { id = R.id.found_results }
    private val visibleChecks = mutableListOf<CheckBox>()
    fun resetPage() {
        visibleChecks.clear()
        results.removeAllViews()
    }

    fun checkPage(checked: Boolean) {
        visibleChecks.forEach { it.isChecked = checked }
    }
    val previous = button("Önceki").apply { id = R.id.page_previous }
    val next = button("Sonraki").apply { id = R.id.page_next }
    val pageNumber = text("", 13f, muted).apply { id = R.id.page_indicator; gravity = Gravity.CENTER }
    val pager = row().apply {
        share(previous)
        share(pageNumber)
        share(next)
    }
    val status = text("", 16f).apply { id = R.id.download_status_text; typeface = medium }
    val percent = text("", 16f, accent).apply { id = R.id.progress_percent; typeface = medium }
    val detail = text("", 14f, muted).apply { id = R.id.download_detail }
    val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        id = R.id.download_progress
        max = 100
        progressTintList = ColorStateList.valueOf(accent)
        progressBackgroundTintList = ColorStateList.valueOf(edge)
        indeterminateTintList = ColorStateList.valueOf(accent)
    }
    val cancel = button("İndirmeyi iptal et").apply { id = R.id.cancel_download }
    val history = text("", 13f, muted).apply {
        id = R.id.download_history
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
    }
    val allHistory = button("İndirme ayrıntılarını göster")
    val downloadStatus = row(stack = true).apply {
        id = R.id.download_status
        isVisible = false
        add(row().apply { share(status); addView(percent) })
        add(detail, 6)
        add(progress, 8, 12)
        add(cancel, 8)
        add(history, 8)
        add(allHistory, 6)
    }

    val videoTab = button("Video", if (largeText) 0 else R.drawable.ic_video, tab = true)
    val audioTab = button("Ses", if (largeText) 0 else R.drawable.ic_audio, tab = true)
    val format = button("").apply { id = R.id.choose_format }
    val formatHint = text("", 13f, muted)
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
        brand()
        section(R.id.link_section, R.drawable.ic_link, text("Bağlantı ekle", 17f), "YouTube · Instagram").apply {
            add(link, 10)
            add(row(largeText).apply {
                share(paste)
                share(find, 1.34f, 10)
            }, 10)
        }
        contentSection = section(R.id.found_contents, R.drawable.ic_playlist, collectionName).apply {
            isVisible = false
            collectionName.maxLines = Int.MAX_VALUE
            add(downloadStatus, 12)
            add(selectionRow, 6)
            add(results, 3)
            add(pager, 10)
        }
        section(R.id.download_preferences, R.drawable.ic_preferences, text("İndirme tercihleri", 17f)).apply {
            val tabs = row().apply {
                background = surface(field, radius = 14, stroke = edge)
                setPadding(dp(3), dp(3), dp(3), dp(3))
                share(videoTab)
                share(audioTab, gap = 3)
            }
            add(row(largeText).apply {
                share(tabs, 2.15f)
                share(format, gap = 10)
            }, 10)
            add(formatHint, 8)
            add(View(context).apply { setBackgroundColor(0xff34445f.toInt()) }, 12, 1)
            add(folder, 12)
        }
        root.add(row(stack = true).apply {
            id = R.id.footer_panel
            addView(download, LinearLayout.LayoutParams(-1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            add(text("İNDİRX ${BuildConfig.VERSION_NAME}", 11f, muted).apply {
                id = R.id.version_text
                gravity = Gravity.CENTER
                letterSpacing = .045f
            }, 12)
        }, 14)
    }

    fun addResult(item: MediaItem, selected: Boolean, onChange: ((Boolean) -> Unit)? = null) {
        val duration = item.duration.takeUnless { it.isBlank() || it == "Video / ses" }
        // Wrap long titles at the actual available width, retaining the full text at any font scale.
        val durationLabel = duration?.let { text(it, 13f, muted) }
        val card = row().apply {
            minimumHeight = dp(52)
            setPadding(dp(7), 0, dp(11), 0)
        }
        fun highlight(checked: Boolean) {
            card.background = if (checked) surface(0xff2a4065.toInt(), 0xff223553.toInt(), 10, 0xff5173a9.toInt())
                else surface(field, radius = 10, stroke = 0xff2a3c57.toInt())
        }
        highlight(selected)
        if (onChange != null) {
            val check = CheckBox(context).apply {
                isChecked = selected
                buttonTintList = ColorStateList.valueOf(accent)
                minHeight = dp(52)
                textSize = 15f
                isSingleLine = false
                maxLines = Int.MAX_VALUE
                ellipsize = null
                text = item.title
                setTextColor(ink)
                setPadding(dp(6), dp(9), dp(6), dp(9))
                setOnCheckedChangeListener { _, checked -> highlight(checked); onChange(checked) }
            }
            if (duration != null && durationLabel != null) {
                card.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
                    if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
                    val available = view.width - view.paddingLeft - view.paddingRight -
                        check.compoundPaddingLeft - check.compoundPaddingRight - durationLabel.paint.measureText(duration)
                    val stack = check.paint.measureText(item.title) > available || '\n' in item.title
                    if (stack == durationLabel.isVisible) {
                        durationLabel.isVisible = !stack
                        check.text = if (stack) SpannableString("${item.title}\n$duration").apply {
                            setSpan(ForegroundColorSpan(muted), item.title.length + 1, length, 0)
                            setSpan(RelativeSizeSpan(.86f), item.title.length + 1, length, 0)
                        } else item.title
                    }
                }
            }
            visibleChecks.add(check)
            card.share(check)
            card.setOnClickListener { check.performClick() }
            card.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            card.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_video)
                setColorFilter(accent)
            }, dp(28), dp(20))
            card.share(text(item.title).apply { setPadding(0, dp(9), dp(6), dp(9)) }, gap = 6)
        }
        if (durationLabel != null) card.addView(durationLabel)
        results.add(card, 6)
    }
}
