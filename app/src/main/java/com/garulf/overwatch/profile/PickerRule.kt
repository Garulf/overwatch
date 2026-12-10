package com.garulf.overwatch.profile

enum class PickerRule(val label: String, val offMs: Long?) {
    AFTER_30_MIN("After 30 min off", 1_800_000),
    EVERY_WAKE("Every wake", 0),
    ON_DEMAND("Only from the avatar", null),
}

fun shouldShowPicker(rule: PickerRule, profileCount: Int, marks: WakeMarks, bootCount: Int, now: Long): Boolean {
    val offMs = rule.offMs ?: return false
    if (profileCount < 2) return false
    val rebooted = marks.bootCount != null && marks.bootCount != bootCount
    val offLongEnough = marks.screenOffAt != null && (now - marks.screenOffAt).coerceAtLeast(0) >= offMs
    return rebooted || offLongEnough
}
