package com.ghostrun.editor.launcher

import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrayMenuPositionTest {

    private val work = Rectangle(0, 0, 1707, 912)
    private val size = Dimension(300, 356)

    @Test
    fun `托盘在右下角时菜单贴在锚点左上方`() {
        val pos = trayMenuPosition(Point(1600, 900), work, size)
        assertEquals(1324, pos.x)
        assertEquals(534, pos.y)
    }

    @Test
    fun `锚点靠右边缘时不超出工作区`() {
        val pos = trayMenuPosition(Point(1705, 900), work, size)
        assertTrue(pos.x + size.width <= work.width - 10)
        assertEquals(1397, pos.x)
    }

    @Test
    fun `锚点太靠上时菜单翻到锚点下方`() {
        val pos = trayMenuPosition(Point(800, 100), work, size)
        assertEquals(524, pos.x)
        assertEquals(110, pos.y)
    }

    @Test
    fun `副屏负坐标也落在该屏工作区内`() {
        val secondaryWork = Rectangle(-1920, 0, 1920, 1040)
        val pos = trayMenuPosition(Point(-100, 1030), secondaryWork, size)
        assertTrue(pos.x in -1910..(-1920 + 1920 - 300 - 10))
        assertTrue(pos.y in 10..(1040 - 356 - 10))
    }
}
