package com.end2120.memdroid.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.end2120.memdroid.R
import kotlin.math.roundToInt

/** メモリ全体を格子で表す。1マスは全体の1/320で、色が使い道を示す。 */
class MemoryMapView(ctx: Context) : View(ctx) {
    private val colors = intArrayOf(R.color.m_system, R.color.m_running, R.color.m_excluded, R.color.m_unneeded, R.color.m_free)
        .map(ctx::getColor).toIntArray()
    private var from = IntArray(CELLS) { FREE }
    private var to = IntArray(CELLS) { FREE }
    private var t = 1f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mix = ArgbEvaluator()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    /** sharesは システム・起動中・除外・不要 の割合(0〜1)。残りが空き。 */
    fun show(shares: FloatArray) {
        val next = IntArray(CELLS) { FREE }
        var i = 0
        for (k in shares.indices) {
            val n = (shares[k] * CELLS).roundToInt().coerceAtLeast(if (shares[k] > 0f) 1 else 0)
            repeat(n) { if (i < CELLS) next[i++] = k }
        }
        if (next.contentEquals(to)) return
        from = to
        to = next
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, (width / COLS.toFloat() * ROWS).roundToInt())
    }

    override fun onDraw(c: Canvas) {
        val pitch = width / COLS.toFloat()
        val gap = pitch * 0.16f
        val r = pitch * 0.14f
        for (i in 0 until CELLS) {
            val x = (i % COLS) * pitch
            val y = (i / COLS) * pitch
            paint.color = if (from[i] == to[i] || t >= 1f) colors[to[i]]
            else mix.evaluate(t, colors[from[i]], colors[to[i]]) as Int
            c.drawRoundRect(x + gap / 2, y + gap / 2, x + pitch - gap / 2, y + pitch - gap / 2, r, r, paint)
        }
    }

    private companion object {
        const val COLS = 32
        const val ROWS = 10
        const val CELLS = COLS * ROWS
        const val FREE = 4
    }
}
