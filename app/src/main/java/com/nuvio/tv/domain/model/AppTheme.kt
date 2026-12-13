package com.nuvio.tv.domain.model

enum class AppTheme(val displayName: String) {
    // Nuviofy design language (see JARVIS_NUVIO.md): the default look of the
    // whole app. White accent on near-black island surfaces; the other
    // themes keep their accent over the same surfaces/shapes/focus rules.
    NUVIOFY("Nuviofy"),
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
    WHITE("White")
}
