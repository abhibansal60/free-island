package dev.abhibansal.freeisland

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import kotlin.math.min

/** The black pill. Draws whatever [IslandState] it is given and animates between sizes. */
@SuppressLint("ViewConstructor")
class IslandView(context: Context, private val send: (UserIntent) -> Unit) : FrameLayout(context) {
    private val w = Widgets(context)
    private fun px(v: Number) = w.px(v)

    private val bg = GradientDrawable()
    private val compact = FrameLayout(context)
    private val expanded = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val card = ScrollView(context).apply { isFillViewport = false; addView(expanded) }
    private val led = View(context)
    private var anim: ValueAnimator? = null
    private val decoration = IslandDecoration(this) { render(state) }
    var cameraOffset: Int
        get() = decoration.cameraOffset
        set(value) { decoration.cameraOffset = value }
    private var nextAction = -1
    private var collapseAction = -1
    private var shortcutsAction = -1
    private var state = IslandState(Mode.HIDDEN, null)
    private var prefs = Prefs(context)
    private var replyingKey: String? = null
    private var replyRow: LinearLayout? = null
    private var replyInput: EditText? = null
    private var failure: TextView? = null
    private val mediaControls = MediaControls(context, send, ::buzz)
    private val flashSlider = FlashSlider(context, send)
    /** Width of the camera hole plus margin, in px. */
    var cameraGap = 0
    /** Width the pill is animating to, so the window can keep it on screen. */
    var targetWidth = 0
        private set
    /** How far right of the camera the pill's centre sits, when it keeps clear of a system chip. */
    var shiftX = 0
        private set

    init {
        background = bg
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, bg.cornerRadius)
            }
        }
        addView(compact, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        expanded.addView(content)
        led.background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        // Touch goes through the gesture detector; these are what TalkBack and switch access use instead.
        setOnClickListener { send(UserIntent.Tap) }
        // Read when TalkBack focuses the island, so a running timer is spoken as it is now.
        ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val live = state.live
                info.contentDescription = if (state.locked && live?.lockscreen == Lockscreen.REDACT) live.title
                    else live?.spoken(System.currentTimeMillis()) ?: context.getString(R.string.app_name)
            }
        })
    }

    // region gestures
    private val gestures = IslandGestures(this, card, { state.mode }, { sliderGesture || mediaControls.seeking || flashSlider.dragging }, ::buzz, send)

    /** A finger started on a slider. A redraw can remove the slider mid-drag; the rest of that touch still is not a swipe. */
    private var sliderGesture = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) sliderGesture = false
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev).also { if (mediaControls.seeking || flashSlider.dragging) sliderGesture = true }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true

    private fun buzz() {
        if (prefs.haptics) performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }
    // endregion

    fun render(next: IslandState) {
        prefs = Prefs(context)
        val motion = !next.locked && decorativeMotionAllowed(context)
        val canTrace = motion && prefs.border == "trace" && next.mode == Mode.COMPACT && isAttachedToWindow
        val startTrace = decoration.update(next, prefs.border, accentOf(next.live, next.locked), canTrace, motion)
        updateAccessibility(next)
        if (!motion) {
            anim?.cancel()
            compact.animate().cancel(); card.animate().cancel()
            compact.alpha = 1f; card.alpha = 1f
        }
        // Refresh the card and actions while keeping the same reply editor attached.
        val replyAction = next.live?.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
        if (next.locked || next.mode != Mode.EXPANDED || next.live?.key != replyingKey || replyAction == null) {
            replyRow?.let(expanded::removeView)
            replyingKey = null; replyRow = null; replyInput = null
        } else {
            replyInput?.hint = replyAction.remoteInputs?.firstOrNull()?.label ?: "Reply"
        }
        failure?.let(expanded::removeView)
        failure = null
        val prev = state
        state = next
        mediaControls.clear(); flashSlider.clear()
        val accent = accentOf(next.live)
        bg.setColor(prefs.bg)

        val h = px(prefs.height)
        val gap = maxOf(cameraGap, px(prefs.gap))
        val screenW = resources.displayMetrics.widthPixels
        shiftX = 0
        compact.removeAllViews()
        content.removeAllViews()
        compact.visibility = GONE
        card.visibility = if (next.mode == Mode.EXPANDED) VISIBLE else GONE

        val (w, ht, radius) = when (next.mode) {
            Mode.HIDDEN -> Triple(gap, h, h / 2f)
            Mode.IDLE -> {
                compact.visibility = VISIBLE
                next.unreadColor?.let { c ->
                    (led.background as GradientDrawable).setColor(c)
                    compact.addView(led, LayoutParams(px(8), px(8), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = h / 3 })
                }
                Triple(gap + h * 2 / 3 * 2, h, h / 2f)
            }
            Mode.COMPACT -> {
                compact.visibility = VISIBLE
                val live = next.live!!
                // Android shows a chip left of the camera, so grow to the right only.
                val extra = w.compact(compact, live, h, accent, prefs, showIcon = !live.promoted, redacted = next.locked && live.lockscreen == Lockscreen.REDACT)
                if (next.chip) {
                    shiftX = (px(prefs.side) + extra - h / 2) / 2
                    Triple(gap + h / 2 + px(prefs.side) + extra, h, h / 2f)
                } else Triple(gap + px(prefs.side) * 2, h, h / 2f)
            }
            Mode.EXPANDED -> {
                card.visibility = VISIBLE
                val ew = screenW * prefs.maxWidth / 100
                buildExpanded(next, accent)
                card.measure(
                    MeasureSpec.makeMeasureSpec(ew, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels * 2 / 3, MeasureSpec.AT_MOST),
                )
                Triple(ew, maxOf(card.measuredHeight, h * 2), px(prefs.cardRadius).toFloat())
            }
        }
        visibility = if (next.mode == Mode.HIDDEN) INVISIBLE else VISIBLE
        targetWidth = w
        animateTo(w, ht, radius, prev.mode != next.mode)
        if (next.mode == Mode.COMPACT || next.mode == Mode.EXPANDED) {
            val content = if (next.mode == Mode.COMPACT) compact else card
            if (motion && (prev.mode != next.mode || prev.live?.key != next.live?.key)) {
                content.alpha = 0f
                content.animate().alpha(1f).setStartDelay(90).setDuration(180).start()
            }
        }
        if (prev.mode != next.mode || prev.live?.key != next.live?.key) card.scrollTo(0, 0)
        if (startTrace) decoration.start()
    }

    private fun updateAccessibility(next: IslandState) {
        listOf(nextAction, collapseAction, shortcutsAction).filter { it != -1 }.forEach { ViewCompat.removeAccessibilityAction(this, it) }
        nextAction = -1; collapseAction = -1; shortcutsAction = -1
        if (next.count > 1) nextAction = ViewCompat.addAccessibilityAction(this, "Next Live") { _, _ -> send(UserIntent.Swipe(-1, 0)); true }
        if (next.mode == Mode.EXPANDED) collapseAction = ViewCompat.addAccessibilityAction(this, "Collapse") { _, _ -> send(UserIntent.Swipe(0, -1)); true }
        if (!next.locked && next.mode != Mode.HIDDEN) shortcutsAction = ViewCompat.addAccessibilityAction(this, context.getString(R.string.shortcuts)) { _, _ -> send(UserIntent.Quick("shortcuts")); true }
    }

    fun cancelDecoration() = decoration.cancel()

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        decoration.draw(canvas, bg.cornerRadius)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        decoration.attached()
    }

    private fun animateTo(w: Int, h: Int, radius: Float, bounce: Boolean) {
        anim?.cancel()
        if (state.locked || !decorativeMotionAllowed(context)) { setSize(w, h, radius); return }
        val lp = layoutParams
        val w0 = if (lp.width > 1) lp.width else w
        val h0 = if (lp.height > 1) lp.height else h
        val r0 = bg.cornerRadius.takeIf { it > 0 } ?: radius
        if (w0 == w && h0 == h) { setSize(w, h, radius); return }
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (bounce) 420 else 260
            // Springy ease that overshoots a little, like the iPhone island; "smooth" settles without overshoot.
            interpolator = if (prefs.smoothMorph) PathInterpolator(0.2f, 0f, 0f, 1f) else PathInterpolator(0.34f, 1.36f, 0.64f, 1f)
            addUpdateListener {
                val f = it.animatedValue as Float
                setSize(
                    (w0 + (w - w0) * f).toInt().coerceAtLeast(1),
                    (h0 + (h - h0) * f).toInt().coerceAtLeast(1),
                    r0 + (radius - r0) * f.coerceIn(0f, 1f),
                )
            }
            start()
        }
    }

    private fun setSize(w: Int, h: Int, radius: Float) {
        bg.cornerRadius = min(radius, h / 2f)
        val lp = layoutParams
        lp.width = w; lp.height = h
        layoutParams = lp
        invalidateOutline()
    }

    private fun accentOf(live: Live?, locked: Boolean = state.locked) = accentColor(live, locked, prefs.accentArt, prefs.bg)

    // region expanded
    private fun buildExpanded(s: IslandState, accent: Int) {
        val pad = px(Widgets.CARD_PADDING_DP)
        expanded.setPadding(pad, pad, pad, pad)
        val live = s.live
        val redacted = s.locked && live?.lockscreen == Lockscreen.REDACT
        if (live == null) { content.addView(w.shortcuts(s) { buzz(); send(it) }); return }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { send(UserIntent.Open(live)) }
        }
        val art = live.art?.toDrawable(resources) ?: w.iconFor(live)
        val img = w.roundImage(art, px(48), px(12))
        if (live.glyph) img.imageTintList = ColorStateList.valueOf(accent)
        header.addView(img, LinearLayout.LayoutParams(px(48), px(48)))
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), 0, px(8), 0) }
        texts.addView(w.label(live.title, Color.WHITE, 15f).apply {
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = false; maxLines = 2
        })
        live.text?.takeIf { it.isNotBlank() }?.let {
            texts.addView(w.label(it, 0xFFB8B8BD.toInt(), 13f).apply { maxLines = prefs.maxLines; isSingleLine = false })
        }
        header.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        when {
            !redacted && live.kind == Kind.MEDIA && prefs.visualizer ->
                header.addView(Equalizer(context).apply { color = accent; playing = live.playing }, LinearLayout.LayoutParams(px(24), px(22)))
            live.chronoBase > 0 -> header.addView(w.chrono(live, accent, 18f))
            live.badge != null && live.kind != Kind.NAV -> header.addView(w.label(live.badge, accent, 16f))
        }
        content.addView(header)
        if (live.key == "flash" && live.pkg == context.packageName && s.flashMax > 1) flashSlider.build(content, s.flashLevel, s.flashMax, accent)

        if (!redacted && live.kind == Kind.MEDIA) mediaControls.build(content, live, accent, s.locked)
        if (!redacted && (live.kind == Kind.PROGRESS || live.kind == Kind.LIVE && live.progressMax > 0)) {
            content.addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = live.indeterminate || live.progressMax <= 0
                max = live.progressMax.coerceAtLeast(1); progress = live.progress
                progressTintList = ColorStateList.valueOf(accent)
                indeterminateTintList = ColorStateList.valueOf(accent)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(16)).apply { topMargin = px(12) })
        }
        if (live.actions.isNotEmpty() || live.kind == Kind.NOTIF && live.sbnKey != null) buildActions(live, accent)
        if (s.count > 1) content.addView(w.dots(s.count, s.index))
    }

    private fun buildActions(live: Live, accent: Int) {
        val chips = mutableListOf<View>()
        val replyAction = live.actions.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
        val clear = live.kind == Kind.NOTIF && live.sbnKey != null
        live.actions.take(if (clear) 2 else 3).forEach { a ->
            // Call apps colour Answer green and Decline / Hang up red with a text span; paint the chip
            // in that colour and the label plain white, so it stays readable.
            val color = (a.title as? Spanned)?.let { t -> t.getSpans(0, t.length, ForegroundColorSpan::class.java).firstOrNull()?.foregroundColor }
                ?: 0x33FFFFFF
            val chip = w.chip(a.title?.toString().orEmpty(), color) {
                buzz()
                if (a === replyAction) showReply(live, a, accent) else send(UserIntent.Action(live, a))
            }
            chips.add(chip)
        }
        if (clear) {
            chips.add(w.chip("Clear", 0x33FFFFFF) { buzz(); send(UserIntent.Dismiss(live)) })
        }
        w.chipRows(chips, content)
    }

    private fun showReply(live: Live, action: Notification.Action, accent: Int) {
        if (replyingKey == live.key) return
        replyingKey = live.key
        val (row, input) = w.replyRow(action.remoteInputs?.firstOrNull()?.label ?: "Reply", accent) { text ->
            val current = state.live?.takeIf { it.key == replyingKey } ?: return@replyRow
            val currentAction = current.actions.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return@replyRow
            send(UserIntent.Reply(current, currentAction, text))
        }
        replyRow = row; replyInput = input
        expanded.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(12) })
        fitCard()
        input.requestFocus()
        // The window turns focusable asynchronously; Android ignores showSoftInput until it has focus.
        val showIme = { context.getSystemService(InputMethodManager::class.java).showSoftInput(input, 0) }
        if (input.hasWindowFocus()) showIme() else input.viewTreeObserver.addOnWindowFocusChangeListener(
            object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    input.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    input.post { showIme() }
                }
            },
        )
    }

    /**
     * The last action didn't go through. An open card says so under its buttons and keeps any typed reply; the line
     * goes when the card is next rebuilt. Without a card (long-press to open a capsule) there is only TalkBack and a
     * buzz, if haptics are on.
     */
    fun failed(text: CharSequence) {
        if (prefs.haptics) performHapticFeedback(HapticFeedbackConstants.REJECT)
        if (state.mode != Mode.EXPANDED) {
            @Suppress("DEPRECATION") announceForAccessibility(text)
            return
        }
        failure?.let(expanded::removeView)
        val line = w.label("", ORANGE, 13f).apply {
            isSingleLine = false; maxLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        failure = line
        expanded.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(10) })
        // Set after attaching, so the live region announces it.
        line.text = text
        fitCard()
    }

    private fun fitCard() {
        card.measure(MeasureSpec.makeMeasureSpec(layoutParams.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels * 2 / 3, MeasureSpec.AT_MOST))
        animateTo(layoutParams.width, card.measuredHeight, px(prefs.cardRadius).toFloat(), false)
    }

    // endregion

    // region helpers
    override fun onDetachedFromWindow() {
        mediaControls.clear(); flashSlider.clear(); anim?.cancel(); decoration.detached()
        super.onDetachedFromWindow()
    }

    // endregion

    companion object {
        const val GREEN = 0xFF34C759.toInt()
        const val RED = 0xFFFF3B30.toInt()
        const val ORANGE = 0xFFFF9F0A.toInt()
    }
}
