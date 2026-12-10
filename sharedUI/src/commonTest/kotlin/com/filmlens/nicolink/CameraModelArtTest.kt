package com.filmlens.nicolink

import com.filmlens.nicolink.camera.CameraModelArt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 机型图匹配锁：尼康 PTP 的世代是下划线数字（Z6_3 = Z6III，Z6_2 = Z6II），
 * 而资源文件名用罗马数字。这里保证任意写法都能落到同一张图，
 * 且不认识的机型返回 null（UI 回退相机图标），绝不抛异常。
 */
class CameraModelArtTest {

    @Test
    fun `下划线数字世代与罗马数字等价`() {
        assertEquals("Z6III", CameraModelArt.assetFor("Z6_3"))
        assertEquals("Z6II", CameraModelArt.assetFor("Z6_2"))
        assertEquals("Z7II", CameraModelArt.assetFor("Z7_2"))
        assertEquals("Z5II", CameraModelArt.assetFor("Z5_2"))
        assertEquals("Z50II", CameraModelArt.assetFor("Z50_2"))
        assertEquals("Z6III", CameraModelArt.assetFor("Z6III"))
        assertEquals("Z6II", CameraModelArt.assetFor("Z6II"))
    }

    @Test
    fun `空格分隔与品牌前缀不影响匹配`() {
        assertEquals("Z6III", CameraModelArt.assetFor("Z 6_3"))
        assertEquals("Z6III", CameraModelArt.assetFor("NIKON Z-6_3"))
        assertEquals("Z6III", CameraModelArt.assetFor("Nikon Z 6 III"))
        assertEquals("Z70", CameraModelArt.assetFor("Nikon Corporation Z 70"))
        assertEquals("Z30", CameraModelArt.assetFor("尼康 Z30"))
        assertEquals("Z6II", CameraModelArt.assetFor("Z6 Mark II"))
    }

    @Test
    fun `括号尾巴与全角写法`() {
        assertEquals("Z70", CameraModelArt.assetFor("Z70 (Body)"))
        assertEquals("Z6III", CameraModelArt.assetFor("Z6_3（机身）"))
        assertEquals("Z5IIC", CameraModelArt.assetFor("Z5_2C"))
    }

    @Test
    fun `无世代机型原样匹配`() {
        listOf("Z8", "Z9", "Zf", "Zfc", "Z30", "Z70").forEach { m ->
            assertEquals(m, CameraModelArt.assetFor(m), "机型 $m 应匹配自身资源")
        }
    }

    @Test
    fun `未知机型返回 null 不抛异常`() {
        assertNull(CameraModelArt.assetFor(null))
        assertNull(CameraModelArt.assetFor(""))
        assertNull(CameraModelArt.assetFor("   "))
        assertNull(CameraModelArt.assetFor("D850"))
        assertNull(CameraModelArt.assetFor("ILCE-7M4"))
    }

    @Test
    fun `世代数字不会被前缀吞掉`() {
        // z6g2 不能命中 z6g20 这类更长的型号：数字修饰一律不做包含匹配
        assertEquals("Z6II", CameraModelArt.assetFor("Z6_2"))
        assertNull(CameraModelArt.assetFor("Z6_20"))
    }

    @Test
    fun `展示名把数字世代转成可读写法`() {
        assertEquals("Z6 III", CameraModelArt.displayName("Z6_3"))
        assertEquals("Z6 II", CameraModelArt.displayName("Z6_2"))
        assertEquals("Z50 II", CameraModelArt.displayName("Z50_2"))
        assertEquals("Z5 IIC", CameraModelArt.displayName("Z5_2C"))
        assertEquals("Z f", CameraModelArt.displayName("Zf"))
        assertEquals("Z fc", CameraModelArt.displayName("Zfc"))
        assertEquals("Z30", CameraModelArt.displayName("Z30"))
        // 认不出就返回 null，由 UI 保留相机原始文字
        assertNull(CameraModelArt.displayName("D850"))
    }
}
