package com.ghostrun.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * 路径列表的长按拖拽排序（三套主题共用）。
 *
 * 为什么自己写而不是抬 LazyColumn + 三方库：
 * - 三套路径页都是 `Column + verticalScroll` 的普通卡片列表，不是 LazyColumn；
 *   换 Lazy 会打乱「当前路线展开动作行」的过渡与滚动位置记忆；
 * - 只依赖一组高度测量 + 结构位移，不引入新库，三套主题共用一套手感。
 *
 * 交互：长按卡片 → 触感反馈并抬起 → 上下拖动，其余卡片让出空位 → 松手落位。
 * 拖到列表顶/底附近会自动滚动（手指不动也会滚）。
 */
@Stable
internal class RouteReorderState(
    private val onMove: State<(Int, Int) -> Unit>,
    private val scrollState: ScrollState,
    private val haptics: HapticFeedback,
) {
    var itemCount by mutableIntStateOf(0)
        internal set
    var spacingPx by mutableFloatStateOf(0f)
        internal set

    var draggingIndex by mutableIntStateOf(-1)
        private set
    var targetIndex by mutableIntStateOf(-1)
        private set
    var dragOffset by mutableFloatStateOf(0f)
        private set

    var pointerViewportY by mutableFloatStateOf(0f)
        private set
    var viewportHeight by mutableFloatStateOf(0f)
        internal set

    private val heights = mutableStateMapOf<Int, Float>()
    private val tops = mutableStateMapOf<Int, Float>()

    internal fun onMeasured(index: Int, top: Float, height: Float) {
        tops[index] = top
        heights[index] = height
    }

    internal fun startDrag(index: Int, localY: Float) {
        if (itemCount <= 1) return
        draggingIndex = index
        targetIndex = index
        dragOffset = 0f
        // 手指在容器视口里的 Y：条目内容坐标减去当前滚动偏移。
        pointerViewportY = (tops[index] ?: 0f) + localY - scrollState.value
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun dragBy(dy: Float) {
        if (draggingIndex < 0) return
        dragOffset += dy
        pointerViewportY += dy
        recomputeTarget()
    }

    /**
     * 自动滚动时内容被推走了多少，就把被拖的卡同样推多少，
     * 否则卡片会从手指下面「滑走」。
     */
    internal fun onAutoScroll(consumed: Float) {
        if (draggingIndex < 0 || consumed == 0f) return
        dragOffset += consumed
        recomputeTarget()
    }

    internal fun scrollBy(delta: Float): Float = scrollState.dispatchRawDelta(delta)

    internal fun endDrag() {
        val from = draggingIndex
        val to = targetIndex
        val count = itemCount
        reset()
        if (from in 0 until count && to in 0 until count && from != to) {
            onMove.value(from, to)
        }
    }

    internal fun cancelDrag() = reset()

    /** 非拖拽卡片的让位位移；正值向下、负值向上。 */
    internal fun shiftFor(index: Int): Float {
        val from = draggingIndex
        val to = targetIndex
        if (from < 0 || to < 0 || from == to || index == from) return 0f
        val gap = (heights[from] ?: 0f) + spacingPx
        return when {
            from < to && index in (from + 1)..to -> -gap
            to < from && index in to..(from - 1) -> gap
            else -> 0f
        }
    }

    private fun recomputeTarget() {
        val from = draggingIndex
        if (from < 0) {
            targetIndex = -1
            return
        }
        val top = tops[from] ?: return
        val height = heights[from] ?: return
        // 用被拖卡片的中心去比较其余卡片的原始中心：不依赖让位动画，计算结果稳定。
        val center = top + dragOffset + height / 2f
        var slot = 0
        for (i in 0 until itemCount) {
            if (i == from) continue
            val otherTop = tops[i] ?: continue
            val otherHeight = heights[i] ?: continue
            if (otherTop + otherHeight / 2f < center) slot++
        }
        targetIndex = slot
    }

    private fun reset() {
        draggingIndex = -1
        targetIndex = -1
        dragOffset = 0f
    }
}

/**
 * 建立/复用一套排序状态。列表条目数量变化、主题切换都不会重置拖拽中的状态。
 *
 * @param itemCount 当前列表条目数
 * @param onMove 落位回调：`(from, to)`，to 为移动后的下标
 * @param spacing 卡片之间的垂直间距，必须与列表 `Arrangement.spacedBy` 一致
 * @param scrollState 列表的滚动状态（自动滚动用）
 */
@Composable
internal fun rememberRouteReorderState(
    itemCount: Int,
    onMove: (Int, Int) -> Unit,
    spacing: Dp,
    scrollState: ScrollState,
): RouteReorderState {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val currentMove = rememberUpdatedState(onMove)
    val state = remember {
        RouteReorderState(currentMove, scrollState, haptics)
    }
    state.itemCount = itemCount
    state.spacingPx = with(density) { spacing.toPx() }
    return state
}

/**
 * 列表容器：记录视口高度，并在拖到上下边缘时按帧自动滚动。
 * 加在 `verticalScroll` 所在的同一个 Column 上。
 */
@Composable
internal fun Modifier.routeReorderContainer(state: RouteReorderState): Modifier {
    val density = LocalDensity.current
    LaunchedEffect(state.draggingIndex) {
        if (state.draggingIndex < 0) return@LaunchedEffect
        val edge = with(density) { 72.dp.toPx() }
        val maxStep = with(density) { 14.dp.toPx() }
        while (true) {
            withFrameNanos { }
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
    return this.onSizeChanged { state.viewportHeight = it.height.toFloat() }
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
    val shift by animateFloatAsState(
        targetValue = if (dragging) 0f else state.shiftFor(index),
        animationSpec = tween(durationMillis = 180),
        label = "routeReorderShift",
    )
    return this
        .onGloballyPositioned { coords ->
            state.onMeasured(
                index = index,
                top = coords.positionInParent().y,
                height = coords.size.height.toFloat(),
            )
        }
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            translationY = if (dragging) state.dragOffset else shift
            val scale = if (dragging) 1.03f else 1f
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
