package com.filmlens.nicolink.camera

/**
 * 相机列表去重（双卡槽机型）。
 *
 * 某卡位为空时，固件对 GetObjectHandles 会回退到 storage=0xFFFFFFFF（全存储），
 * 把另一张卡的整卡句柄再列一遍；两次都按相机回报的真实卡号记账，
 * 于是（卡号, 句柄）成对重复。Compose 网格用这对值做 key，重复即抛
 * IllegalArgumentException: Key ... was already used，直接杀进程。
 */

/** 同一张卡上同一个句柄只保留第一条（顺序即列表顺序） */
fun dedupeCameraObjects(list: List<CameraObject>): List<CameraObject> =
    list.distinctBy { it.storageId to it.handle }

/**
 * 句柄集合与已列过的某张卡完全一致 → 判为空槽回退全存储，整卡跳过。
 * 空集合一律不跳过（那是「这张卡没照片」，由调用方另行处理）。
 */
fun isRepeatedStorageHandles(listedSets: List<Set<Int>>, handles: Set<Int>): Boolean =
    handles.isNotEmpty() && listedSets.any { it == handles }
