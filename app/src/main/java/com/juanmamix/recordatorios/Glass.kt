package com.juanmamix.recordatorios

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

object Glass {
    /**
     * El fondo ocupa toda la pantalla (así no se ve un corte bajo la barra de estado):
     * el margen de las barras del sistema va al contenido y a lo que flota encima.
     */
    fun applyInsets(root: View, content: View, types: Int, vararg floating: View) {
        val base = floating.map { view ->
            (view.layoutParams as ViewGroup.MarginLayoutParams).let { intArrayOf(it.leftMargin, it.rightMargin, it.bottomMargin) }
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(types)
            content.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            floating.forEachIndexed { i, view ->
                view.layoutParams = (view.layoutParams as ViewGroup.MarginLayoutParams).apply {
                    leftMargin = base[i][0] + bars.left
                    rightMargin = base[i][1] + bars.right
                    bottomMargin = base[i][2] + bars.bottom
                }
            }
            WindowInsetsCompat.CONSUMED
        }
    }

    /** Desenfoca lo que queda detrás de un diálogo (Android 12+, si el teléfono lo permite). */
    fun blurBehind(window: Window) {
        if (Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = 60 }
        }
    }
}

/**
 * El contenido que se ve a través del vidrio. En Android 12+ lo graba en un RenderNode
 * que [GlassView] vuelve a dibujar desenfocado, sin redibujar las vistas dos veces.
 */
class BackdropLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    val node: RenderNode? = if (Build.VERSION.SDK_INT >= 31) RenderNode("backdrop") else null

    override fun draw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= 29 && node != null && canvas.isHardwareAccelerated) {
            node.setPosition(0, 0, width, height)
            val recording = node.beginRecording()
            super.draw(recording)
            node.endRecording()
            canvas.drawRenderNode(node)
        } else {
            super.draw(canvas)
        }
    }
}

/**
 * Vidrio esmerilado: dibuja desenfocado lo que tiene el [BackdropLayout] justo debajo y le
 * pone un velo translúcido. En Android anterior al 12 queda solo el velo, más opaco.
 */
class GlassView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    private var backdrop: BackdropLayout? = null
    private val blur: Blur? = if (Build.VERSION.SDK_INT >= 31) Blur() else null
    private val radius = 28 * resources.displayMetrics.density

    init {
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
    }

    /** [backdrop] no puede contener a este view. */
    fun attach(backdrop: BackdropLayout) {
        this.backdrop = backdrop
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        var blurred = false
        val behind = backdrop
        if (Build.VERSION.SDK_INT >= 31 && behind != null && canvas.isHardwareAccelerated) {
            blurred = blur?.draw(canvas, this, behind) == true
        }
        canvas.drawColor(ContextCompat.getColor(context, if (blurred) R.color.glass else R.color.glass_solid))
        super.onDraw(canvas)
    }

    @RequiresApi(31)
    private class Blur {
        private val node = RenderNode("glass")

        fun draw(canvas: Canvas, glass: View, backdrop: BackdropLayout): Boolean {
            val content = backdrop.node ?: return false
            if (glass.width == 0 || glass.height == 0 || !content.hasDisplayList()) return false
            node.setPosition(0, 0, glass.width, glass.height)
            node.setRenderEffect(RenderEffect.createBlurEffect(50f, 50f, Shader.TileMode.CLAMP))
            val recording = node.beginRecording()
            recording.translate((backdrop.left - glass.left).toFloat(), (backdrop.top - glass.top).toFloat())
            recording.drawRenderNode(content)
            node.endRecording()
            canvas.drawRenderNode(node)
            return true
        }
    }
}
