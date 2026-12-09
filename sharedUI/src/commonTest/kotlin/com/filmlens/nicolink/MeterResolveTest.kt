package com.filmlens.nicolink

import com.filmlens.nicolink.film.METER_VALUES
import com.filmlens.nicolink.film.meterChoiceIndex
import com.filmlens.nicolink.film.normalizeMeter
import com.filmlens.nicolink.film.resolveMeter
import com.filmlens.nicolink.film.setMeter
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 测光三态语义锁：方法名=用户显式选择；空方法 + auto_exposure=false=用户显式关闭；
 * 两者都没有=未指定，由源类型决定（RAW 默认平衡，JPG 关闭）。
 * UI 面板与引擎共用 resolveMeter / normalizeMeter，这里保证两者不会漂移。
 */
class MeterResolveTest {

    @Test
    fun `未指定时 RAW 默认平衡，JPG 关闭`() {
        assertEquals("balanced", resolveMeter(mapOf("auto_exposure_method" to ""), isRaw = true))
        assertEquals("", resolveMeter(mapOf("auto_exposure_method" to ""), isRaw = false))
        // 键缺失等同于空串
        assertEquals("balanced", resolveMeter(emptyMap(), isRaw = true))
        assertEquals("", resolveMeter(emptyMap(), isRaw = false))
    }

    @Test
    fun `显式关闭任何源都不测光`() {
        val off = mapOf<String, Any>("auto_exposure_method" to "", "auto_exposure" to false)
        assertEquals("", resolveMeter(off, isRaw = true))
        assertEquals("", resolveMeter(off, isRaw = false))
        // 用户关掉的测光不能被 RAW 默认值偷偷打开
        val offNoFlag = mapOf<String, Any>("auto_exposure_method" to "")
        assertEquals("balanced", resolveMeter(offNoFlag, isRaw = true))
    }

    @Test
    fun `显式方法原样生效`() {
        assertEquals("protect_highlights", resolveMeter(mapOf("auto_exposure_method" to "protect_highlights"), isRaw = true))
        assertEquals("center", resolveMeter(mapOf("auto_exposure_method" to "center"), isRaw = false))
        // 旧版选「关闭」写的就是这一对，读到后仍是关闭（无需迁移）
        assertEquals("", resolveMeter(mapOf<String, Any>("auto_exposure_method" to "", "auto_exposure" to false), isRaw = true))
    }

    @Test
    fun `归一化后面板与引擎一致`() {
        // RAW：归一化写入 balanced + auto_exposure=true，面板显示「平衡」，引擎也测光
        val raw = mutableMapOf<String, Any>("auto_exposure_method" to "")
        normalizeMeter(raw, isRaw = true)
        assertEquals("balanced", raw["auto_exposure_method"])
        assertEquals(true, raw["auto_exposure"])
        assertEquals(1, meterChoiceIndex(raw["auto_exposure_method"] as? String))
        assertEquals("balanced", resolveMeter(raw, isRaw = true))

        // JPG：保持未指定，面板显示「关闭」，引擎不测光
        val jpg = mutableMapOf<String, Any>("auto_exposure_method" to "")
        normalizeMeter(jpg, isRaw = false)
        assertEquals("", jpg["auto_exposure_method"])
        assertEquals(0, meterChoiceIndex(jpg["auto_exposure_method"] as? String))
        assertEquals("", resolveMeter(jpg, isRaw = false))

        // 幂等：再跑一遍不改变结果
        normalizeMeter(raw, isRaw = true)
        normalizeMeter(jpg, isRaw = false)
        assertEquals("balanced", raw["auto_exposure_method"])
        assertEquals("", jpg["auto_exposure_method"])
    }

    @Test
    fun `显式关闭不会被归一化重新打开`() {
        val wire = mutableMapOf<String, Any>("auto_exposure_method" to "", "auto_exposure" to false)
        normalizeMeter(wire, isRaw = true)
        assertEquals("", wire["auto_exposure_method"])
        assertEquals(false, wire["auto_exposure"])
        assertEquals("", resolveMeter(wire, isRaw = true))
    }

    @Test
    fun `setMeter 同步方法名与开关标记`() {
        val wire = mutableMapOf<String, Any>()
        setMeter(wire, "center")
        assertEquals("center", wire["auto_exposure_method"])
        assertEquals(true, wire["auto_exposure"])
        // 选「关闭」写空方法 + false（旧版能读懂，引擎也不会收到非法方法名）
        setMeter(wire, "")
        assertEquals("", wire["auto_exposure_method"])
        assertEquals(false, wire["auto_exposure"])
        assertEquals("", resolveMeter(wire, isRaw = true))
    }

    @Test
    fun `选择器下标与 wire 值一一对应`() {
        METER_VALUES.forEachIndexed { i, v -> assertEquals(i, meterChoiceIndex(v)) }
        // 空串=「关闭」是第一项；未知值也落到「关闭」
        assertEquals("", METER_VALUES[0])
        assertEquals(0, meterChoiceIndex(""))
        assertEquals(0, meterChoiceIndex(null))
        assertEquals(0, meterChoiceIndex("not_a_method"))
    }

    @Test
    fun `非法方法名按关闭处理，面板与引擎一致`() {
        // 历史中间版本可能写进过非法方法名；绝不下发引擎（会抛异常），面板也显示「关闭」
        val wire = mapOf<String, Any>("auto_exposure_method" to "off")
        assertEquals("", resolveMeter(wire, isRaw = true))
        assertEquals("", resolveMeter(wire, isRaw = false))
        assertEquals(0, meterChoiceIndex(wire["auto_exposure_method"] as? String))
    }
}
