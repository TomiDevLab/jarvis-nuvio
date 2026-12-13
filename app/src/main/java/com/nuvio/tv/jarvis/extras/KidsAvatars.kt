package com.nuvio.tv.jarvis.extras

import com.nuvio.tv.data.remote.supabase.AvatarCatalogItem

/**
 * Local kids profile avatars. The regular avatar catalog comes from the
 * server; these presets work offline and for child profiles. They are stored
 * as avatarId "jarvis-kids-<name>" with an emoji marker as the image URL,
 * which the avatar composables render as text. Local ids are not synced to
 * the server (see ProfileSyncService), so other devices fall back to the
 * coloured initial.
 */
object KidsAvatars {
    const val ID_PREFIX = "jarvis-kids-"
    const val EMOJI_PREFIX = "jarvis-emoji:"
    const val CATEGORY = "kids"

    private val presets = listOf(
        Triple("fox", "🦊", "#FF8A3D"),
        Triple("panda", "🐼", "#4FC3F7"),
        Triple("lion", "🦁", "#FFC93D"),
        Triple("frog", "🐸", "#7ED957"),
        Triple("owl", "🦉", "#B388FF"),
        Triple("penguin", "🐧", "#64B5F6"),
        Triple("unicorn", "🦄", "#FF8FAB"),
        Triple("dino", "🦕", "#66BB6A"),
        Triple("rocket", "🚀", "#5C6BC0"),
        Triple("star", "⭐", "#FFD54F"),
        Triple("rainbow", "🌈", "#4DB6AC"),
        Triple("cat", "🐱", "#FFAB91")
    )

    val catalogItems: List<AvatarCatalogItem> = presets.mapIndexed { index, (name, emoji, bg) ->
        AvatarCatalogItem(
            id = ID_PREFIX + name,
            displayName = emoji,
            imageUrl = EMOJI_PREFIX + emoji,
            category = CATEGORY,
            sortOrder = index,
            bgColor = bg
        )
    }

    fun isLocalId(avatarId: String?): Boolean = avatarId?.startsWith(ID_PREFIX) == true

    fun imageUrlFor(avatarId: String?): String? =
        catalogItems.firstOrNull { it.id == avatarId }?.imageUrl

    /** Emoji for a marker URL, or null for a normal image URL. */
    fun emojiOf(imageUrl: String?): String? =
        imageUrl?.takeIf { it.startsWith(EMOJI_PREFIX) }?.removePrefix(EMOJI_PREFIX)
            ?.takeIf { it.isNotBlank() }
}
