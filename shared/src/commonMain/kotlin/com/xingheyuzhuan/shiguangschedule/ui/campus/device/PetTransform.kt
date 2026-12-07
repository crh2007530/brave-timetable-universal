package com.xingheyuzhuan.shiguangschedule.ui.campus.device

/** 宠物图片的显示微调：缩放与垂直偏移（dp）。 */
internal data class PetTransform(
    val scale: Float = 1f,
    val offsetY: Float = 0f,
)

internal expect fun loadPetTransform(): PetTransform

internal expect fun savePetTransform(transform: PetTransform)
