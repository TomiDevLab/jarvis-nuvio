package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color

object NuvioPrimitives {
    val transparent = Color.Transparent
    val black = Color(0xFF000000)
    val white = Color(0xFFFFFFFF)
    val neutral950 = Color(0xFF0D0D0D)
    val neutral925 = Color(0xFF111111)
    val neutral900 = Color(0xFF1A1A1A)
    val neutral875 = Color(0xFF1E1E1E)
    val neutral850 = Color(0xFF222222)
    val neutral825 = Color(0xFF242424)
    val neutral800 = Color(0xFF2D2D2D)
    val neutral750 = Color(0xFF333333)
    val neutral700 = Color(0xFF4D4D4D)
    val neutral650 = Color(0xFF6F6F6F)
    val neutral600 = Color(0xFF808080)
    val neutral500 = Color(0xFF9E9E9E)
    val neutral400 = Color(0xFFB3B3B3)
    val neutral200 = Color(0xFFE0E0E0)
    val neutral100 = Color(0xFFF5F5F5)
    val red500 = Color(0xFFE53935)
    val red600 = Color(0xFFC62828)
    val red300 = Color(0xFFFF5252)
    val blue500 = Color(0xFF1E88E5)
    val blue700 = Color(0xFF1565C0)
    val blue300 = Color(0xFF42A5F5)
    val violet500 = Color(0xFF8E24AA)
    val violet700 = Color(0xFF6A1B9A)
    val violet300 = Color(0xFFAB47BC)
    val green500 = Color(0xFF43A047)
    val green700 = Color(0xFF2E7D32)
    val green300 = Color(0xFF66BB6A)
    val amber500 = Color(0xFFFB8C00)
    val amber700 = Color(0xFFEF6C00)
    val amber300 = Color(0xFFFFA726)
    val rose500 = Color(0xFFD81B60)
    val rose700 = Color(0xFFC2185B)
    val rose300 = Color(0xFFEC407A)
    val rating = Color(0xFFFFD700)
    val error = Color(0xFFCF6679)
    val warning = Color(0xFFFFB74D)
    val success = Color(0xFF4CAF50)
    val info = Color(0xFF29B6F6)
    val torrent = Color(0xFF7E57C2)
    val premium = Color(0xFFFFD54F)
    val trakt = Color(0xFFED1C24)
    val tmdb = Color(0xFF01B4E4)
    val imdb = Color(0xFFF5C518)
    val mdblist = Color(0xFF7DD3FC)

    // Jarvis design tokens, adapted from jyan1992/nuviofy (GPL-3.0; values read from its
    // layout.h / botoes.h / corviva.h, reimplemented here - see JARVIS_NUVIO.md).
    // Near-black page, "island" glass panels, white accent with dark ink,
    // warm gray secondary text, resting pills one step above the island.
    val jarvisBackground = Color(0xFF0D0D0D)      // page background
    val jarvisIsland = Color(0xFF121316)          // solid island / panel / menu / modal
    val jarvisIslandRaised = Color(0xFF24262B)    // chip / primary-button rest surface
    val jarvisCard = Color(0xFF1A1C20)            // card surface between island and chip
    val jarvisResting = Color(0xFF303030)         // resting pill / menu item / chip
    val jarvisFocusLine = Color(0xFF2E3036)       // focused line: white ~13% over island
    val jarvisSkeleton = Color(0xFF2C2C2C)        // card without art / poster fallback
    val jarvisInk = Color(0xFF121316)             // dark text on the white accent
    val jarvisTextRest = Color(0xFFEBEBEB)        // resting button label (235)
    val jarvisGrayWarm = Color(0xFFA3A19C)        // warm gray (accent "hdr" tone)
    val jarvisDivider = Color(0xFF26282D)         // hairline on island surfaces
}
