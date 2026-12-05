package io.github.itsmelissadev.swiftsense.feature.appmanager

enum class UadRemovalLevel {
    RECOMMENDED,
    ADVANCED,
    EXPERT,
    UNSAFE,
    UNLISTED;

    companion object {
        fun fromRaw(value: String?): UadRemovalLevel {
            return when (value?.trim()?.lowercase()) {
                "recommended" -> RECOMMENDED
                "advanced" -> ADVANCED
                "expert" -> EXPERT
                "unsafe" -> UNSAFE
                else -> UNLISTED
            }
        }
    }
}

data class UadPackageEntry(
    val packageName: String,
    val list: String,
    val description: String,
    val dependencies: List<String>,
    val neededBy: List<String>,
    val removal: UadRemovalLevel
)
