package com.filmlens.nicolink

import com.filmlens.nicolink.camera.CameraObject
import com.filmlens.nicolink.camera.dedupeCameraObjects
import com.filmlens.nicolink.camera.isRepeatedStorageHandles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 双卡槽去重锁：Z6III 空卡位时固件回退到全存储，把另一张卡的整卡句柄再列一遍，
 * 两次都按真实卡号记账 → （卡号, 句柄）成对重复 → Compose 网格 key 撞车直接崩。
 * 这里锁住「同卡同句柄只留一条」与「空槽回退整卡跳过」两条规则。
 */
class CameraListDedupTest {

    private fun obj(storageId: Int, handle: Int, date: String = "20261210T120000") =
        CameraObject(
            handle = handle,
            storageId = storageId,
            filename = "DSC_%04d.jpg".format(handle and 0xFFFF),
            size = 1024,
            width = 0,
            height = 0,
            formatCode = 0x3801,
            captureDate = date,
        )

    @Test
    fun `同一张卡的重复句柄只保留一条`() {
        // 卡 0x20001 的 400 个句柄被列了两遍（空槽回退全存储的典型结果）
        val once = (1..400).map { obj(0x20001, 0x2A0000 + it) }
        val listed = once + once
        val deduped = dedupeCameraObjects(listed)
        assertEquals(400, deduped.size)
        assertEquals(400, deduped.map { it.handle }.distinct().size)
        // 顺序保持第一次出现的顺序（列表已按拍摄时间排过，不能被打乱）
        assertEquals(once.map { it.handle }, deduped.map { it.handle })
    }

    @Test
    fun `两张卡各自的句柄不互相吞掉`() {
        // 双卡同时有照片：句柄数值可能重叠，但卡号不同，必须都保留
        val a = (1..3).map { obj(0x20001, 0x2A0000 + it) }
        val b = (1..3).map { obj(0x20002, 0x2A0000 + it) }
        val deduped = dedupeCameraObjects(a + b)
        assertEquals(6, deduped.size)
        assertEquals(3, deduped.count { it.storageId == 0x20001 })
        assertEquals(3, deduped.count { it.storageId == 0x20002 })
    }

    @Test
    fun `没有重复时原样返回`() {
        val list = listOf(obj(0x20001, 1), obj(0x20001, 2), obj(0x20002, 1))
        assertEquals(list, dedupeCameraObjects(list))
        assertEquals(emptyList(), dedupeCameraObjects(emptyList()))
    }

    @Test
    fun `句柄集合与已列过的卡一致判为重复卡`() {
        val first = setOf(0x2A0001, 0x2A0002, 0x2A0003)
        assertTrue(isRepeatedStorageHandles(listOf(first), first))
    }

    @Test
    fun `不同卡的句柄集合不算重复`() {
        val first = setOf(0x2A0001, 0x2A0002)
        val second = setOf(0x2A0011, 0x2A0012)
        assertFalse(isRepeatedStorageHandles(listOf(first), second))
        // 有交集但不完全相同也不是重复（两张卡各自有独立照片）
        assertFalse(isRepeatedStorageHandles(listOf(first), setOf(0x2A0001, 0x2A0099)))
    }

    @Test
    fun `空句柄集合永远不算重复`() {
        // 空集合表示「这张卡没有照片」，不能当成上一张卡的重复而误判
        assertFalse(isRepeatedStorageHandles(listOf(emptySet()), emptySet()))
        assertFalse(isRepeatedStorageHandles(emptyList(), emptySet()))
    }
}
