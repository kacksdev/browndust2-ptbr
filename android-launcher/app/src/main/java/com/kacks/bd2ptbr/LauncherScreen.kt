package com.kacks.bd2ptbr

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import com.kacks.bd2ptbr.core.LauncherAction

/** Static native artwork and a bounded control surface; the main screen never scrolls. */
class LauncherScreen(context: Context, private val actions: Actions) : FrameLayout(context) {
    interface Actions {
        fun primary()
        fun openGame()
        fun verify()
        fun remove()
        fun restore()
        fun search()
        fun updateApp()
        fun access()
        fun details()
        fun help()
    }
    private val ink = Color.rgb(243, 242, 239)
    private val muted = Color.rgb(181, 186, 193)
    private val density get() = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density + .5f).toInt()
    private val artwork = Artwork(context)
    private var current = LauncherState()
    private var builtSize = ""
    private val controls = mutableListOf<Button>()
    private var status: TextView? = null
    private lateinit var summary: TextView
    private lateinit var modVersion: TextView
    private lateinit var gameVersion: TextView
    private lateinit var appVersion: TextView
    private lateinit var phase: TextView
    private lateinit var percent: TextView
    private lateinit var bar: ProgressBar
    private lateinit var primary: Button
    private lateinit var open: Button
    private lateinit var verify: Button
    private lateinit var remove: Button
    private lateinit var restore: Button
    private lateinit var search: Button
    private lateinit var updateApp: Button
    private lateinit var access: Button
    private val surface = object : FrameLayout(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            post { if (width > 0 && height > 0) build(width, height) }
        }
    }

    init {
        id = R.id.launcher_screen
        setBackgroundColor(Color.rgb(8, 10, 13))
        addView(artwork, LayoutParams(-1, -1))
        addView(surface, LayoutParams(-1, -1))
        setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            val edge = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    .let { Rect(it.left, it.top, it.right, it.bottom) }
            } else Rect(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            if (Build.VERSION.SDK_INT in 28..29) insets.displayCutout?.let {
                edge.left = maxOf(edge.left, it.safeInsetLeft)
                edge.top = maxOf(edge.top, it.safeInsetTop)
                edge.right = maxOf(edge.right, it.safeInsetRight)
                edge.bottom = maxOf(edge.bottom, it.safeInsetBottom)
            }
            val lp = surface.layoutParams as LayoutParams
            if (lp.leftMargin != edge.left || lp.topMargin != edge.top ||
                lp.rightMargin != edge.right || lp.bottomMargin != edge.bottom) {
                lp.setMargins(edge.left, edge.top, edge.right, edge.bottom)
                surface.layoutParams = lp
            }
            insets
        }
    }
    private fun label(value: String, size: Float, color: Int = ink, bold: Boolean = false,
                      lines: Int = 1): TextView = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.create("sans-serif", Typeface.NORMAL)
        includeFontPadding = false
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun outline(fill: Int, border: Int = 0x507F878F): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(4).toFloat()
        setStroke(dp(1), border)
    }
    private fun button(value: String, kind: Int = 0, action: () -> Unit): Button = Button(context).apply {
        text = value
        isAllCaps = false
        gravity = Gravity.CENTER
        includeFontPadding = false
        minWidth = 0; minHeight = 0
        minimumWidth = 0; minimumHeight = 0
        // Short navigation labels must remain whole at larger system fonts.
        // Main actions may wrap at spaces to retain comfortable touch targets.
        maxLines = if (kind == 2) 1 else 2
        setPadding(dp(6), dp(4), dp(6), dp(4))
        setTextColor(if (kind == 1) Color.rgb(16, 20, 25) else ink)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setAutoSizeTextTypeUniformWithConfiguration(if (kind == 2) 11 else 12, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        val drawable = when (kind) {
            1 -> outline(Color.rgb(226, 223, 216), Color.rgb(226, 223, 216))
            2 -> outline(Color.TRANSPARENT, Color.TRANSPARENT)
            else -> outline(0xB51D2229.toInt(), 0x667F878F)
        }
        background = RippleDrawable(ColorStateList.valueOf(if (kind == 1) 0x20000000 else 0x30FFFFFF), drawable, null)
        stateListAnimator = null
        setOnClickListener { action() }
        controls.add(this)
    }
    private fun place(view: View, x: Int, y: Int, w: Int, h: Int) {
        surface.addView(view, LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
    }
    private fun row(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun column(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.item(view: View, height: Int, gap: Int = 0) {
        addView(view, LinearLayout.LayoutParams(-1, height).apply { topMargin = gap })
    }
    private fun LinearLayout.cell(view: View, gap: Int = 0) {
        addView(view, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = gap })
    }
    private fun panel(padding: Int) = column().apply {
        setPadding(padding, padding, padding, padding)
        background = outline(0xEA101419.toInt(), 0x66434B56).apply { cornerRadius = dp(10).toFloat() }
    }
    private fun build(w: Int, h: Int) {
        val signature = "$w/$h/${resources.configuration.fontScale}"
        if (builtSize == signature) return
        builtSize = signature
        surface.removeAllViews()
        controls.clear()
        val wide = w >= dp(600) && w > h
        val tight = if (wide) h < dp(520) else h < dp(600)
        val margin = dp(if (wide && !tight) 24 else 16)
        val frameWidth = minOf(w - 2 * margin, dp(if (wide) 1024 else 440))
        val frameLeft = (w - frameWidth) / 2
        val gap = dp(if (tight) 6 else 10)
        val padding = dp(if (tight) 12 else 16)
        val headerHeight = dp(48)
        val footerHeight = dp(48)
        val bodyTop = headerHeight + dp(8)
        val bodyBottom = h - footerHeight - dp(8)
        val bodyHeight = bodyBottom - bodyTop

        val header = row()
        val identity = column().apply {
            item(label("BD2 / PT-BR", 16f, bold = true).apply {
                setAutoSizeTextTypeUniformWithConfiguration(12, 16, 1, TypedValue.COMPLEX_UNIT_SP)
            }, dp(24))
            item(label("ATUALIZADOR DO PROJETO", 9f, muted), dp(14))
        }
        header.addView(identity, LinearLayout.LayoutParams(0, -1, 1f))
        updateApp = button("ATUALIZAR APP", 0, actions::updateApp).apply { id = R.id.launcher_update_app }
        header.addView(updateApp, LinearLayout.LayoutParams(dp(112), -1).apply { rightMargin = dp(8) })
        access = button("ACESSO", 2, actions::access).apply { id = R.id.launcher_access }
        header.addView(access, LinearLayout.LayoutParams(dp(72), -1))
        place(header, frameLeft, 0, frameWidth, headerHeight)

        val card = panel(padding).apply { id = R.id.launcher_main_card }
        val statusHeight = dp(60)
        val versionsHeight = dp(if (tight) 32 else 38)
        val progressHeight = dp(if (tight && wide) 30 else 38)
        val actionHeight = dp(48)
        val statusBox = column()
        status = label("Identificando jogo…", 16f, bold = true, lines = 2).apply {
            id = R.id.launcher_status
            setAutoSizeTextTypeUniformWithConfiguration(12, 16, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        summary = label("Tradução comunitária para Android", 12f, muted, lines = if (tight) 1 else 2)
        statusBox.item(status!!, dp(40))
        statusBox.addView(summary, LinearLayout.LayoutParams(-1, 0, 1f))
        card.item(statusBox, statusHeight)

        val versions = row()
        fun versionCell(name: String): TextView {
            val cell = column()
            cell.item(label(name, 9f, muted), dp(14))
            val value = label("—", 13f, bold = true)
            cell.addView(value, LinearLayout.LayoutParams(-1, 0, 1f))
            versions.cell(cell)
            return value
        }
        modVersion = versionCell("MOD")
        gameVersion = versionCell("JOGO")
        appVersion = versionCell("APLICATIVO")
        card.item(versions, versionsHeight, gap)

        val progressBox = column()
        val phaseRow = row()
        phase = label("Preparando…", 12f, lines = if (tight && wide) 1 else 2).apply { id = R.id.launcher_phase }
        percent = label("0%", 12f, bold = true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        phaseRow.addView(phase, LinearLayout.LayoutParams(0, -1, 1f))
        phaseRow.addView(percent, LinearLayout.LayoutParams(dp(44), -1))
        progressBox.addView(phaseRow, LinearLayout.LayoutParams(-1, 0, 1f))
        bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            id = R.id.launcher_progress
            max = 100
            progressTintList = ColorStateList.valueOf(ink)
            progressBackgroundTintList = ColorStateList.valueOf(0xFF3B4149.toInt())
            indeterminateTintList = ColorStateList.valueOf(ink)
        }
        progressBox.item(bar, dp(4), dp(4))
        card.item(progressBox, progressHeight, gap)
        primary = button("INSTALAR TRADUÇÃO", 1, actions::primary).apply { id = R.id.launcher_primary }
        open = button("ABRIR JOGO OFICIAL", 0, actions::openGame).apply { id = R.id.launcher_open_game }
        search = button("BUSCAR ATUALIZAÇÕES", 0, actions::search).apply { id = R.id.launcher_search }
        verify = button("Verificar", 0, actions::verify).apply { id = R.id.launcher_verify }
        remove = button("Remover", 0, actions::remove).apply { id = R.id.launcher_remove }
        restore = button("Versão anterior", 0, actions::restore).apply {
            id = R.id.launcher_restore
            contentDescription = "Restaurar versão anterior da tradução"
        }
        val tools = row().apply {
            cell(verify); cell(remove, dp(6)); cell(restore, dp(6))
        }
        val compactPortrait = tight && !wide
        val primaryRow = if (compactPortrait) row().apply {
            cell(primary); cell(open, dp(8))
        } else primary
        card.item(primaryRow, actionHeight, gap)
        var cardHeight = 2 * padding + statusHeight + versionsHeight + progressHeight + actionHeight + 3 * gap
        if (wide) {
            // One shared surface, one baseline: status/progress on the left and
            // related controls on the right, rather than floating independent cards.
            val shell = row().apply {
                background = outline(0xE8101419.toInt(), 0x66434B56).apply { cornerRadius = dp(10).toFloat() }
                setPadding(padding, padding, padding, padding)
            }
            card.background = null
            card.setPadding(0, 0, 0, 0)
            card.gravity = Gravity.CENTER_VERTICAL
            if (!tight) {
                val brand = column().apply {
                    item(label("BROWN DUST 2 PT-BR", 22f, bold = true).apply {
                        setAutoSizeTextTypeUniformWithConfiguration(16, 22, 1, TypedValue.COMPLEX_UNIT_SP)
                    }, dp(30))
                    item(label("Tradução comunitária para Android", 11f, muted), dp(20))
                }
                card.addView(brand, 0, LinearLayout.LayoutParams(-1, dp(60)))
                cardHeight += dp(60)
            }
            val management = column().apply {
                id = R.id.launcher_tools_card
                gravity = Gravity.BOTTOM
            }
            management.item(label("GERENCIAR TRADUÇÃO", 10f, muted, bold = true), dp(20))
            management.item(open, actionHeight, gap)
            management.item(search, actionHeight, gap)
            management.item(tools, actionHeight, gap)
            val managementHeight = 2 * padding + dp(20) + 3 * actionHeight + 3 * gap
            val shellHeight = maxOf(cardHeight, managementHeight)
            shell.addView(card, LinearLayout.LayoutParams(0, -1, .56f))
            shell.addView(View(context).apply { setBackgroundColor(0x55434B56) },
                LinearLayout.LayoutParams(dp(1), -1).apply {
                    leftMargin = dp(if (tight) 12 else 20)
                    rightMargin = dp(if (tight) 12 else 20)
                })
            shell.addView(management, LinearLayout.LayoutParams(0, -1, .44f))
            place(shell, frameLeft, bodyTop + maxOf(0, (bodyHeight - shellHeight) / 2), frameWidth, shellHeight)
            artwork.configure(false, 0f)
        } else {
            if (!compactPortrait) { card.item(open, actionHeight, gap); cardHeight += actionHeight + gap }
            card.item(search, actionHeight, gap)
            card.item(tools, actionHeight, gap)
            cardHeight += 2 * (actionHeight + gap)
            val cardTop = maxOf(bodyTop, bodyBottom - cardHeight)
            place(card, frameLeft, cardTop, frameWidth, cardHeight)
            artwork.configure(true, surface.top + cardTop + dp(96).toFloat())
        }

        val footer = row()
        val details = button("DETALHES", 2, actions::details).apply { id = R.id.launcher_details }
        footer.addView(details, LinearLayout.LayoutParams(dp(88), -1))
        val credit = label(if (BuildConfig.DEBUG || BuildConfig.OWNER_PREVIEW) "KACKS · PRÉVIA LOCAL" else "KACKS · PT-BR", 9f, muted).apply { gravity = Gravity.CENTER }
        footer.addView(credit, LinearLayout.LayoutParams(0, -1, 1f))
        footer.addView(button("AJUDA", 2, actions::help), LinearLayout.LayoutParams(dp(64), -1))
        place(footer, frameLeft, h - footerHeight, frameWidth, footerHeight)
        render(current)
    }
    fun render(state: LauncherState) {
        current = state
        val title = status ?: return
        keepScreenOn = state.busy
        controls.forEach { it.isEnabled = !state.busy }
        val installed = state.inspection?.installed
        title.text = state.title
        summary.text = when {
            state.busy -> "Aguarde. Mantenha o jogo fechado."
            state.recoveryPending -> "Backups preservados."
            !state.accessReady && installed != null -> "Tradução registrada neste aparelho"
            state.inspection?.issues?.isNotEmpty() == true -> "Verifique os arquivos antes de reparar."
            installed != null -> "Tradução PT-BR para o jogo oficial"
            state.offeredVersion != null -> "Tradução comunitária para Android"
            else -> state.detail
        }
        modVersion.text = installed ?: state.offeredVersion ?: "—"
        gameVersion.text = state.client?.versionName ?: "—"
        appVersion.text = BuildConfig.VERSION_NAME
        phase.text = if (state.busy || state.recoveryPending || title.text == "Operação não concluída") state.detail
            else when {
                !state.accessReady -> "Prepare o acesso para gerenciar a tradução"
                state.inspection?.issues?.isNotEmpty() == true -> "Confira a instalação antes de jogar"
                installed != null -> "Pronto para jogar"
                state.offeredVersion != null -> "Pronto para instalar"
                else -> "Aguardando configuração"
            }
        val value = if (state.busy) state.percent else if (state.accessReady && installed != null && state.inspection?.issues?.isEmpty() == true) 100 else 0
        percent.text = if (!state.busy && !state.accessReady) "—" else if (state.busy && value == 0) "…" else "$value%"
        bar.isIndeterminate = state.busy && value == 0
        bar.progress = value
        primary.text = state.primary.label
        primary.isEnabled = !state.busy && state.initialized && state.client != null
        open.isEnabled = !state.busy && state.client != null && !state.recoveryPending
        search.isEnabled = !state.busy
        val localReady = !state.busy && state.accessReady && installed != null && !state.recoveryPending
        verify.isEnabled = localReady
        remove.isEnabled = localReady
        restore.isEnabled = !state.busy && state.accessReady && !state.recoveryPending && state.inspection?.canRestore == true
        updateApp.visibility = if (state.appRelease == null) View.GONE else View.VISIBLE
        findViewById<View>(R.id.launcher_details)?.isEnabled = true
        controls.forEach { it.alpha = if (it.isEnabled) 1f else .4f }
    }

    private class Artwork(context: Context) : View(context) {
        companion object {
            private var cached: Bitmap? = null
        }
        private val bitmap = cached ?: BitmapFactory.decodeResource(resources, R.drawable.launcher_background,
            BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.RGB_565 })
            .also { cached = it }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val rect = RectF()
        private var portrait = false
        private var heroBottom = 0f
        private var horizontal: Shader? = null
        private var vertical: Shader? = null
        fun configure(isPortrait: Boolean, bottom: Float) {
            portrait = isPortrait; heroBottom = bottom
            gradients(); invalidate()
        }
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { gradients() }
        private fun gradients() {
            if (width == 0 || height == 0) return
            horizontal = if (portrait) null else LinearGradient(0f, 0f, width.toFloat(), 0f,
                intArrayOf(0xF3080A0D.toInt(), 0xE80A0C0F.toInt(), 0x8F0A0C0F.toInt(), 0x300A0C0F),
                floatArrayOf(0f, .36f, .62f, 1f), Shader.TileMode.CLAMP)
            val fadeBottom = if (portrait && heroBottom > 0f) minOf(height.toFloat(), heroBottom) else height.toFloat()
            vertical = LinearGradient(0f, 0f, 0f, fadeBottom,
                if (portrait) intArrayOf(0xB8080A0D.toInt(), 0x30080A0D, 0xFF080A0D.toInt())
                else intArrayOf(0x98080A0D.toInt(), 0x10080A0D, 0xCD080A0D.toInt()),
                floatArrayOf(0f, .38f, 1f), Shader.TileMode.CLAMP)
        }
        override fun onDraw(canvas: Canvas) {
            val artHeight = if (portrait && heroBottom > 0f) minOf(height.toFloat(), heroBottom) else height.toFloat()
            val scale = if (portrait) maxOf(width.toFloat() / bitmap.width, artHeight / bitmap.height)
                        else minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
            val bw = bitmap.width * scale; val bh = bitmap.height * scale
            val top = if (portrait) (artHeight - bh) / 2 else (height - bh) / 2
            rect.set((width - bw) / 2, top, (width + bw) / 2, top + bh)
            paint.shader = null
            canvas.drawBitmap(bitmap, null, rect, paint)
            horizontal?.let { paint.shader = it; canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint) }
            paint.shader = vertical
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
        }
    }
}
