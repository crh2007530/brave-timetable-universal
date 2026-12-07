package com.xingheyuzhuan.shiguangschedule.ui.campus.device

private const val PREFS = "campus_pet"
private const val KEY_SCALE = "scale"
private const val KEY_OFFSET = "offsetY"

internal actual fun loadPetTransform(): PetTransform {
    val prefs = AppContextHolder.context?.getSharedPreferences(PREFS, 0) ?: return PetTransform()
    return PetTransform(
        scale = prefs.getFloat(KEY_SCALE, 1f),
        offsetY = prefs.getFloat(KEY_OFFSET, 0f),
    )
}

internal actual fun savePetTransform(transform: PetTransform) {
    AppContextHolder.context
        ?.getSharedPreferences(PREFS, 0)
        ?.edit()
        ?.putFloat(KEY_SCALE, transform.scale)
        ?.putFloat(KEY_OFFSET, transform.offsetY)
        ?.apply()
}