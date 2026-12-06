package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.averythin.world.sim.Structure
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Crop
import com.averythin.world.sim.Weather

enum class Icon {
    SELECT, AXE, PICK, BASKET, HAMMER, ZONE, ZONE_OFF, LOG, REMOVE, CANCEL, CLOSE, FOLLOW,
    BERRY, MEAL, WOOD, STONE, SUN, MOON, CLOUD, RAIN, STORM, SNOW,
    PAUSE, PLAY, FF, FFF, WALL, STONE_WALL, DOOR, FLOOR, BED, TABLE, STOOL, TORCH, STOVE, HEARTH, ROOM, CHECK, HEART, CROSS, PERSON,
    ORE, IRON, SAND, GLASS, GRAIN, TOBACCO, FLAX, CLOTH, ALE, CIGAR, CIGARETTE,
    WORKBENCH, FORGE, KILN, LOOM, BREWERY, RACK, FIELD, SHOVEL, ITEM, ORDERS,
    MEAT, HIDE, LEATHER, FUR, TANRACK, BOW, TOY, GAME, MUSIC, HUNT, STAIRS, LADDER, DIG_DOWN, LEVEL_UP, LEVEL_DOWN, COLONY, FLASK, LEAF, BULB, CRATE, ROOF, CHIMNEY, AIR, TOMBSTONE, GRAVE_CROSS, FLOWER, GRAVE_BORDER, MASON, SPADE, CART;

    companion object {
        fun forStructure(s: Structure): Icon = when (s) {
            Structure.WALL_WOOD -> WALL
            Structure.WALL_STONE -> STONE_WALL
            Structure.DOOR -> DOOR
            Structure.FLOOR -> FLOOR
            Structure.BED -> BED
            Structure.TABLE -> TABLE
            Structure.STOOL -> STOOL
            Structure.CRATE -> CRATE
            Structure.TORCH -> TORCH
            Structure.STAIRS -> STAIRS
            Structure.LADDER -> LADDER
            Structure.STOVE -> STOVE
            Structure.HEARTH -> HEARTH
            Structure.WORKBENCH -> WORKBENCH
            Structure.FORGE -> FORGE
            Structure.KILN -> KILN
            Structure.LOOM -> LOOM
            Structure.BREWERY -> BREWERY
            Structure.CURING_RACK -> RACK
            Structure.TANNING_RACK -> TANRACK
            Structure.RESEARCH_TABLE -> FLASK
            Structure.DRUG_STATION -> LEAF
            Structure.LAMP -> BULB
            Structure.CHIMNEY -> CHIMNEY
            Structure.MASON_BENCH -> MASON
            Structure.CART -> CART
        }
        fun forCarry(k: CarryKind): Icon = when (k) {
            CarryKind.FOOD -> BERRY; CarryKind.WOOD -> WOOD; CarryKind.STONE -> STONE; CarryKind.MEAL -> MEAL
            CarryKind.ORE -> ORE; CarryKind.IRON -> IRON; CarryKind.SAND -> SAND; CarryKind.GLASS -> GLASS
            CarryKind.GRAIN -> GRAIN; CarryKind.LEAF -> TOBACCO; CarryKind.FIBRE -> FLAX; CarryKind.CLOTH -> CLOTH
            CarryKind.ALE -> ALE; CarryKind.CIGAR -> CIGAR; CarryKind.CIGARETTE -> CIGARETTE
            CarryKind.MEAT -> MEAT; CarryKind.HIDE -> HIDE; CarryKind.PELT -> HIDE; CarryKind.LEATHER -> LEATHER; CarryKind.FUR -> FUR
            CarryKind.COAL -> ORE; CarryKind.GEM -> GLASS
            CarryKind.POPPY -> FLAX; CarryKind.LAUDANUM -> ALE
            CarryKind.COCA -> LEAF; CarryKind.HEMP -> LEAF; CarryKind.COCAINE -> SAND; CarryKind.HASHISH -> LEATHER
            CarryKind.GARBAGE -> ITEM
            CarryKind.TOMBSTONE -> TOMBSTONE; CarryKind.CROSS -> GRAVE_CROSS; CarryKind.FLOWERS -> FLOWER
            CarryKind.BORDER_WOOD -> GRAVE_BORDER; CarryKind.BORDER_STONE -> GRAVE_BORDER
            CarryKind.NONE -> MEAL
        }
        fun forCrop(c: Crop): Icon = when (c) { Crop.GRAIN -> GRAIN; Crop.TOBACCO -> TOBACCO; Crop.FLAX -> FLAX; Crop.ROOTS -> BERRY; Crop.POPPY -> FLAX; Crop.COCA -> LEAF; Crop.HEMP -> LEAF }
        fun forWeather(w: Weather, night: Boolean): Icon = when (w) {
            Weather.CLEAR -> if (night) MOON else SUN
            Weather.CLOUDY -> CLOUD
            Weather.RAIN -> RAIN
            Weather.STORM -> STORM
            Weather.SNOW -> SNOW
        }
    }
}

/** Draws simple, consistent glyphs. (cx, cy) centre, s = box size. */
object Icons {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val r = RectF()

    /** Switch off smoothing while the pixel-art layer is drawn, so edges stay crisp. */
    fun crisp(on: Boolean) { p.isAntiAlias = !on }

    private const val WOOD_C = 0xFFB07A45.toInt()
    private const val WOOD_D = 0xFF7A4E2D.toInt()
    private const val STONE_C = 0xFFA3A7AD.toInt()
    private const val BERRY_C = 0xFFE04563.toInt()
    private const val LEAF_C = 0xFF6CCB5F.toInt()
    private const val FIRE_C = 0xFFF2994A.toInt()

    private fun stroke(color: Int, w: Float) { p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = w }
    private fun fill(color: Int) { p.style = Paint.Style.FILL; p.color = color }

    fun draw(c: Canvas, icon: Icon, cx: Float, cy: Float, s: Float, color: Int) {
        val u = s / 24f   // design on a 24-unit grid
        fun X(v: Float) = cx + (v - 12f) * u
        fun Y(v: Float) = cy + (v - 12f) * u
        val sw = 2f * u
        when (icon) {
            Icon.SELECT -> {
                path.reset(); path.moveTo(X(6f), Y(3f)); path.lineTo(X(18f), Y(13f)); path.lineTo(X(12.5f), Y(14f))
                path.lineTo(X(15.5f), Y(20f)); path.lineTo(X(13f), Y(21f)); path.lineTo(X(10f), Y(15f)); path.lineTo(X(6f), Y(18.5f)); path.close()
                fill(color); c.drawPath(path, p)
            }
            Icon.AXE -> {
                stroke(color, sw * 1.1f); c.drawLine(X(6f), Y(20f), X(16f), Y(6f), p)
                path.reset(); path.moveTo(X(13f), Y(4f)); path.quadTo(X(21f), Y(4f), X(21f), Y(12f)); path.lineTo(X(15.5f), Y(9.5f)); path.close()
                fill(color); c.drawPath(path, p)
            }
            Icon.PICK -> {
                stroke(color, sw * 1.1f); c.drawLine(X(7f), Y(20f), X(16f), Y(8f), p)
                path.reset(); path.moveTo(X(5f), Y(8f)); path.quadTo(X(14f), Y(1f), X(22f), Y(9f)); stroke(color, sw * 1.4f); c.drawPath(path, p)
            }
            Icon.BASKET -> {
                stroke(color, sw); r.set(X(6f), Y(4f), X(18f), Y(16f)); c.drawArc(r, 180f, 180f, false, p)
                path.reset(); path.moveTo(X(3f), Y(10f)); path.lineTo(X(21f), Y(10f)); path.lineTo(X(18f), Y(20f)); path.lineTo(X(6f), Y(20f)); path.close()
                fill(color); c.drawPath(path, p)
                fill(BERRY_C); c.drawCircle(X(9f), Y(9f), 2f * u, p); c.drawCircle(X(13f), Y(8f), 2f * u, p)
            }
            Icon.HAMMER -> {
                stroke(color, sw * 1.2f); c.drawLine(X(7f), Y(20f), X(15f), Y(10f), p)
                c.save(); c.rotate(-40f, X(15f), Y(8f))
                fill(color); r.set(X(9f), Y(5.5f), X(21f), Y(10.5f)); c.drawRoundRect(r, u, u, p)
                c.restore()
            }
            Icon.ZONE, Icon.ZONE_OFF -> {
                stroke(color, sw); r.set(X(4f), Y(4f), X(20f), Y(20f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(color)
                for (gx in 0..1) for (gy in 0..1) { r.set(X(7f + gx * 6f), Y(7f + gy * 6f), X(11f + gx * 6f), Y(11f + gy * 6f)); c.drawRect(r, p) }
                if (icon == Icon.ZONE_OFF) { stroke(0xFFE05A4F.toInt(), sw * 1.2f); c.drawLine(X(3f), Y(21f), X(21f), Y(3f), p) }
            }
            Icon.LOG -> {
                stroke(color, sw); r.set(X(5f), Y(3f), X(19f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                c.drawLine(X(8.5f), Y(8f), X(15.5f), Y(8f), p); c.drawLine(X(8.5f), Y(12f), X(15.5f), Y(12f), p); c.drawLine(X(8.5f), Y(16f), X(13f), Y(16f), p)
            }
            Icon.REMOVE -> {
                stroke(color, sw); r.set(X(4f), Y(4f), X(20f), Y(20f)); c.drawRoundRect(r, 3 * u, 3 * u, p)
                c.drawLine(X(8.5f), Y(8.5f), X(15.5f), Y(15.5f), p); c.drawLine(X(15.5f), Y(8.5f), X(8.5f), Y(15.5f), p)
            }
            Icon.CANCEL -> {
                stroke(color, sw); c.drawCircle(cx, cy, 8.5f * u, p); c.drawLine(X(6f), Y(18f), X(18f), Y(6f), p)
            }
            Icon.CLOSE -> { stroke(color, sw); c.drawLine(X(6f), Y(6f), X(18f), Y(18f), p); c.drawLine(X(18f), Y(6f), X(6f), Y(18f), p) }
            Icon.FOLLOW -> {
                stroke(color, sw); c.drawCircle(cx, cy, 6.5f * u, p)
                c.drawLine(X(12f), Y(2f), X(12f), Y(6f), p); c.drawLine(X(12f), Y(18f), X(12f), Y(22f), p)
                c.drawLine(X(2f), Y(12f), X(6f), Y(12f), p); c.drawLine(X(18f), Y(12f), X(22f), Y(12f), p)
                fill(color); c.drawCircle(cx, cy, 2f * u, p)
            }
            Icon.BERRY -> {
                fill(LEAF_C); path.reset(); path.moveTo(X(12f), Y(7f)); path.quadTo(X(15f), Y(2f), X(20f), Y(4f)); path.quadTo(X(17f), Y(9f), X(12f), Y(7f)); c.drawPath(path, p)
                fill(BERRY_C); c.drawCircle(X(8.5f), Y(13f), 4f * u, p); c.drawCircle(X(15.5f), Y(13f), 4f * u, p); c.drawCircle(X(12f), Y(18.5f), 4f * u, p)
            }
            Icon.MEAL -> {
                stroke(0xFFE6E0D4.toInt(), sw * 0.8f)
                c.drawLine(X(9f), Y(3f), X(9f), Y(8f), p); c.drawLine(X(13f), Y(2f), X(13f), Y(8f), p)
                fill(0xFFD9A066.toInt()); r.set(X(3f), Y(5f), X(21f), Y(21f)); c.drawArc(r, 0f, 180f, true, p)
                fill(0xFFF2D49B.toInt()); r.set(X(3f), Y(11.5f), X(21f), Y(14.5f)); c.drawOval(r, p)
            }
            Icon.WOOD -> {
                fill(WOOD_C); r.set(X(3f), Y(8f), X(19f), Y(16f)); c.drawRoundRect(r, 4 * u, 4 * u, p)
                fill(WOOD_D); c.drawCircle(X(18f), Y(12f), 4f * u, p)
                stroke(WOOD_C, u); c.drawCircle(X(18f), Y(12f), 2f * u, p)
            }
            Icon.STONE -> {
                fill(STONE_C); path.reset(); path.moveTo(X(4f), Y(17f)); path.lineTo(X(7f), Y(8f)); path.lineTo(X(14f), Y(5f)); path.lineTo(X(20f), Y(10f))
                path.lineTo(X(20f), Y(18f)); path.close(); c.drawPath(path, p)
                fill(0x33FFFFFF); c.drawCircle(X(10f), Y(10f), 2.5f * u, p)
            }
            Icon.SUN -> {
                fill(0xFFFFD166.toInt()); c.drawCircle(cx, cy, 5f * u, p)
                stroke(0xFFFFD166.toInt(), sw * 0.8f)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    c.drawLine(cx + (Math.cos(a) * 8 * u).toFloat(), cy + (Math.sin(a) * 8 * u).toFloat(), cx + (Math.cos(a) * 10.5 * u).toFloat(), cy + (Math.sin(a) * 10.5 * u).toFloat(), p)
                }
            }
            Icon.MOON -> {
                path.reset(); path.addCircle(cx, cy, 8f * u, Path.Direction.CW)
                val cut = Path(); cut.addCircle(X(16f), Y(9f), 7f * u, Path.Direction.CW)
                path.op(cut, Path.Op.DIFFERENCE)
                fill(0xFFDCE3F5.toInt()); c.drawPath(path, p)
            }
            Icon.CLOUD, Icon.RAIN, Icon.STORM, Icon.SNOW -> {
                fill(0xFFC9D1DB.toInt())
                c.drawCircle(X(8f), Y(11f), 4.5f * u, p); c.drawCircle(X(14f), Y(9f), 5.5f * u, p); c.drawCircle(X(18f), Y(12f), 3.5f * u, p)
                r.set(X(4f), Y(11f), X(21f), Y(15.5f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                when (icon) {
                    Icon.RAIN -> { stroke(0xFF7FB2F0.toInt(), sw * 0.8f); for (k in 0..2) c.drawLine(X(8f + k * 4f), Y(18f), X(7f + k * 4f), Y(21f), p) }
                    Icon.STORM -> {
                        fill(0xFFFFD166.toInt()); path.reset(); path.moveTo(X(13f), Y(15f)); path.lineTo(X(9f), Y(20f)); path.lineTo(X(12f), Y(20f))
                        path.lineTo(X(10f), Y(24f)); path.lineTo(X(16f), Y(18f)); path.lineTo(X(13f), Y(18f)); path.close(); c.drawPath(path, p)
                    }
                    Icon.SNOW -> { fill(0xFFFFFFFF.toInt()); for (k in 0..2) c.drawCircle(X(8f + k * 4f), Y(19.5f + (k % 2) * 2f), 1.3f * u, p) }
                    else -> {}
                }
            }
            Icon.PAUSE -> { fill(color); r.set(X(6f), Y(5f), X(10f), Y(19f)); c.drawRoundRect(r, u, u, p); r.set(X(14f), Y(5f), X(18f), Y(19f)); c.drawRoundRect(r, u, u, p) }
            Icon.PLAY, Icon.FF, Icon.FFF -> {
                val n = when (icon) { Icon.PLAY -> 1; Icon.FF -> 2; else -> 3 }
                val w = 14f / n
                fill(color)
                for (k in 0 until n) {
                    val x0 = 12f - n * w / 2f + k * w
                    path.reset(); path.moveTo(X(x0), Y(6f)); path.lineTo(X(x0 + w + 1f), Y(12f)); path.lineTo(X(x0), Y(18f)); path.close(); c.drawPath(path, p)
                }
            }
            Icon.WALL, Icon.STONE_WALL -> {
                val base = if (icon == Icon.WALL) WOOD_C else STONE_C
                fill(base); r.set(X(3f), Y(5f), X(21f), Y(19f)); c.drawRoundRect(r, u, u, p)
                stroke(0x55000000, u)
                c.drawLine(X(3f), Y(9.7f), X(21f), Y(9.7f), p); c.drawLine(X(3f), Y(14.3f), X(21f), Y(14.3f), p)
                if (icon == Icon.STONE_WALL) { c.drawLine(X(10f), Y(5f), X(10f), Y(9.7f), p); c.drawLine(X(15f), Y(9.7f), X(15f), Y(14.3f), p); c.drawLine(X(8f), Y(14.3f), X(8f), Y(19f), p) }
            }
            Icon.DOOR -> {
                fill(WOOD_D); r.set(X(6f), Y(3f), X(18f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(WOOD_C); r.set(X(8f), Y(5f), X(16f), Y(19f)); c.drawRoundRect(r, u, u, p)
                fill(0xFFFFD166.toInt()); c.drawCircle(X(14f), Y(12f), 1.2f * u, p)
            }
            Icon.FLOOR -> {
                fill(0xFFC4925C.toInt()); r.set(X(3f), Y(3f), X(21f), Y(21f)); c.drawRoundRect(r, u, u, p)
                stroke(0x44000000, u); for (k in 1..3) c.drawLine(X(3f), Y(3f + k * 4.5f), X(21f), Y(3f + k * 4.5f), p)
            }
            Icon.BED -> {
                fill(WOOD_D); r.set(X(5f), Y(2f), X(19f), Y(22f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFFF2F2F2.toInt()); r.set(X(7f), Y(4f), X(17f), Y(8f)); c.drawRoundRect(r, u, u, p)
                fill(0xFF5B8DD6.toInt()); r.set(X(6f), Y(9f), X(18f), Y(21f)); c.drawRoundRect(r, u, u, p)
            }
            Icon.TABLE -> {
                fill(WOOD_C); r.set(X(3f), Y(6f), X(21f), Y(10f)); c.drawRoundRect(r, u, u, p)
                stroke(WOOD_D, sw); c.drawLine(X(6f), Y(10f), X(6f), Y(19f), p); c.drawLine(X(18f), Y(10f), X(18f), Y(19f), p)
            }
            Icon.CRATE -> {
                fill(WOOD_C); r.set(X(3f), Y(6f), X(21f), Y(20f)); c.drawRoundRect(r, u, u, p)
                stroke(WOOD_D, sw); c.drawLine(X(3f), Y(11f), X(21f), Y(11f), p)
                c.drawLine(X(8f), Y(6f), X(8f), Y(20f), p); c.drawLine(X(16f), Y(6f), X(16f), Y(20f), p)
            }
            Icon.STOOL -> {
                fill(WOOD_C); r.set(X(6f), Y(7f), X(18f), Y(11f)); c.drawRoundRect(r, u, u, p)
                stroke(WOOD_D, sw); c.drawLine(X(8f), Y(11f), X(7f), Y(19f), p); c.drawLine(X(16f), Y(11f), X(17f), Y(19f), p)
            }
            Icon.TORCH -> {
                stroke(WOOD_D, sw * 1.4f); c.drawLine(X(12f), Y(22f), X(12f), Y(11f), p)
                fill(FIRE_C); path.reset(); path.moveTo(X(12f), Y(2f)); path.quadTo(X(18f), Y(8f), X(12f), Y(12f)); path.quadTo(X(6f), Y(8f), X(12f), Y(2f)); c.drawPath(path, p)
                fill(0xFFFFD166.toInt()); c.drawCircle(X(12f), Y(8.5f), 1.7f * u, p)
            }
            Icon.STOVE -> {
                fill(0xFF6E7378.toInt()); r.set(X(4f), Y(6f), X(20f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFF3B3F44.toInt()); r.set(X(7f), Y(12f), X(17f), Y(19f)); c.drawRoundRect(r, u, u, p)
                fill(FIRE_C); c.drawCircle(X(12f), Y(16f), 2.5f * u, p)
                stroke(0xFF3B3F44.toInt(), sw); c.drawLine(X(8f), Y(3f), X(8f), Y(6f), p)
            }
            Icon.HEARTH -> {
                fill(STONE_C); r.set(X(3f), Y(4f), X(21f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFF2B2F33.toInt()); r.set(X(7f), Y(10f), X(17f), Y(26f)); c.drawArc(r, 180f, 180f, true, p); r.set(X(7f), Y(18f), X(17f), Y(21f)); c.drawRect(r, p)
                fill(FIRE_C); c.drawCircle(X(12f), Y(18f), 3f * u, p); fill(0xFFFFD166.toInt()); c.drawCircle(X(12f), Y(18.5f), 1.5f * u, p)
            }
            Icon.ROOM -> {
                stroke(color, sw * 1.3f)
                path.reset(); path.moveTo(X(10f), Y(20f)); path.lineTo(X(4f), Y(20f)); path.lineTo(X(4f), Y(4f)); path.lineTo(X(20f), Y(4f)); path.lineTo(X(20f), Y(20f)); path.lineTo(X(14f), Y(20f))
                c.drawPath(path, p)
                fill(0x66C4925C); r.set(X(6f), Y(6f), X(18f), Y(18f)); c.drawRect(r, p)
            }
            Icon.ROOF -> {
                stroke(color, sw * 1.4f)
                path.reset(); path.moveTo(X(2.5f), Y(13f)); path.lineTo(X(12f), Y(5f)); path.lineTo(X(21.5f), Y(13f)); c.drawPath(path, p)
                path.reset(); path.moveTo(X(6f), Y(12f)); path.lineTo(X(6f), Y(19f)); path.lineTo(X(18f), Y(19f)); path.lineTo(X(18f), Y(12f)); c.drawPath(path, p)
            }
            Icon.CHECK -> { stroke(color, sw * 1.2f); path.reset(); path.moveTo(X(5f), Y(12.5f)); path.lineTo(X(10f), Y(17.5f)); path.lineTo(X(19f), Y(7f)); c.drawPath(path, p) }
            Icon.HEART -> {
                fill(color); path.reset(); path.moveTo(X(12f), Y(20f)); path.cubicTo(X(2f), Y(13f), X(4f), Y(4f), X(12f), Y(8f))
                path.cubicTo(X(20f), Y(4f), X(22f), Y(13f), X(12f), Y(20f)); c.drawPath(path, p)
            }
            Icon.CROSS -> { fill(color); r.set(X(9.5f), Y(4f), X(14.5f), Y(20f)); c.drawRect(r, p); r.set(X(4f), Y(9.5f), X(20f), Y(14.5f)); c.drawRect(r, p) }
            Icon.ORE -> {
                fill(0xFF7A6A5A.toInt()); path.reset(); path.moveTo(X(4f), Y(17f)); path.lineTo(X(6f), Y(8f)); path.lineTo(X(13f), Y(5f)); path.lineTo(X(20f), Y(10f)); path.lineTo(X(20f), Y(18f)); path.close(); c.drawPath(path, p)
                fill(0xFFE0A458.toInt()); c.drawCircle(X(10f), Y(11f), 2f * u, p); c.drawCircle(X(15f), Y(14f), 1.6f * u, p)
            }
            Icon.IRON -> {
                fill(0xFF9AA4AE.toInt()); r.set(X(3f), Y(9f), X(21f), Y(16f)); c.drawRoundRect(r, 1.5f * u, 1.5f * u, p)
                fill(0x55FFFFFF); r.set(X(5f), Y(10f), X(19f), Y(12f)); c.drawRect(r, p)
            }
            Icon.SAND -> {
                fill(0xFFE3D197.toInt()); path.reset(); path.moveTo(X(2f), Y(19f)); path.quadTo(X(12f), Y(4f), X(22f), Y(19f)); path.close(); c.drawPath(path, p)
                fill(0x33000000); c.drawCircle(X(12f), Y(16f), 1.2f * u, p); c.drawCircle(X(16f), Y(17f), 1f * u, p)
            }
            Icon.GLASS -> {
                fill(0x889AD7F2.toInt()); path.reset(); path.moveTo(X(5f), Y(4f)); path.lineTo(X(19f), Y(4f)); path.lineTo(X(15f), Y(20f)); path.lineTo(X(9f), Y(20f)); path.close(); c.drawPath(path, p)
                stroke(0xFFCFEFFF.toInt(), sw * 0.6f); c.drawPath(path, p)
            }
            Icon.GRAIN -> {
                stroke(0xFFC9A64B.toInt(), sw * 0.7f); c.drawLine(X(12f), Y(22f), X(12f), Y(5f), p)
                fill(0xFFE6C15A.toInt())
                for (k in 0..3) { r.set(X(8.5f), Y(4f + k * 4f), X(12f), Y(7.5f + k * 4f)); c.drawOval(r, p); r.set(X(12f), Y(4f + k * 4f), X(15.5f), Y(7.5f + k * 4f)); c.drawOval(r, p) }
            }
            Icon.TOBACCO -> {
                fill(0xFF7BA350.toInt()); path.reset(); path.moveTo(X(12f), Y(21f)); path.cubicTo(X(2f), Y(14f), X(5f), Y(4f), X(12f), Y(2f)); path.cubicTo(X(19f), Y(4f), X(22f), Y(14f), X(12f), Y(21f)); c.drawPath(path, p)
                stroke(0xFF4E7332.toInt(), sw * 0.6f); c.drawLine(X(12f), Y(20f), X(12f), Y(5f), p)
            }
            Icon.FLAX -> {
                stroke(0xFF6CA05A.toInt(), sw * 0.6f); c.drawLine(X(12f), Y(22f), X(12f), Y(8f), p); c.drawLine(X(12f), Y(18f), X(8f), Y(12f), p); c.drawLine(X(12f), Y(16f), X(16f), Y(10f), p)
                fill(0xFF7DA6F0.toInt()); c.drawCircle(X(12f), Y(6f), 3f * u, p); c.drawCircle(X(8f), Y(10f), 2.2f * u, p); c.drawCircle(X(16f), Y(8f), 2.2f * u, p)
            }
            Icon.CLOTH -> {
                fill(0xFFE8E2D0.toInt()); r.set(X(4f), Y(5f), X(20f), Y(19f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                stroke(0x33000000, u * 0.8f); for (k in 1..4) { c.drawLine(X(4f), Y(5f + k * 2.8f), X(20f), Y(5f + k * 2.8f), p); c.drawLine(X(4f + k * 3.2f), Y(5f), X(4f + k * 3.2f), Y(19f), p) }
            }
            Icon.ALE -> {
                fill(0xFFD59B3A.toInt()); r.set(X(5f), Y(7f), X(17f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFFFFF3CF.toInt()); r.set(X(4f), Y(3.5f), X(18f), Y(9f)); c.drawRoundRect(r, 3 * u, 3 * u, p)
                stroke(0xFFD59B3A.toInt(), sw); r.set(X(15f), Y(10f), X(21f), Y(17f)); c.drawArc(r, -90f, 180f, false, p)
            }
            Icon.CIGAR -> {
                fill(0xFF8A5A33.toInt()); c.save(); c.rotate(-25f, cx, cy); r.set(X(3f), Y(10f), X(19f), Y(14f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFFE05A4F.toInt()); r.set(X(14f), Y(10f), X(15.5f), Y(14f)); c.drawRect(r, p); fill(0xFFF2994A.toInt()); c.drawCircle(X(19.5f), Y(12f), 2f * u, p); c.restore()
            }
            Icon.CIGARETTE -> {
                fill(0xFFF2F2F2.toInt()); c.save(); c.rotate(-25f, cx, cy); r.set(X(3f), Y(11f), X(20f), Y(13.5f)); c.drawRoundRect(r, u, u, p)
                fill(0xFFE0A458.toInt()); r.set(X(3f), Y(11f), X(7f), Y(13.5f)); c.drawRect(r, p); fill(0xFFF2994A.toInt()); c.drawCircle(X(20.5f), Y(12.2f), 1.4f * u, p); c.restore()
            }
            Icon.WORKBENCH -> {
                fill(WOOD_C); r.set(X(2f), Y(8f), X(22f), Y(12f)); c.drawRoundRect(r, u, u, p)
                stroke(WOOD_D, sw); c.drawLine(X(5f), Y(12f), X(5f), Y(21f), p); c.drawLine(X(19f), Y(12f), X(19f), Y(21f), p)
                stroke(0xFF9AA4AE.toInt(), sw * 0.8f); c.drawLine(X(8f), Y(6f), X(14f), Y(6f), p); c.drawLine(X(14f), Y(3f), X(14f), Y(7f), p)
            }
            Icon.FORGE -> {
                fill(0xFF55595E.toInt()); r.set(X(3f), Y(10f), X(21f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                fill(0xFFF2994A.toInt()); r.set(X(6f), Y(12f), X(18f), Y(18f)); c.drawRoundRect(r, u, u, p); fill(0xFFFFD166.toInt()); r.set(X(9f), Y(14f), X(15f), Y(18f)); c.drawRoundRect(r, u, u, p)
                fill(0xFF9AA4AE.toInt()); r.set(X(5f), Y(5f), X(19f), Y(9f)); c.drawRoundRect(r, u, u, p); path.reset(); path.moveTo(X(19f), Y(6f)); path.lineTo(X(22f), Y(7f)); path.lineTo(X(19f), Y(8.5f)); path.close(); c.drawPath(path, p)
            }
            Icon.KILN -> {
                fill(0xFFB4694A.toInt()); r.set(X(4f), Y(8f), X(20f), Y(21f)); c.drawRoundRect(r, 3 * u, 3 * u, p); r.set(X(4f), Y(3f), X(20f), Y(15f)); c.drawArc(r, 180f, 180f, true, p)
                fill(0xFF2B2F33.toInt()); r.set(X(8f), Y(13f), X(16f), Y(21f)); c.drawRoundRect(r, 3 * u, 3 * u, p); fill(0xFFF2994A.toInt()); c.drawCircle(X(12f), Y(18f), 2.4f * u, p)
            }
            Icon.LOOM -> {
                stroke(WOOD_D, sw); r.set(X(4f), Y(3f), X(20f), Y(21f)); c.drawRect(r, p)
                stroke(0xFFE8E2D0.toInt(), sw * 0.5f); for (k in 0..5) c.drawLine(X(7f + k * 2f), Y(4f), X(7f + k * 2f), Y(20f), p)
                fill(0xFF5B8DD6.toInt()); r.set(X(6f), Y(11f), X(18f), Y(14f)); c.drawRect(r, p)
            }
            Icon.BREWERY -> {
                fill(WOOD_C); r.set(X(4f), Y(5f), X(20f), Y(21f)); c.drawRoundRect(r, 5 * u, 5 * u, p)
                stroke(0xFF55595E.toInt(), sw * 0.8f); c.drawLine(X(4.3f), Y(10f), X(19.7f), Y(10f), p); c.drawLine(X(4.3f), Y(16f), X(19.7f), Y(16f), p)
                fill(0xFFD59B3A.toInt()); c.drawCircle(X(12f), Y(13f), 2f * u, p)
            }
            Icon.RACK -> {
                stroke(WOOD_D, sw); c.drawLine(X(4f), Y(4f), X(4f), Y(21f), p); c.drawLine(X(20f), Y(4f), X(20f), Y(21f), p)
                c.drawLine(X(4f), Y(5f), X(20f), Y(5f), p); c.drawLine(X(4f), Y(13f), X(20f), Y(13f), p)
                fill(0xFF7BA350.toInt()); for (k in 0..3) { r.set(X(6f + k * 3.6f), Y(6f), X(8.4f + k * 3.6f), Y(12f)); c.drawOval(r, p) }
            }
            Icon.FIELD -> {
                fill(0xFF7A5A3A.toInt()); r.set(X(3f), Y(4f), X(21f), Y(20f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                stroke(0xFF5E432A.toInt(), sw * 0.7f); for (k in 1..3) c.drawLine(X(3f), Y(4f + k * 4f), X(21f), Y(4f + k * 4f), p)
                stroke(0xFF6CCB5F.toInt(), sw * 0.8f); for (k in 0..2) { c.drawLine(X(6f + k * 6f), Y(10f), X(6f + k * 6f), Y(14f), p) }
            }
            Icon.SHOVEL -> {
                stroke(WOOD_D, sw * 1.1f); c.drawLine(X(8f), Y(5f), X(16f), Y(15f), p)
                fill(0xFF9AA4AE.toInt()); path.reset(); path.moveTo(X(14f), Y(14f)); path.lineTo(X(19f), Y(12f)); path.lineTo(X(21f), Y(19f)); path.lineTo(X(15f), Y(21f)); path.close(); c.drawPath(path, p)
            }
            Icon.ITEM -> {
                fill(color); path.reset(); path.moveTo(X(12f), Y(3f)); path.lineTo(X(15f), Y(9f)); path.lineTo(X(21f), Y(10f)); path.lineTo(X(16.5f), Y(14.5f)); path.lineTo(X(17.5f), Y(21f))
                path.lineTo(X(12f), Y(18f)); path.lineTo(X(6.5f), Y(21f)); path.lineTo(X(7.5f), Y(14.5f)); path.lineTo(X(3f), Y(10f)); path.lineTo(X(9f), Y(9f)); path.close(); c.drawPath(path, p)
            }
            Icon.ORDERS -> {
                stroke(color, sw); r.set(X(5f), Y(3f), X(19f), Y(21f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                c.drawLine(X(8.5f), Y(8f), X(15.5f), Y(8f), p); c.drawLine(X(8.5f), Y(12f), X(15.5f), Y(12f), p)
                fill(color); path.reset(); path.moveTo(X(8.5f), Y(15.5f)); path.lineTo(X(11f), Y(18f)); path.lineTo(X(15.5f), Y(14.5f)); stroke(color, sw); c.drawPath(path, p)
            }
            Icon.MEAT -> {
                fill(0xFFC9585A.toInt()); r.set(X(4f), Y(5f), X(16f), Y(17f)); c.drawOval(r, p)
                fill(0xFFE48A87.toInt()); r.set(X(6.5f), Y(7f), X(11f), Y(11f)); c.drawOval(r, p)
                stroke(0xFFEFE6D2.toInt(), sw * 1.3f); c.drawLine(X(14f), Y(15f), X(20f), Y(21f), p)
                fill(0xFFEFE6D2.toInt()); c.drawCircle(X(19f), Y(19f), 2.4f * u, p); c.drawCircle(X(21f), Y(21f), 2.1f * u, p)
            }
            Icon.HIDE -> {
                fill(0xFFB58B5C.toInt()); path.reset(); path.moveTo(X(5f), Y(5f)); path.lineTo(X(10f), Y(7f)); path.lineTo(X(14f), Y(7f)); path.lineTo(X(19f), Y(5f))
                path.lineTo(X(21f), Y(10f)); path.lineTo(X(17f), Y(13f)); path.lineTo(X(19f), Y(20f)); path.lineTo(X(14f), Y(17f)); path.lineTo(X(10f), Y(17f))
                path.lineTo(X(5f), Y(20f)); path.lineTo(X(7f), Y(13f)); path.lineTo(X(3f), Y(10f)); path.close(); c.drawPath(path, p)
                stroke(0xFF8A6540.toInt(), sw * 0.6f); c.drawLine(X(9f), Y(11f), X(15f), Y(11f), p)
            }
            Icon.LEATHER -> {
                fill(0xFF8A5A33.toInt()); r.set(X(4f), Y(6f), X(20f), Y(18f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                stroke(0xFFD9B58A.toInt(), sw * 0.6f); r.set(X(6f), Y(8f), X(18f), Y(16f)); c.drawRoundRect(r, 1.5f * u, 1.5f * u, p)
            }
            Icon.FUR -> {
                fill(0xFFCDBFAE.toInt()); path.reset(); path.moveTo(X(4f), Y(10f))
                for (k in 0..4) path.quadTo(X(4f + k * 4f + 1f), Y(4f), X(4f + (k + 1) * 4f), Y(8f))
                path.lineTo(X(20f), Y(17f)); for (k in 4 downTo 0) path.quadTo(X(4f + k * 4f + 3f), Y(22f), X(4f + k * 4f), Y(17f))
                path.close(); c.drawPath(path, p)
            }
            Icon.TANRACK -> {
                stroke(WOOD_D, sw); c.drawLine(X(4f), Y(3f), X(4f), Y(21f), p); c.drawLine(X(20f), Y(3f), X(20f), Y(21f), p)
                c.drawLine(X(4f), Y(4f), X(20f), Y(4f), p); c.drawLine(X(4f), Y(20f), X(20f), Y(20f), p)
                fill(0xFFB58B5C.toInt()); r.set(X(7f), Y(7f), X(17f), Y(17f)); c.drawRoundRect(r, 2 * u, 2 * u, p)
                stroke(0xFF8A6540.toInt(), sw * 0.5f); c.drawLine(X(4f), Y(4f), X(7f), Y(7f), p); c.drawLine(X(20f), Y(4f), X(17f), Y(7f), p); c.drawLine(X(4f), Y(20f), X(7f), Y(17f), p); c.drawLine(X(20f), Y(20f), X(17f), Y(17f), p)
            }
            Icon.BOW -> {
                stroke(WOOD_C, sw * 1.2f); r.set(X(-2f), Y(3f), X(14f), Y(21f)); c.drawArc(r, -80f, 160f, false, p)
                stroke(color, sw * 0.5f); c.drawLine(X(11.5f), Y(4.5f), X(11.5f), Y(19.5f), p)
                stroke(color, sw * 0.8f); c.drawLine(X(6f), Y(12f), X(21f), Y(12f), p); c.drawLine(X(21f), Y(12f), X(18f), Y(9.5f), p); c.drawLine(X(21f), Y(12f), X(18f), Y(14.5f), p)
            }
            Icon.TOY -> {
                fill(0xFFD9674C.toInt()); c.drawCircle(cx, cy, 8f * u, p)
                stroke(0xFFF4E3C4.toInt(), sw * 0.7f); r.set(X(4f), Y(4f), X(20f), Y(20f)); c.drawArc(r, 200f, 120f, false, p)
                c.drawLine(X(4.5f), Y(12f), X(19.5f), Y(12f), p)
            }
            Icon.GAME -> {
                fill(0xFFB58B5C.toInt()); r.set(X(3f), Y(3f), X(21f), Y(21f)); c.drawRoundRect(r, 1.5f * u, 1.5f * u, p)
                fill(0xFFE4CFA5.toInt())
                for (a in 0..2) for (b in 0..2) if ((a + b) % 2 == 0) { r.set(X(5f + a * 4.7f), Y(5f + b * 4.7f), X(9.7f + a * 4.7f), Y(9.7f + b * 4.7f)); c.drawRect(r, p) }
                fill(0xFF3A3028.toInt()); c.drawCircle(X(7.3f), Y(7.3f), 1.5f * u, p)
            }
            Icon.MUSIC -> {
                fill(color); c.drawCircle(X(8f), Y(17f), 3.2f * u, p); c.drawCircle(X(17f), Y(15f), 3.2f * u, p)
                stroke(color, sw * 0.9f); c.drawLine(X(11f), Y(17f), X(11f), Y(4f), p); c.drawLine(X(20f), Y(15f), X(20f), Y(3f), p); c.drawLine(X(11f), Y(4f), X(20f), Y(3f), p)
            }
            Icon.HUNT -> {
                stroke(color, sw); c.drawCircle(cx, cy, 7f * u, p); c.drawCircle(cx, cy, 2f * u, p)
                c.drawLine(X(12f), Y(2f), X(12f), Y(7f), p); c.drawLine(X(12f), Y(17f), X(12f), Y(22f), p)
                c.drawLine(X(2f), Y(12f), X(7f), Y(12f), p); c.drawLine(X(17f), Y(12f), X(22f), Y(12f), p)
            }
            Icon.AIR -> {
                stroke(color, sw * 1.2f)
                path.reset(); path.moveTo(X(3f), Y(9f)); path.cubicTo(X(9f), Y(4f), X(13f), Y(12f), X(18f), Y(7f)); c.drawPath(path, p)
                path.reset(); path.moveTo(X(3f), Y(14f)); path.cubicTo(X(8f), Y(10f), X(14f), Y(17f), X(21f), Y(12f)); c.drawPath(path, p)
                path.reset(); path.moveTo(X(5f), Y(19f)); path.cubicTo(X(10f), Y(15f), X(14f), Y(21f), X(19f), Y(17f)); c.drawPath(path, p)
            }
            Icon.TOMBSTONE -> {
                fill(color)
                path.reset(); path.moveTo(X(6f), Y(21f)); path.lineTo(X(6f), Y(10f)); path.cubicTo(X(6f), Y(2f), X(18f), Y(2f), X(18f), Y(10f)); path.lineTo(X(18f), Y(21f)); path.close(); c.drawPath(path, p)
                stroke(0xFF000000.toInt() and 0x55FFFFFF, sw * 0.7f); c.drawLine(X(12f), Y(7f), X(12f), Y(14f), p); c.drawLine(X(9f), Y(10f), X(15f), Y(10f), p)
            }
            Icon.GRAVE_CROSS -> {
                fill(color); r.set(X(10.5f), Y(3f), X(13.5f), Y(21f)); c.drawRect(r, p); r.set(X(5f), Y(8f), X(19f), Y(11f)); c.drawRect(r, p)
            }
            Icon.FLOWER -> {
                stroke(color, sw * 0.8f); c.drawLine(X(12f), Y(13f), X(12f), Y(21f), p)
                fill(color); for (k in 0 until 5) { val a = k * 1.2566f; c.drawCircle(X(12f + 4f * kotlin.math.cos(a)), Y(8f + 4f * kotlin.math.sin(a)), 2.4f * u, p) }
                fill(0xFFF2C94C.toInt()); c.drawCircle(X(12f), Y(8f), 2f * u, p)
            }
            Icon.GRAVE_BORDER -> {
                stroke(color, sw); r.set(X(4f), Y(5f), X(20f), Y(19f)); c.drawRect(r, p)
                fill(color); for (k in 0 until 3) c.drawCircle(X(4f + k * 8f), Y(5f), 1.6f * u, p)
            }
            Icon.MASON -> {
                fill(color); r.set(X(3f), Y(11f), X(21f), Y(14f)); c.drawRect(r, p)
                r.set(X(5f), Y(14f), X(8f), Y(21f)); c.drawRect(r, p); r.set(X(16f), Y(14f), X(19f), Y(21f)); c.drawRect(r, p)
                fill(0xFFB8B8B8.toInt()); r.set(X(8f), Y(6f), X(16f), Y(11f)); c.drawRect(r, p)
            }
            Icon.SPADE -> {
                stroke(color, sw); c.drawLine(X(12f), Y(2f), X(12f), Y(14f), p); c.drawLine(X(9f), Y(3f), X(15f), Y(3f), p)
                fill(color); path.reset(); path.moveTo(X(7f), Y(14f)); path.lineTo(X(17f), Y(14f)); path.lineTo(X(12f), Y(22f)); path.close(); c.drawPath(path, p)
            }
            Icon.CART -> {
                fill(color); r.set(X(3f), Y(8f), X(18f), Y(14f)); c.drawRect(r, p)
                stroke(color, sw); c.drawLine(X(18f), Y(10f), X(22f), Y(7f), p)
                c.drawCircle(X(7f), Y(18f), 3f * u, p); c.drawCircle(X(15f), Y(18f), 3f * u, p)
            }
            Icon.CHIMNEY -> {
                fill(color)
                r.set(X(8f), Y(7f), X(16f), Y(21f)); c.drawRect(r, p)
                r.set(X(6f), Y(4f), X(18f), Y(7f)); c.drawRect(r, p)
                stroke(color, sw * 0.8f); c.drawLine(X(10f), Y(2f), X(11f), Y(0.5f), p); c.drawLine(X(14f), Y(2f), X(15f), Y(0.5f), p)
            }
            Icon.STAIRS -> {
                fill(color)
                for (k in 0 until 4) { r.set(X(3f + k * 4.5f), Y(18f - k * 4.5f), X(21f), Y(21f - k * 4.5f)); c.drawRect(r, p) }
            }
            Icon.LADDER -> {
                stroke(color, sw); c.drawLine(X(8f), Y(3f), X(8f), Y(21f), p); c.drawLine(X(16f), Y(3f), X(16f), Y(21f), p)
                for (k in 0 until 4) c.drawLine(X(8f), Y(6f + k * 4.2f), X(16f), Y(6f + k * 4.2f), p)
            }
            Icon.DIG_DOWN -> {
                stroke(color, sw * 1.1f); c.drawLine(X(12f), Y(3f), X(12f), Y(16f), p)
                path.reset(); path.moveTo(X(6f), Y(11f)); path.lineTo(X(12f), Y(18f)); path.lineTo(X(18f), Y(11f)); c.drawPath(path, p)
                c.drawLine(X(4f), Y(21f), X(20f), Y(21f), p)
            }
            Icon.LEVEL_UP -> {
                stroke(color, sw * 1.2f); path.reset(); path.moveTo(X(5f), Y(15f)); path.lineTo(X(12f), Y(7f)); path.lineTo(X(19f), Y(15f)); c.drawPath(path, p)
            }
            Icon.LEVEL_DOWN -> {
                stroke(color, sw * 1.2f); path.reset(); path.moveTo(X(5f), Y(9f)); path.lineTo(X(12f), Y(17f)); path.lineTo(X(19f), Y(9f)); c.drawPath(path, p)
            }
            Icon.COLONY -> {
                fill(color)
                c.drawCircle(X(8f), Y(8f), 3f * u, p); r.set(X(3f), Y(12.5f), X(13f), Y(21f)); c.drawRoundRect(r, 4 * u, 4 * u, p)
                c.drawCircle(X(16.5f), Y(10f), 2.4f * u, p); r.set(X(12.5f), Y(13.5f), X(21f), Y(21f)); c.drawRoundRect(r, 3.5f * u, 3.5f * u, p)
                r.set(X(5.5f), Y(2.2f), X(10.5f), Y(3.6f)); c.drawRect(r, p)
            }
            Icon.FLASK -> {
                stroke(color, sw); r.set(X(10f), Y(3f), X(14f), Y(4f)); c.drawRect(r, p)
                path.reset(); path.moveTo(X(10.5f), Y(4f)); path.lineTo(X(10.5f), Y(10f)); path.lineTo(X(4.5f), Y(19f)); path.lineTo(X(4.5f), Y(21f)); path.lineTo(X(19.5f), Y(21f)); path.lineTo(X(19.5f), Y(19f)); path.lineTo(X(13.5f), Y(10f)); path.lineTo(X(13.5f), Y(4f)); c.drawPath(path, p)
                fill(0xFF6CCB8F.toInt()); path.reset(); path.moveTo(X(7.5f), Y(15f)); path.lineTo(X(16.5f), Y(15f)); path.lineTo(X(19f), Y(19.5f)); path.lineTo(X(5f), Y(19.5f)); path.close(); c.drawPath(path, p)
            }
            Icon.LEAF -> {
                fill(0xFF6FAE4E.toInt()); path.reset(); path.moveTo(X(4f), Y(20f)); path.cubicTo(X(2f), Y(8f), X(12f), Y(3f), X(21f), Y(3f)); path.cubicTo(X(21f), Y(13f), X(16f), Y(21f), X(4f), Y(20f)); path.close(); c.drawPath(path, p)
                stroke(0xFF2F5B2A.toInt(), sw * 0.7f); c.drawLine(X(4f), Y(20f), X(15f), Y(9f), p)
            }
            Icon.BULB -> {
                fill(0xFFFFE08A.toInt()); c.drawCircle(X(12f), Y(9.5f), 6f * u, p)
                fill(0xFF9AA4AE.toInt()); r.set(X(8.5f), Y(16f), X(15.5f), Y(21f)); c.drawRoundRect(r, u, u, p)
                stroke(0xFFB8860B.toInt(), sw * 0.6f); c.drawLine(X(10f), Y(10f), X(12f), Y(13f), p); c.drawLine(X(12f), Y(13f), X(14f), Y(10f), p)
            }
            Icon.PERSON -> { fill(color); c.drawCircle(cx, Y(7.5f), 4f * u, p); r.set(X(5f), Y(13f), X(19f), Y(25f)); c.drawRoundRect(r, 6 * u, 6 * u, p) }
        }
    }
}

/** A tappable icon with an optional caption, used for the dock, trays and toggles. */
class IconButton(context: Context, var icon: Icon, var caption: String = "", var active: Boolean = false, val sizeDp: Float = 44f) : View(context) {
    var tint = Palette.TEXT
    var activeColor = Palette.ACCENT
    var badge: String? = null
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rr = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var w = context.dpi(sizeDp + (if (caption.isNotEmpty()) 12f else 0f))
        if (Platform.desktop && caption.isNotEmpty()) {   // room for the whole word
            txt.typeface = Fonts.caps; txt.textSize = context.dp(8.5f)
            w = maxOf(w, (txt.measureText(caption.uppercase()) + context.dp(8f)).toInt())
        }
        val h = context.dpi(sizeDp + (if (caption.isNotEmpty()) 14f else 0f))
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val box = context.dp(sizeDp)
        val cx = width / 2f
        val cy = box / 2f + context.dp(2f)
        if (active) {
            bg.color = activeColor
            rr.set(cx - box / 2f + context.dp(3f), cy - box / 2f + context.dp(1f), cx + box / 2f - context.dp(3f), cy + box / 2f - context.dp(3f))
            Pixel.box(canvas, rr, activeColor, activeColor, context.dp(2.5f), bevel = false)
        }
        Icons.draw(canvas, icon, cx, cy - context.dp(1f), box * 0.52f, if (active) 0xFF1A1C2C.toInt() else tint)
        if (caption.isNotEmpty()) {
            txt.typeface = Fonts.caps
            txt.textSize = context.dp(8.5f)
            txt.color = if (active) activeColor else Palette.TEXT_DIM
            canvas.drawText(caption.uppercase(), cx, height - context.dp(3f), txt)
        }
        badge?.let {
            bg.color = Palette.BAD
            val bx = cx + box * 0.3f; val by = context.dp(8f)
            canvas.drawRect(bx - context.dp(7f), by - context.dp(7f), bx + context.dp(7f), by + context.dp(7f), bg)
            txt.textSize = context.dp(9f); txt.color = 0xFFFFFFFF.toInt()
            canvas.drawText(it, bx, by + context.dp(3f), txt)
        }
    }
}
