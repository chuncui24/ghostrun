package com.ghostrun.app.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ghostrun.core.route.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 路径列表的长按拖拽排序（三套主题共用）。
 *
 * 为什么自己写而不是抬 LazyColumn + 三方库：
 * - 三套路径页都是 `Column + verticalScroll` 的普通卡片列表，不是 LazyColumn；
 *   换 Lazy 会打乱「当前路线展开动作行」的过渡与滚动位置记忆；
 * - 只依赖一组高度测量 + 结构位移，不引入新库，三套主题共用一套手感。
 *
 * 交互：长按卡片 → 触感反馈并抬起 → 上下拖动，其余卡片让出空位 → 松手滑入落点。
 * 拖到列表顶/底附近会自动滚动（手指不动也会滚）。
 *
 * 列表顺序由本状态自己持有：落位动画结束后才真正改顺序，并且同步改本地列表，
 * 不等 ViewModel 的 StateFlow。否则「松手 → 先弹回原位 → 下一帧再跳到新位」会抖两下。
 */
internal enum class RouteReorderPhase { Idle, Dragging, Settling }

@Stable
internal class RouteReorderState(
    private val onMove: State<(Int, Int) -> Unit>,
    private val scrollState: ScrollState,
    private val haptics: HapticFeedback,
    private val scope: CoroutineScope,
) {
    /** 当前展示顺序；只在落位动画结束时整体移动一位，其余时间不动。 */
    val items = mutableStateListOf<Track>()

    var phase by mutableStateOf(RouteReorderPhase.Idle)
        private set
    var draggingIndex by mutableIntStateOf(-1)
        private set
    var targetIndex by mutableIntStateOf(-1)
        private set
    var dragOffset by mutableFloatStateOf(0f)
        private set

    var pointerViewportY by mutableFloatStateOf(0f)
        private set
    var spacingPx by mutableFloatStateOf(0f)
        internal set

    /** 换位判定的回滞距离：手指在落点附近抖动时不再反复换目标。 */
    var hysteresisPx by mutableFloatStateOf(0f)
        internal set

    private val heights = mutableStateMapOf<Int, Float>()
    private val tops = mutableStateMapOf<Int, Float>()

    /** 按下瞬间冻结的布局；拖拽/落位期间不再读 [tops]，避免动画层位移回写测量值。 */
    private var frozenTops = FloatArray(0)
    private var frozenHeights = FloatArray(0)

    private var settleProgress by mutableFloatStateOf(0f)
    private var settleStart = 0f
    private var settleEnd = 0f
    private var settleFrom = -1
    private var settleTo = -1
    private var settleJob: Job? = null

    /** 落位动画进度，0…1；仅 [RouteReorderPhase.Settling] 时有意义。 */
    val settlingProgress: Float
        get() = if (phase == RouteReorderPhase.Settling) settleProgress else 0f

    /** 被拖卡片当前应加的 translationY。 */
    val visualOffset: Float
        get() = when (phase) {
            RouteReorderPhase.Idle -> 0f
            RouteReorderPhase.Dragging -> dragOffset
            RouteReorderPhase.Settling -> settleStart + (settleEnd - settleStart) * settleProgress
        }

    internal fun replaceItems(tracks: List<Track>) {
        if (phase != RouteReorderPhase.Idle) return
        items.clear()
        items.addAll(tracks)
    }

    internal fun onMeasured(index: Int, top: Float, height: Float) {
        tops[index] = top
        heights[index] = height
    }

    /** 滚动视口高度（px）；不要用 onSizeChanged 测，那会拿到滚动的内容总高度。 */
    val viewportHeight: Float
        get() = scrollState.viewportSize.toFloat()

    internal fun startDrag(index: Int, localY: Float) {
        if (phase != RouteReorderPhase.Idle) return
        if (items.size <= 1 || index !in items.indices) return
        val count = items.size
        frozenTops = FloatArray(count) { tops[it] ?: 0f }
        frozenHeights = FloatArray(count) { heights[it] ?: 0f }
        if (frozenHeights.any { it <= 0f }) return

        draggingIndex = index
        targetIndex = index
        dragOffset = 0f
        phase = RouteReorderPhase.Dragging
        // 手指在容器视口里的 Y：条目内容坐标减去当前滚动偏移。
        pointerViewportY = frozenTops[index] + localY - scrollState.value
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun dragBy(dy: Float) {
        if (phase != RouteReorderPhase.Dragging) return
        dragOffset += dy
        pointerViewportY += dy
        recomputeTarget()
    }

    /**
     * 自动滚动时内容被推走了多少，就把被拖的卡同样推多少，
     * 否则卡片会从手指下面「滑走」。
     */
    internal fun onAutoScroll(consumed: Float) {
        if (phase != RouteReorderPhase.Dragging || consumed == 0f) return
        dragOffset += consumed
        recomputeTarget()
    }

    internal fun scrollBy(delta: Float): Float = scrollState.dispatchRawDelta(delta)

    /** 松手：先滑到落点，动画结束才提交顺序。 */
    internal fun endDrag() {
        if (phase != RouteReorderPhase.Dragging) return
        val from = draggingIndex
        val to = targetIndex
        if (from !in items.indices || to !in items.indices) {
            cancelDrag()
            return
        }
        startSettle(from, to, dragOffset, finalOffset(from, to))
    }

    internal fun cancelDrag() {
        if (phase != RouteReorderPhase.Dragging) return
        startSettle(draggingIndex, draggingIndex, dragOffset, 0f)
    }

    /** 非拖拽卡片的让位位移；正值向下、负值向上。 */
    internal fun shiftFor(index: Int): Float {
        val from = draggingIndex
        val to = targetIndex
        if (phase == RouteReorderPhase.Idle || from < 0 || to < 0 || from == to) return 0f
        if (index == from || index !in items.indices) return 0f
        val gap = frozenHeights.getOrElse(from) { 0f } + spacingPx
        if (gap <= 0f) return 0f
        return when {
            from < to && index in (from + 1)..to -> -gap
            to < from && index in to..(from - 1) -> gap
            else -> 0f
        }
    }

    /**
     * 目标下标取「被拖卡片当前顶边」离哪个落点最近。
     *
     * 落点 top 按移动后的顺序算：往上落在 tops[to]；往下时下方卡片会让位，
     * 落点 = tops[to] + h[to] - h[from]。这样阈值只取决于相邻卡片的高度，
     * 不会因为「当前卡展开后很高」而把下滑的触发距离拉到一屏。
     */
    private fun recomputeTarget() {
        val from = draggingIndex
        if (from !in items.indices) {
            targetIndex = -1
            return
        }
        val currentTop = frozenTops[from] + dragOffset
        // 以当前目标为基准，只有明显更近的落点才换目标；否则临界处会来回闪。
        // 首次离开原位不设回滞，避免把「下滑要拖很远」的老问题又带回来。
        val current = if (targetIndex in items.indices) targetIndex else from
        val margin = if (current == from) 0f else hysteresisPx
        var best = current
        var bestDistance = if (current == from) {
            abs(dragOffset)
        } else {
            abs(currentTop - landingTop(from, current))
        }
        for (to in items.indices) {
            if (to == best) continue
            val landingTop = landingTop(from, to)
            val distance = abs(currentTop - landingTop)
            if (distance < bestDistance - margin) {
                best = to
                bestDistance = distance
            }
        }
        targetIndex = best
    }

    private fun landingTop(from: Int, to: Int): Float {
        if (to <= from) return frozenTops[to]
        // 下方落点：中间卡片集体上移，被拖卡片接在 to 这张卡的后面。
        return frozenTops[to] + frozenHeights[to] - frozenHeights[from]
    }

    private fun finalOffset(from: Int, to: Int): Float =
        landingTop(from, to) - frozenTops[from]

    private fun startSettle(from: Int, to: Int, startOffset: Float, endOffset: Float) {
        settleJob?.cancel()
        settleFrom = from
        settleTo = to
        settleStart = startOffset
        settleEnd = endOffset
        settleProgress = 0f
        phase = RouteReorderPhase.Settling
        settleJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            ) { value, _ ->
                settleProgress = value
            }
            commitSettle()
        }
    }

    private fun commitSettle() {
        val from = settleFrom
        val to = settleTo
        if (from in items.indices && to in items.indices && from != to) {
            val moved = items.removeAt(from)
            items.add(to, moved)
            onMove.value(from, to)
        }
        phase = RouteReorderPhase.Idle
        draggingIndex = -1
        targetIndex = -1
        dragOffset = 0f
        settleProgress = 0f
        settleFrom = -1
        settleTo = -1
    }
}

/**
 * 建立/复用一套排序状态。列表条目数量变化、主题切换都不会重置拖拽中的状态。
 *
 * @param tracks 当前路线列表（作为展示顺序的初始值；拖拽排序后的顺序由状态自己维护）
 * @param onMove 落位回调：`(from, to)`，to 为移动后的下标
 * @param spacing 卡片之间的垂直间距，必须与列表 `Arrangement.spacedBy` 一致
 * @param scrollState 列表的滚动状态（自动滚动用；视口高度直接读它，避免测到滚动内容高度）
 */
@Composable
internal fun rememberRouteReorderState(
    tracks: List<Track>,
    onMove: (Int, Int) -> Unit,
    spacing: Dp,
    scrollState: ScrollState,
): RouteReorderState {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentMove = rememberUpdatedState(onMove)
    val state = remember {
        RouteReorderState(currentMove, scrollState, haptics, scope).apply {
            replaceItems(tracks)
        }
    }
    state.spacingPx = with(density) { spacing.toPx() }
    state.hysteresisPx = with(density) { 14.dp.toPx() }
    LaunchedEffect(tracks) {
        state.replaceItems(tracks)
    }
    return state
}

/**
 * 列表容器：在拖到上下边缘时按帧自动滚动。
 * 加在 `verticalScroll` 所在的同一个 Column 上。
 */
@Composable
internal fun Modifier.routeReorderContainer(state: RouteReorderState): Modifier {
    val density = LocalDensity.current
    LaunchedEffect(state.phase) {
        if (state.phase != RouteReorderPhase.Dragging) return@LaunchedEffect
        val edge = with(density) { 72.dp.toPx() }
        val maxStep = with(density) { 14.dp.toPx() }
        while (true) {
            withFrameNanos { }
            if (state.phase != RouteReorderPhase.Dragging) break
            val y = state.pointerViewportY
            val viewport = state.viewportHeight
            if (viewport <= edge * 2f) continue
            val step = when {
                y < edge -> -maxStep * ((edge - y) / edge).coerceIn(0f, 1f)
                y > viewport - edge ->
                    maxStep * ((y - (viewport - edge)) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
            if (step == 0f) continue
            val consumed = state.scrollBy(step)
            if (consumed != 0f) state.onAutoScroll(consumed)
        }
    }
    return this
}

/**
 * 列表条目：长按拖拽 + 抬起 + 让位动画。
 * 加在每张路线卡片的最外层 Modifier 上，[index] 必须与当前展示顺序一致。
 */
@Composable
internal fun Modifier.routeReorderItem(
    state: RouteReorderState,
    index: Int,
): Modifier {
    val dragging = state.draggingIndex == index
    val phase = state.phase
    val shift by animateFloatAsState(
        targetValue = if (dragging || phase == RouteReorderPhase.Idle) {
            0f
        } else {
            state.shiftFor(index)
        },
        animationSpec = if (phase == RouteReorderPhase.Idle) {
            // 落位提交那一帧直接归零：同帧列表顺序也换好，视觉位置不变。
            // 用 tween 会从旧位移滑到 0，卡片反而会再飘一下。
            snap()
        } else {
            tween(durationMillis = 180, easing = FastOutSlowInEasing)
        },
        label = "routeReorderShift",
    )
    return this
        .onGloballyPositioned { coords ->
            // 拖拽/落位中卡片有 graphicsLayer 位移，测到的 top 不可信；只在静止时记录。
            if (state.phase == RouteReorderPhase.Idle) {
                state.onMeasured(
                    index = index,
                    top = coords.positionInParent().y,
                    height = coords.size.height.toFloat(),
                )
            }
        }
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            translationY = if (dragging) {
                state.visualOffset
            } else {
                // 落位提交的那一帧 phase 已回到 Idle，让位位移直接归零；
                // 同时列表顺序也换了，两个变化同帧抵消，不会闪。
                if (phase == RouteReorderPhase.Idle) 0f else shift
            }
            val scale = if (dragging) {
                if (phase == RouteReorderPhase.Settling) {
                    1.03f - 0.03f * state.settlingProgress
                } else {
                    1.03f
                }
            } else {
                1f
            }
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(state, index) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset -> state.startDrag(index, offset.y) },
                onDragCancel = { state.cancelDrag() },
                onDragEnd = { state.endDrag() },
                onDrag = { change, amount ->
                    change.consume()
                    state.dragBy(amount.y)
                },
            )
        }
}
