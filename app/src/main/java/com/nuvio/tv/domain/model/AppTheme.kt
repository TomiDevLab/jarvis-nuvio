package com.nuvio.tv.domain.model

enum class AppTheme(val displayName: String) {
    // Jarvis design language (see JARVIS_NUVIO.md): the default look of the
    // whole app. White accent on near-black island surfaces; the other
    // themes keep their accent over the same surfaces/shapes/focus rules.
    JARVIS("Jarvis"),
    CUSTOM("Custom"),
    GOLD("Gold"),
    JADE("Jade"),
    ROSE_GOLD("Rose Gold"),
    ARCTIC_BLUE("Arctic Blue"),
    GRAPHITE("Graphite"),
    CRIMSON("Crimson"),
    OCEAN("Ocean"),
    VIOLET("Violet"),
    EMERALD("Emerald"),
    AMBER("Amber"),
    ROSE("Rose"),
    WHITE("White");

    companion object {
        /**
         * Parses a persisted theme name. The default theme was renamed, so
         * installs that stored its old name still resolve to [JARVIS]
         * instead of silently falling back.
         */
        fun fromStoredName(name: String?): AppTheme? = when (name) {
            null -> null
            // Pre-rename stored value of the default theme (migration only,
            // never shown in the UI).
            "NUVIOFY" -> JARVIS
            else -> entries.firstOrNull { it.name == name }
        }
    }
}
