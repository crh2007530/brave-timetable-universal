package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 读取用户自备的宠物图片。
 *
 * 约定：把图片命名为 `pet.png`，放到应用私有文件目录
 * （`/sdcard/Android/data/<包名>/files/pet.png`）或直接调用 [savePetImageSpec]，
 * App 就会用这张图替换手绘形象。返回 null 时退回内置的手绘版本。
 */
internal expect fun loadPetImage(): ImageBitmap?

/** 供调试/替换用：返回期望的路径说明，展示在设置里。 */
internal expect fun petImagePath(): String
