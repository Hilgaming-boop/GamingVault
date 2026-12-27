package com.example.data.model

enum class ArticleCategory(
    val id: String,
    val label: String,
    val shortLabel: String,
    val hubDescription: String,
) {
    ALL("all", "All Updates", "All", "Everything across HilGaming"),
    EA_FC("ea_fc", "EA FC / FIFA", "EA FC", "FIFA 16 & EA FC mobile showcases, kits & squads"),
    PES("pes", "PES / eFootball", "PES", "Offline modes, camera angles & Master League tips"),
    DLS("dls", "Dream League", "DLS", "Club branding, tactics & offline progression guides"),
    PPSSPP("ppsspp", "PPSSPP", "PPSSPP", "60 FPS settings, textures & controller setups"),
    GUIDES("guides", "Setup Guides", "Guides", "Troubleshooting, graphics tuning & storage tips"),
    NEWS("news", "Patch News", "News", "Season transfers, updates & community highlights");

    companion object {
        val browsableCategories: List<ArticleCategory> = listOf(EA_FC, PES, DLS, PPSSPP, GUIDES, NEWS)

        fun fromId(id: String): ArticleCategory =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NEWS
    }
}
