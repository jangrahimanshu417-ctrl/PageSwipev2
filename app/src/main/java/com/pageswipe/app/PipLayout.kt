package com.pageswipe.app

/**
 * v3.6 Pip's tour (PipTour.kt): where Pip and his speech bubble stand around a spotlighted target, the arc he flies
 * along and where the firefly hops on the tab bar. Plain floats (px) and no Android types, so it is unit-tested on
 * the JVM (PipLayoutTest).
 *
 * Pip and the bubble always stand side by side (a "group"); the bubble's tail points at Pip. Around a target the
 * group goes, in this order, to its RIGHT or LEFT (Pip next to it, pointing at it) or BELOW or ABOVE it (Pip on the
 * end nearest the target), the first place where the whole group fits in the safe area without covering the target.
 * When nowhere fits, it settles at the bottom of the safe area over the target's lower part (above only when that
 * covers far less of it) and is clamped into the safe area ([Placement.fits] is false). Without a target the group is
 * centred.
 */
object PipLayout {
    const val SIDE_CENTRE = 0
    const val SIDE_RIGHT = 1
    const val SIDE_LEFT = 2
    const val SIDE_BELOW = 3
    const val SIDE_ABOVE = 4

    /**
     * Top-left corners of Pip's sprite box ([pipX], [pipY]) and of the bubble ([bubbleX], [bubbleY]); [mirror] when
     * Pip must face left. The tail sits on the bubble's left edge when [tailOnLeft], else on its right edge, [tailY]
     * px below the bubble's top.
     */
    class Placement(
        val side: Int,
        val fits: Boolean,
        val pipX: Float,
        val pipY: Float,
        val mirror: Boolean,
        val bubbleX: Float,
        val bubbleY: Float,
        val tailOnLeft: Boolean,
        val tailY: Float
    )

    /**
     * Places Pip ([pipW] x [pipH]) and the bubble ([bubbleW] x [bubbleH]) [gap] apart, inside the safe area, around
     * the target (when [hasTarget]). [pointY] is the height (fraction of the sprite) of what Pip points with: his
     * fingertip or lantern, levelled with the target when he stands beside it.
     */
    fun placeBubble(
        safeLeft: Float,
        safeTop: Float,
        safeRight: Float,
        safeBottom: Float,
        hasTarget: Boolean,
        targetLeft: Float,
        targetTop: Float,
        targetRight: Float,
        targetBottom: Float,
        bubbleW: Float,
        bubbleH: Float,
        pipW: Float,
        pipH: Float,
        gap: Float,
        pointY: Float
    ): Placement {
        val sl = safeLeft
        val st = safeTop
        val sr = maxOf(safeRight, safeLeft)
        val sb = maxOf(safeBottom, safeTop)
        val bw = bubbleW.coerceAtLeast(0f)
        val bh = bubbleH.coerceAtLeast(0f)
        val pw = pipW.coerceAtLeast(0f)
        val ph = pipH.coerceAtLeast(0f)
        val g = gap.coerceAtLeast(0f)
        val groupW = pw + g + bw
        val groupH = maxOf(ph, bh)
        val availW = sr - sl
        val availH = sb - st
        val targetOk = hasTarget && targetRight > targetLeft && targetBottom > targetTop

        if (!targetOk) {
            val gx = sl + ((availW - groupW) / 2f).coerceAtLeast(0f)
            val gy = st + ((availH - groupH) / 2f).coerceAtLeast(0f)
            return build(
                SIDE_CENTRE, true,
                pipX = gx, pipY = gy + (groupH - ph) / 2f, mirror = false,
                bubbleX = gx + pw + g, bubbleY = gy + (groupH - bh) / 2f,
                sl = sl, st = st, sr = sr, sb = sb, bw = bw, bh = bh, pw = pw, ph = ph
            )
        }

        val tl = targetLeft
        val tt = targetTop
        val tr = targetRight
        val tb = targetBottom
        val th = tb - tt
        val tcx = (tl + tr) / 2f
        // The height Pip points at: the upper part of a tall target, the middle of a small one.
        val aimY = if (th > ph) tt + th * 0.3f else (tt + tb) / 2f
        val besideY = aimY - pointY.coerceIn(0f, 1f) * ph

        if (sr - (tr + g) >= groupW && availH >= groupH) {
            val px = tr + g
            return build(
                SIDE_RIGHT, true,
                pipX = px, pipY = besideY, mirror = true,
                bubbleX = px + pw + g, bubbleY = besideY + ph / 2f - bh / 2f,
                sl = sl, st = st, sr = sr, sb = sb, bw = bw, bh = bh, pw = pw, ph = ph
            )
        }
        if ((tl - g) - sl >= groupW && availH >= groupH) {
            val px = tl - g - pw
            return build(
                SIDE_LEFT, true,
                pipX = px, pipY = besideY, mirror = false,
                bubbleX = px - g - bw, bubbleY = besideY + ph / 2f - bh / 2f,
                sl = sl, st = st, sr = sr, sb = sb, bw = bw, bh = bh, pw = pw, ph = ph
            )
        }
        val roomBelow = sb - (tb + g)
        val roomAbove = (tt - g) - st
        val fitsBelow = roomBelow >= groupH
        val fitsAbove = roomAbove >= groupH
        // Nowhere fits (a book card filling most of a phone): the group settles at the bottom of the safe area, over
        // the target's lower part and the tab bar, so the top of the card (cover and title) stays in view; above only
        // when that would cover far less of the target.
        val overlapBelow = groupH - roomBelow.coerceAtLeast(0f)
        val overlapAbove = groupH - roomAbove.coerceAtLeast(0f)
        val below = when {
            fitsBelow -> true
            fitsAbove -> false
            else -> overlapAbove * 3f >= overlapBelow
        }
        val fits = fitsBelow || fitsAbove
        val gx = clamp(tcx - groupW / 2f, sl, sr - groupW)
        val pipOnRight = tcx > gx + groupW / 2f + 0.5f
        val pipX = if (pipOnRight) gx + bw + g else gx
        val bubbleX = if (pipOnRight) gx else gx + pw + g
        return if (below) {
            build(
                SIDE_BELOW, fits,
                pipX = pipX, pipY = tb + g, mirror = pipOnRight,
                bubbleX = bubbleX, bubbleY = tb + g,
                sl = sl, st = st, sr = sr, sb = sb, bw = bw, bh = bh, pw = pw, ph = ph
            )
        } else {
            build(
                SIDE_ABOVE, fits,
                pipX = pipX, pipY = tt - g - ph, mirror = pipOnRight,
                bubbleX = bubbleX, bubbleY = tt - g - bh,
                sl = sl, st = st, sr = sr, sb = sb, bw = bw, bh = bh, pw = pw, ph = ph
            )
        }
    }

    private fun build(
        side: Int,
        fits: Boolean,
        pipX: Float,
        pipY: Float,
        mirror: Boolean,
        bubbleX: Float,
        bubbleY: Float,
        sl: Float,
        st: Float,
        sr: Float,
        sb: Float,
        bw: Float,
        bh: Float,
        pw: Float,
        ph: Float
    ): Placement {
        val px = clamp(pipX, sl, sr - pw)
        val py = clamp(pipY, st, sb - ph)
        val bx = clamp(bubbleX, sl, sr - bw)
        val by = clamp(bubbleY, st, sb - bh)
        val tailOnLeft = px + pw / 2f < bx + bw / 2f
        val tailLow = minOf(18f, bh / 2f)
        val tailHigh = maxOf(bh - 18f, bh / 2f)
        val tailY = (py + ph * 0.38f - by).coerceIn(tailLow, tailHigh)
        return Placement(side, fits, px, py, mirror, bx, by, tailOnLeft, tailY)
    }

    /** [v] kept within [lo]..[hi]; when the item is larger than the room ([hi] < [lo]) it starts at [lo]. */
    fun clamp(v: Float, lo: Float, hi: Float): Float = if (hi < lo || v.isNaN()) lo else v.coerceIn(lo, hi)

    /**
     * The bubble's widest size: at most [maxW], leaving room for Pip and the gap beside it in [availW], and never
     * narrower than [minW] (or the whole width, when even that is narrower).
     */
    fun bubbleMaxWidth(availW: Float, pipW: Float, gap: Float, maxW: Float, minW: Float): Float {
        val room = availW - pipW - gap
        val wanted = minOf(maxW, room)
        return wanted.coerceAtLeast(minOf(minW, availW.coerceAtLeast(0f)))
    }

    /**
     * A target worth pointing at: at least [minSide] each way and at least 30% of it inside the window
     * ([winW] x [winH]). A card scrolled away, a hidden bar or a zero-size report falls back to a centred bubble.
     */
    fun targetUsable(left: Float, top: Float, right: Float, bottom: Float, winW: Float, winH: Float, minSide: Float): Boolean {
        if (!(right - left >= minSide && bottom - top >= minSide)) return false
        val il = maxOf(left, 0f)
        val itop = maxOf(top, 0f)
        val ir = minOf(right, winW)
        val ib = minOf(bottom, winH)
        if (ir <= il || ib <= itop) return false
        return (ir - il) * (ib - itop) >= 0.3f * (right - left) * (bottom - top)
    }

    /**
     * The centre of tab [index] of [count] in the bar ([left], [top], [right], [bottom]): spread evenly along a
     * horizontal bar (inside [edgePad] at each end); stacked from the top in cells of [cell] on a vertical rail.
     */
    fun tabCentre(
        index: Int,
        count: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        edgePad: Float,
        cell: Float
    ): Pair<Float, Float> {
        val n = count.coerceAtLeast(1)
        val i = index.coerceIn(0, n - 1)
        val w = right - left
        val h = bottom - top
        return if (w >= h) {
            val inner = (w - 2f * edgePad).coerceAtLeast(0f)
            Pair(left + edgePad + inner * (i + 0.5f) / n, (top + bottom) / 2f)
        } else {
            val y = top + edgePad + cell * (i + 0.5f)
            Pair((left + right) / 2f, clamp(y, top, bottom))
        }
    }

    /** How high Pip's flight arcs above the higher of its two ends: a little more for longer flights. */
    fun arcLift(fromX: Float, fromY: Float, toX: Float, toY: Float): Float {
        val dx = toX - fromX
        val dy = toY - fromY
        return (kotlin.math.sqrt(dx * dx + dy * dy) * 0.28f).coerceAtMost(260f)
    }

    /** The flight's x at progress [p] (0..1): straight across. */
    fun arcX(fromX: Float, toX: Float, p: Float): Float = fromX + (toX - fromX) * p.coerceIn(0f, 1f)

    /** The flight's y at progress [p]: a quadratic curve that rises [lift] above the higher end on the way. */
    fun arcY(fromY: Float, toY: Float, p: Float, lift: Float): Float {
        val t = p.coerceIn(0f, 1f)
        val u = 1f - t
        val cy = minOf(fromY, toY) - lift
        return u * u * fromY + 2f * u * t * cy + t * t * toY
    }
}
