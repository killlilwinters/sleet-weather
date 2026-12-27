package com.sleetweather.app.widget

import com.sleetweather.core.designsystem.SPINNER_SPOKES
import com.sleetweather.core.designsystem.SpinnerGrid
import com.sleetweather.core.designsystem.spinnerLight
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Processing…" with a spinner, for the lower right corner of a widget whose film is being made. It has a
 * dark plate of its own, because behind it may be the glitter of the sun.
 *
 * @param text what a screen reader says, also where there is only room for the spinner.
 * @param turns the sign after each step of the spinner. They are all there is, unless the launcher colors
 * the widget: then the plate is apart, in [ground].
 */
internal class WidgetSign(val left: Int, val top: Int, val width: Int, val height: Int, val text: String, val ground: IntArray?, val turns: List<IntArray>) {
    companion object {
        /** @param corner how round the widget of [w] x [h] pixels is. */
        fun draw(canvasOf: (width: Int, height: Int) -> WidgetCanvas, text: String, w: Int, h: Int, corner: Int, plate: Int): WidgetSign {
            val ruler = canvasOf(1, 1)
            val cell = ruler.cell
            fun cells(px: Int) = (px + cell - 1) / cell * cell

            val dot = ruler.iconDot(SPINNER_DP)
            val spinner = SpinnerGrid.size * dot
            val pad = ruler.px(3.5f)
            val height = cells(spinner + 2 * pad)
            val gap = ruler.px(GAP_DP)
            // Its round end keeps the same distance to a round corner as to a straight edge
            val inset = max(gap, (corner - height / 2 - max(0, corner - height / 2 - gap) * DIAGONAL).roundToInt())

            val textLeft = pad + spinner + ruler.px(3f)
            fun widthWith(line: WidgetCanvas.Line) = cells(textLeft + line.width + ruler.px(8f))
            // Beside large figures there is only room for the spinner
            val type = listOf(WidgetText.Small, WidgetText.Close)
                .firstOrNull { widthWith(ruler.line(text, it)) <= w - 2 * inset }
                ?.takeIf { h >= ruler.px(LEAST_HEIGHT_DP) }
            val width = if (type == null) height else widthWith(ruler.line(text, type))

            val canvas = canvasOf(width, height)
            val radius = height / cell / 2f
            canvas.shape(0, 0, width, height, cell) { _, _, column, row ->
                val dx = radius - min(column, width / cell - 1 - column) - 0.5f
                val dy = radius - row - 0.5f
                if (dx <= 0f || dx * dx + dy * dy <= radius * radius + 0.25f) plate else 0
            }
            val ground = canvas.front.copyOf()
            canvas.front.fill(0)
            type?.let { canvas.line(text, it).draw(textLeft, (height + canvas.capHeight(it)) / 2, canvas.ink.primary) }
            val words = canvas.front.copyOf()
            val from = if (type == null) (width - spinner) / 2 else pad
            val turns = List(SPINNER_SPOKES) { step ->
                words.copyInto(canvas.front)
                SpinnerGrid.forEachIndexed { y, row ->
                    row.forEachIndexed { x, spoke ->
                        val light = (spinnerLight(spoke, step) * 255f).roundToInt()
                        canvas.rect(from + x * dot, (height - spinner) / 2 + y * dot, dot, dot, WidgetCanvas.faded(canvas.ink.primary, light))
                    }
                }
                if (canvas.ink.isTinted) canvas.front.copyOf() else IntArray(ground.size) { WidgetCanvas.over(ground[it], canvas.front[it]) }
            }
            // The lower right of something round and small is full of its number, but below that there is room
            val isRound = w == h && corner >= w / 2
            return WidgetSign(
                left = (if (isRound) (w - width + cell) / 2 else w - inset - width) / cell * cell,
                top = (h - (if (isRound) ruler.px(ROUND_GAP_DP) else inset) - height) / cell * cell,
                width, height, text, ground.takeIf { canvas.ink.isTinted }, turns
            )
        }

        private const val SPINNER_DP = 15f
        private const val GAP_DP = 7f
        private const val ROUND_GAP_DP = 4f
        private const val LEAST_HEIGHT_DP = 62f

        /** One less the way along each edge of a step down the diagonal. */
        private const val DIAGONAL = 0.7071f
    }
}
