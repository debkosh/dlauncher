package app.dlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Customising one scene (docs/ux/wallpapers.md, "Customise"): his home screen on the scene at
 * the top, the whole picture under it with the window home shows, and the scene's choices below.
 * The sheet is built from what the scene declares: colours and light or dark for every scene,
 * the time of day for scenes with a sun or moon, then the scene's own options; dim and blur
 * for all. Drag the picture to move where home sits; pinch to zoom. Set saves and, if our
 * scenes aren't the wallpaper yet, hands over to Android's own confirmation.
 */
class CustomiseActivity : Activity() {
    private lateinit var l: Launcher
    private lateinit var p: Palette
    private lateinit var k: Kit
    private lateinit var file: SceneFile
    private lateinit var look: Look
    private lateinit var preview: Preview
    private lateinit var strip: Strip
    private val chips = arrayOfNulls<View>(5)
    /** The colour slot he is choosing a colour for, while the swatches are open. */
    private var editing: Int? = null
    private val tiles = ArrayList<View>()
    private val swatchViews = ArrayList<Pair<View, String>>()
    private val seeds = Array(6) { "" }
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var drawing = false
    private var again = false
    private val refresh = ArrayList<() -> Unit>()
    private val sw get() = resources.displayMetrics.widthPixels
    private val sh get() = resources.displayMetrics.heightPixels

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        l = application as Launcher
        p = Palette.of(this)
        k = Kit(this, p)
        val saved = SceneWallpaper.current(l)
        val id = intent.getStringExtra(SCENE) ?: saved?.scene ?: SceneLibrary.all(this).first().id
        file = SceneLibrary.get(this, id) ?: SceneLibrary.all(this).first()
        look = savedInstanceState?.getString("look")?.let { Look.parse(it) }
            ?: SceneWallpaper.remembered(l, file.id)
            ?: Look.of(file)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or (if (p.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(p.bg))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION") v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
        initSeeds()
        root.addView(bar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(56)))
        preview = Preview(this)
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (sh * 0.36f).toInt()))
        strip = Strip(this)
        root.addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(64)).apply { topMargin = k.px(8) })
        // once the sheet scrolls, a line marks where it goes under the preview, so a half-hidden row never looks covered
        val edge = View(this).apply { setBackgroundColor(p.variant); alpha = 0.35f; visibility = View.INVISIBLE }
        root.addView(edge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(1)).apply { topMargin = k.px(8) })
        root.addView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setOnScrollChangeListener { _, _, y, _, _ -> edge.visibility = if (y > 0) View.VISIBLE else View.INVISIBLE }
            addView(sheet())
        },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(k.filledButton("Set wallpaper") { set() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(48)).apply {
            setMargins(k.px(16), k.px(8), k.px(16), k.px(12))
        })
        changed()
    }

    private fun initSeeds() {
        seeds[0] = look.seed
        fill(1)
    }

    /**
     * New palettes from `from` on that don't repeat: each one's main colour (the scene's first)
     * at least 30° round the wheel from every other shown, so six tiles are six different looks.
     */
    private fun fill(from: Int) {
        fun hue(seed: String) = look.copy(seed = seed, colours = emptyMap()).palette(false).second[file.colours.firstOrNull()?.slot ?: 0].hue
        val taken = (0 until from).map { hue(seeds[it]) }.toMutableList()
        for (i in from until seeds.size) {
            var best = newSeed()
            var gap = -1.0
            for (t in 0 until 200) {
                val s = newSeed()
                val h = hue(s)
                val d = taken.minOfOrNull { val a = Math.abs(Gulal.wrap(h - it)); minOf(a, 360 - a) } ?: 360.0
                if (d > gap) { gap = d; best = s }
                if (d >= 30) break
            }
            seeds[i] = best
            taken += hue(best)
        }
    }

    override fun onPause() {
        super.onPause()
        // he never loses changes: the scene keeps them, though only Set makes them the wallpaper
        SceneWallpaper.remember(l, look)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("look", look.toJson())
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun newSeed() = "%08x".format(java.util.Random().nextInt())

    private fun bar() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(k.px(4), 0, k.px(16), 0)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_back); imageTintList = android.content.res.ColorStateList.valueOf(p.onSurface)
            scaleType = ImageView.ScaleType.CENTER; background = k.ripple(24f); contentDescription = "Back"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(k.px(48), k.px(48)))
        addView(k.text(file.name, 22f, p.onSurface).apply { setPadding(k.px(8), 0, 0, 0) })
    }

    // The sheet

    private fun sheet(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, k.px(8), 0, k.px(8)) }
        col.addView(k.header("Colours"))
        // the colours the scene uses, by name: tap one to change it
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(k.px(48), 0, k.px(8), 0)
            for (c in file.colours) {
                val chip = View(context).apply { contentDescription = c.label }
                chip.setOnClickListener { editing = if (editing == c.slot) null else c.slot; changed() }
                chips[c.slot] = chip
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    addView(chip, LinearLayout.LayoutParams(k.px(44), k.px(44)))
                    addView(k.text(c.label, 12f, p.variant).apply { gravity = Gravity.CENTER; setPadding(0, k.px(4), 0, 0) })
                }, LinearLayout.LayoutParams(k.px(76), ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        })
        col.addView(swatches())
        val sceneColours = k.textButton("${file.name} colours") { editing = null; update(look.copy(colours = Look.of(file, look.seed).colours)) }
        refresh += { sceneColours.visibility = if (look.colours != Look.of(file, look.seed).colours) View.VISIBLE else View.GONE }
        col.addView(k.text("Or try a ready-made palette:", 13f, p.variant).apply { setPadding(k.px(56), k.px(16), k.px(16), k.px(8)) })
        col.addView(LinearLayout(this).apply {
            setPadding(k.px(56), 0, k.px(16), k.px(12))
            // a palette replaces all the colours; he changes any of them after
            addView(Segmented(k, listOf(false, true), look.radiant, widthDp = 96, label = { if (it) "Radiant" else "Calm" }) {
                editing = null; look = look.copy(radiant = it, colours = emptyMap()); fill(1); changed()
            })
        })
        // six palettes to tap, each a seed (its shapes too); Shuffle brings six more and takes the first
        repeat(2) { r ->
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(k.px(56), 0, k.px(16), k.px(8))
                repeat(3) { c ->
                    val t = Tile(context, r * 3 + c)
                    tiles += t
                    addView(t, LinearLayout.LayoutParams(0, k.px(44), 1f).apply { if (c < 2) marginEnd = k.px(8) })
                }
            })
        }
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(k.px(44), 0, k.px(8), 0)
            addView(k.textButton("Shuffle for more") {
                fill(0)
                editing = null; update(look.copy(seed = seeds[0], colours = emptyMap()))
            })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(sceneColours)
        })
        col.addView(k.header("Light or dark"))
        col.addView(LinearLayout(this).apply {
            setPadding(k.px(56), 0, k.px(16), k.px(8))
            addView(Segmented(k, listOf("auto", "light", "dark", "daynight"), look.scheme, widthDp = 64,
                label = { when (it) { "auto" -> "Auto"; "light" -> "Light"; "dark" -> "Dark"; else -> "By the sun" } }) { update(look.copy(scheme = it)) })
        })
        col.addView(k.text("Auto follows the phone's dark theme; By the sun is light while the sun is up.", 13f, p.variant).apply { setPadding(k.px(56), 0, k.px(16), k.px(8)) })
        // how bright each is, so a scene too bright by day turns down without darkening its night
        fun level(title: String, get: () -> Double, set: (Double) -> Unit) =
            slider(title, { (get() - 0.6) / 0.6 }, { "${(get() * 100).roundToInt()} %" }) { set(0.6 + (it * 12).roundToInt() * 0.05) }
        val light = level("Brightness in light", { look.lightLevel }) { update(look.copy(lightLevel = it)) }
        val darkLevel = level("Brightness in dark", { look.darkLevel }) { update(look.copy(darkLevel = it)) }
        col.addView(light); col.addView(darkLevel)
        refresh += {
            light.visibility = if (look.scheme == "dark") View.GONE else View.VISIBLE
            darkLevel.visibility = if (look.scheme == "light") View.GONE else View.VISIBLE
        }
        sunAndMoon(col)
        // the rest waits under More, closed, so the first view stays short
        val more = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val chevron = k.glyph(R.drawable.ic_chevron, p.variant).apply { rotation = 90f }
        val what = listOfNotNull("${file.name} options".takeIf { file.options.isNotEmpty() }, "dim and blur")
        // the summary says what is inside only while it is closed
        lateinit var moreRow: Row
        moreRow = k.row(null, "More", { if (more.visibility == View.VISIBLE) null else what.joinToString(", ") }, chevron) {
            val open = more.visibility != View.VISIBLE
            more.visibility = if (open) View.VISIBLE else View.GONE
            moreRow.update()
            chevron.animate().rotation(if (open) 270f else 90f).setDuration(200).start()
        }
        col.addView(moreRow)
        col.addView(more)
        moreSheet(more)
        col.addView(k.text("Drag the picture to choose where home sits; pinch to zoom.", 13f, p.variant).apply { setPadding(k.px(56), k.px(12), k.px(16), 0) })
        return col
    }

    /**
     * The colours to choose from for the slot he is changing: gulal's hues round the wheel, muted
     * and clear, and Reset to the scene's own.
     */
    private fun swatches(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(k.px(56), k.px(12), k.px(16), 0); visibility = View.GONE }
        // muted and clear: past about 0.12 the shades cap chroma, so stronger rows would look the same
        for (strength in listOf(0.04, 0.12)) {
            box.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                for (h in 0 until 12) {
                    val hex = Gulal.hexOf(Gulal.oklch(0.64, strength, h * 30.0 + 15))
                    addView(View(context).apply {
                        contentDescription = "Colour $hex"
                        setOnClickListener { editing?.let { s -> update(look.copy(colours = look.colours + (s to hex))) } }
                        swatchViews += this to hex
                    }, LinearLayout.LayoutParams(0, k.px(30), 1f).apply { setMargins(k.px(2), k.px(2), k.px(2), k.px(2)) })
                }
            })
        }
        fun designed(s: Int) = file.colours.first { it.slot == s }.value
        val own = k.textButton("Reset") { editing?.let { s -> update(look.copy(colours = look.colours + (s to designed(s)))) } }
        box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(k.text("", 13f, p.variant).also { t -> refresh += { t.text = editing?.let { s -> "Choose a colour for ${file.colours.first { it.slot == s }.label.lowercase()}" } ?: "" } },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(own)
        })
        refresh += {
            box.visibility = if (editing != null) View.VISIBLE else View.GONE
            own.visibility = editing?.let { s -> if (look.colours[s] != designed(s)) View.VISIBLE else View.INVISIBLE } ?: View.GONE
        }
        return box
    }

    private fun sunAndMoon(col: LinearLayout) {
        if (file.usesTime) {
            col.addView(k.header("Sun and moon"))
            val hour = slider("Time of day", { (look.hour ?: 12.0) / 24 }, { look.hour?.let { "%d:%02d".format(it.toInt(), ((it % 1) * 60).toInt()) } ?: "" }) {
                update(look.copy(hour = (it * 24 * 4).roundToInt() / 4.0))
            }
            // the date sets the moon's phase and how high the sun climbs
            val date = slider("Date", { ((look.day ?: today()) - 1) / 364.0 }, { dayName(look.day ?: today()) }) {
                update(look.copy(day = 1 + (it * 364).roundToInt()))
            }
            col.addView(k.row(null, "Follows the time", { "The sun and moon are where they are now, the moon in its phase" },
                k.switch(look.hour == null) { on -> update(if (on) look.copy(hour = null, day = null) else look.copy(hour = 18.0, day = today())) }))
            col.addView(hour)
            col.addView(date)
            refresh += { val v = if (look.hour == null) View.GONE else View.VISIBLE; hour.visibility = v; date.visibility = v }
        }
    }

    private fun moreSheet(col: LinearLayout) {
        if (file.options.isNotEmpty()) col.addView(k.header(file.name))
        for (o in file.options) col.addView(option(o))
        col.addView(k.header("For your icons"))
        col.addView(slider("Dim", { look.dim / 0.6 }, { "${(look.dim * 100).roundToInt()} %" }) { update(look.copy(dim = it * 0.6)) })
        col.addView(slider("Blur", { look.blur }, { if (look.blur < 0.01) "Off" else "${(look.blur * 100).roundToInt()} %" }) { update(look.copy(blur = it.toDouble())) })
    }

    private fun option(o: SceneFile.Option): View {
        fun value() = look.values[o.id] ?: o.value
        fun put(v: Double) = update(look.copy(values = look.values + (o.id to v)))
        return when (o.type) {
            "choice" -> k.row(null, o.label, null, Segmented(k, o.choices.map { it.second }, value(), widthDp = 72,
                label = { v -> o.choices.first { it.second == v }.first }) { put(it) })
            "switch" -> k.row(null, o.label, null, k.switch(value() > 0) { put(if (it) 1.0 else 0.0) })
            else -> slider(o.label, { (value() - o.min) / (o.max - o.min) }, { "%.0f".format(value()) }) {
                put(o.min + ((it * (o.max - o.min)) / o.step).roundToInt() * o.step)
            }
        }
    }

    /** A titled slider row: the title and value above a full-width track. */
    private fun slider(title: String, get: () -> Double, shows: () -> String, set: (Float) -> Unit): View {
        val value = k.text("", 14f, p.variant)
        val s = Slider(this, k, get().toFloat(), set)
        refresh += { value.text = shows(); s.at = get().toFloat(); s.invalidate() }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(k.px(56), k.px(8), k.px(16), 0)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(k.text(title, 16f, p.onSurface), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(value)
            })
            addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(40)))
        }
    }

    private val shown = IntArray(5) { -1 }

    private fun today() = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)

    private fun dayName(d: Int): String {
        val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_YEAR, d) }
        return java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(c.time)
    }

    private fun sky() = look.sky(System.currentTimeMillis(), TimeZone.getDefault())
    private fun dark() = look.dark(SceneWallpaper.phoneDark(this), sky())

    private fun update(next: Look) {
        look = next
        changed()
    }

    /** Re-reads every control, recolours the chips and draws the preview again, the last ask winning. */
    private fun changed() {
        refresh.forEach { it() }
        val pal = look.palette(dark()).second
        // chips and swatches show what the colour becomes in the picture: its tones, lightest at the top
        val dark = dark()
        val sky = sky()
        val tones = Painter.tones(file, look, dark, sky)
        fun shows(t: List<Int>?, fallback: Int) = (t ?: listOf(fallback)).let { if (it.size == 1) it + it else it }.map { it or 0xff000000.toInt() }.toIntArray()
        chips.forEachIndexed { i, v ->
            v ?: return@forEachIndexed
            v.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, shows(tones[i], pal[i].rgb)).apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                // the one being changed wears a ring
                if (editing == i) setStroke(k.px(3), p.onSurface) else setStroke(k.px(1), p.outlineVariant)
            }
            // a colour that changed fades in
            if (shown[i] != -1 && shown[i] != pal[i].rgb) { v.alpha = 0f; v.animate().alpha(1f).setDuration(150).start() }
            shown[i] = pal[i].rgb
        }
        editing?.let { s ->
            // OKLab, for the nearest swatch to his colour
            fun lab(c: Int) = Gulal.lch(c).let { (l, ch, h) -> doubleArrayOf(l, ch * Math.cos(Math.toRadians(h)), ch * Math.sin(Math.toRadians(h))) }
            val now = lab(pal[s].rgb)
            val nearest = swatchViews.minByOrNull { (_, hex) -> lab(Gulal.parse(hex)).zip(now).sumOf { (a, b) -> (a - b) * (a - b) } }?.second
            for ((v, hex) in swatchViews) {
                val t = Painter.tones(file, look.copy(colours = look.colours + (s to hex)), dark, sky)[s]
                v.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, shows(t, Gulal.parse(hex))).apply {
                    cornerRadius = 6 * k.d
                    // his current colour is ringed, or the nearest to it when it isn't one of these
                    if (hex == nearest) setStroke(k.px(3), p.onSurface)
                }
            }
        }
        tiles.forEach { it.invalidate() }
        strip.invalidate(); preview.invalidate()
        draw()
    }

    /** Draws the preview off the main thread, one at a time: a change made while one draws is drawn the moment it lands,
     *  so a dragged slider moves the picture as fast as the phone can paint it. */
    private fun draw() {
        if (drawing) { again = true; return }
        drawing = true; again = false
        val now = look
        worker.execute {
            val sky = now.sky(System.currentTimeMillis(), TimeZone.getDefault())
            val bmp = SceneWallpaper.render(file, now, sw, sh, now.dark(SceneWallpaper.phoneDark(this), sky), sky, budget = 1.2e6)
            main.post {
                preview.bmp?.recycle()
                preview.bmp = bmp
                preview.invalidate(); strip.invalidate()
                drawing = false
                if (again) draw()
            }
        }
    }

    private fun set() {
        l.layout.setPref("wallpaperLook", look.toJson())
        SceneWallpaper.remember(l, look)
        if (SceneWallpaper.isCurrent(this)) { finish(); return }
        // Android's own preview confirms it; Back there returns here, still editing
        try {
            startActivityForResult(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, SceneWallpaper.component(this)), CONFIRM)
        } catch (_: Exception) {
            startActivityForResult(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER), CONFIRM)
        }
    }

    @Deprecated("Activity result API needs AndroidX; this app uses none")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CONFIRM && SceneWallpaper.isCurrent(this)) finish()
    }

    /** One of the six palettes: the scene's colours from it side by side, ringed while it is his. */
    @SuppressLint("ViewConstructor")
    private inner class Tile(c: Context, private val i: Int) : View(c) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * k.d; color = p.onSurface }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1 * k.d; color = p.outlineVariant }
        private val clip = Path()
        private val r = RectF()

        init {
            background = k.ripple(14f)
            setOnClickListener { editing = null; update(look.copy(seed = seeds[i], colours = emptyMap())) }
        }

        override fun onDraw(c: Canvas) {
            // the colours the scene uses, as this palette would paint them, lightest at the top
            val mine = look.copy(seed = seeds[i], colours = emptyMap())
            val all = mine.palette(dark()).second
            val tones = Painter.tones(file, mine, dark(), sky())
            val pal = file.colours.map { tones[it.slot] ?: listOf(all[it.slot].rgb) }
            val on = look.seed == seeds[i] && look.colours.isEmpty()
            val inset = if (on) 4 * k.d else 0f
            r.set(inset, inset, width - inset, height - inset)
            clip.reset(); clip.addRoundRect(r, 12 * k.d - inset, 12 * k.d - inset, Path.Direction.CW)
            c.save(); c.clipPath(clip)
            val w = r.width() / pal.size
            pal.forEachIndexed { j, t ->
                val x = r.left + j * w
                val cs = (if (t.size == 1) t + t else t).map { it or 0xff000000.toInt() }.toIntArray()
                fill.shader = android.graphics.LinearGradient(0f, r.top, 0f, r.bottom, cs, null, android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(x, r.top, x + w + 1, r.bottom, fill)
            }
            c.restore()
            // a hairline, so a near-white tone (a pale moon) doesn't vanish into the page
            c.drawRoundRect(r.left + edge.strokeWidth / 2, r.top + edge.strokeWidth / 2, r.right - edge.strokeWidth / 2, r.bottom - edge.strokeWidth / 2,
                12 * k.d - inset, 12 * k.d - inset, edge)
            if (on) c.drawRoundRect(1.25f * k.d, 1.25f * k.d, width - 1.25f * k.d, height - 1.25f * k.d, 13 * k.d, 13 * k.d, ring)
            contentDescription = if (on) "Palette ${i + 1}, chosen" else "Palette ${i + 1}"
        }
    }

    // The two pictures

    /** Home on the scene: a phone-shaped window with faint icons where his would be. Pinch zooms. */
    @SuppressLint("ViewConstructor")
    private inner class Preview(c: Context) : View(c) {
        var bmp: Bitmap? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }
        private val clip = Path()
        private val r = RectF()
        private val pinch = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                look = look.copy(zoom = (look.zoom * d.scaleFactor).coerceIn(1.0, 2.0))
                invalidate(); strip.invalidate()
                return true
            }

            override fun onScaleEnd(d: ScaleGestureDetector) = changed()
        })
        private var lastX = 0f

        override fun onDraw(c: Canvas) {
            val h = height.toFloat()
            val w = h * sw / sh
            r.set((width - w) / 2, 0f, (width + w) / 2, h)
            clip.reset(); clip.addRoundRect(r, 16 * k.d, 16 * k.d, Path.Direction.CW)
            c.save(); c.clipPath(clip)
            val b = bmp
            if (b != null) c.drawBitmap(b, Placement.window(b.width, b.height, sw, sh, look, 0f).rect(), r, paint)
            else c.drawColor(p.card)
            // five columns of icons, four rows, and the dock
            val cell = w / 5
            val s = cell * 0.46f
            for (row in 0 until 5) for (col in 0 until 5) {
                if (row == 4) continue
                val cx = r.left + cell * (col + 0.5f)
                val cy = h * 0.12f + row * cell * 1.15f
                c.drawRoundRect(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2, s * 0.3f, s * 0.3f, icon)
            }
            for (col in 0 until 5) {
                val cx = r.left + cell * (col + 0.5f)
                val cy = h * 0.9f
                c.drawRoundRect(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2, s * 0.3f, s * 0.3f, icon)
            }
            c.restore()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            pinch.onTouchEvent(e)
            if (pinch.isInProgress || e.pointerCount > 1) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> lastX = e.x
                MotionEvent.ACTION_MOVE -> {
                    // dragging the picture left moves home's window right
                    val b = bmp ?: return true
                    val win = Placement.window(b.width, b.height, sw, sh, look, 0f)
                    val perPx = win.width().toFloat() / (height * sw / sh.toFloat()) / (b.width - win.width()).coerceAtLeast(1)
                    look = look.copy(start = (look.start - (e.x - lastX) * perPx).coerceIn(0.0, 1.0))
                    lastX = e.x
                    invalidate(); strip.invalidate()
                }
                MotionEvent.ACTION_UP -> changed()
            }
            return true
        }
    }

    /** The whole picture, three screens wide, with home's window outlined; tap or drag to move it. */
    @SuppressLint("ViewConstructor")
    private inner class Strip(c: Context) : View(c) {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dim = Paint().apply { color = 0x8C000000.toInt() }
        private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2 * k.d }
        private val r = RectF()
        private val clip = Path()

        override fun onDraw(c: Canvas) {
            val b = preview.bmp ?: return
            val h = height.toFloat()
            val w = h * b.width / b.height
            r.set((width - w) / 2, 0f, (width + w) / 2, h)
            clip.reset(); clip.addRoundRect(r, 12 * k.d, 12 * k.d, Path.Direction.CW)
            c.save(); c.clipPath(clip)
            c.drawBitmap(b, null, r, paint)
            val win = Placement.window(b.width, b.height, sw, sh, look, 0f)
            val sx = w / b.width
            val wl = r.left + win.left * sx
            val wr = r.left + win.right * sx
            val wt = win.top * sx
            val wb = win.bottom * sx
            c.drawRect(r.left, 0f, wl, h, dim); c.drawRect(wr, 0f, r.right, h, dim)
            c.drawRect(wl, 0f, wr, wt, dim); c.drawRect(wl, wb, wr, h, dim)
            c.restore()
            c.drawRoundRect(wl, wt, wr, wb, 6 * k.d, 6 * k.d, frame)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val b = preview.bmp ?: return true
            val h = height.toFloat()
            val w = h * b.width / b.height
            val win = Placement.window(b.width, b.height, sw, sh, look, 0f)
            val ww = w * win.width() / b.width
            val left = (width - w) / 2
            look = look.copy(start = ((e.x - left - ww / 2) / (w - ww).coerceAtLeast(1f)).toDouble().coerceIn(0.0, 1.0))
            invalidate(); preview.invalidate()
            if (e.actionMasked == MotionEvent.ACTION_UP) changed()
            return true
        }
    }

    companion object {
        const val SCENE = "scene"
        private const val CONFIRM = 1
    }
}

/** A plain slider in the settings palette: a track, the filled part and a thumb. */
@SuppressLint("ViewConstructor")
class Slider(c: Context, private val k: Kit, var at: Float, private val set: (Float) -> Unit) : View(c) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.p.outlineVariant; strokeWidth = 4 * k.d; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.p.primary; strokeWidth = 4 * k.d; strokeCap = Paint.Cap.ROUND }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.p.primary }
    private val pad = 10 * k.d

    override fun onDraw(c: Canvas) {
        val y = height / 2f
        val x = pad + at.coerceIn(0f, 1f) * (width - 2 * pad)
        c.drawLine(pad, y, width - pad, y, track)
        c.drawLine(pad, y, x, y, fill)
        c.drawCircle(x, y, 9 * k.d, thumb)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        at = ((e.x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
        invalidate()
        set(at)
        return true
    }
}
