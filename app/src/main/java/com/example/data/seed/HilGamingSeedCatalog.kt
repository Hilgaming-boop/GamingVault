package com.example.data.seed

import com.example.data.model.Article
import com.example.data.model.ArticleBlock
import com.example.data.model.ArticleCategory
import com.example.data.model.CalloutTone
import com.example.data.model.RichText
import com.example.data.model.SpecRow
import com.example.data.model.StepItem
import com.example.data.model.UpdateAlert

/**
 * Offline fallback catalog shown ONLY on first launch before live Blogger posts sync.
 * Once `/feeds/posts/default` returns live posts from hilgaming.online, all entries with
 * `isStarterSeed = true` are automatically replaced.
 */
object HilGamingSeedCatalog {

    private const val DAY_MS = 86_400_000L
    private const val BASE_TIME = 1_798_200_000_000L

    private fun items(vararg text: String): List<RichText> = text.map { RichText.plain(it) }

    val articles: List<Article> = listOf(
        Article(
            id = "ea-fc-26-mobile-showcase",
            title = "EA FC & Classic FIFA 16 Engine: 2026/27 Season Visual & Roster Overview",
            subtitle = "Inside the latest community broadcast cameras, night turf lighting profiles, updated club kits, and smooth offline match pacing on modern Android devices.",
            category = ArticleCategory.EA_FC,
            author = "HilGaming Editorial",
            publishedLabel = "2 hours ago",
            publishedEpochMs = BASE_TIME - 2 * 3_600_000L,
            readTimeMinutes = 6,
            coverKey = "hero_stadium",
            versionTag = "SEASON 26/27",
            platformLabel = "Android 8+",
            isOfflineReady = true,
            isFeatured = true,
            isStarterSeed = true,
            tags = listOf("EA FC", "FIFA 16", "Broadcast Camera", "Kits", "Offline"),
            blocks = listOf(
                ArticleBlock.Paragraph(
                    "Mobile football enthusiasts still point to the classic FIFA 16 simulation engine as a high-water mark for responsive offline play, physical tackles, and console-style match rhythm. Once GamingVault syncs with hilgaming.online, live Blogger posts replace this offline preview automatically."
                ),
                ArticleBlock.SpecTable(
                    title = "Showcase Profile",
                    rows = listOf(
                        SpecRow("Target Framerate", "60 FPS (Smooth mode)"),
                        SpecRow("Recommended RAM", "4 GB or higher"),
                        SpecRow("Play Mode", "Offline Exhibition & Tournament"),
                        SpecRow("Display Support", "16:9 / 20:9 Ultrawide"),
                        SpecRow("Audio Mix", "Dynamic Stadium Commentary"),
                    )
                ),
                ArticleBlock.Heading("What Stands Out in the 2026/27 Update"),
                ArticleBlock.BulletList(
                    title = "Visual & Gameplay Highlights",
                    items = items(
                        "Rebuilt pitch lighting calibrated for rainy evening kickoffs and high-contrast floodlight shadows.",
                        "Modernized tactical camera preset with wider touchline visibility for switch-of-play passes.",
                        "Updated club colors, sleeve numbers, and clean broadcast HUD overlays inspired by European league feeds.",
                        "Refined AI defensive spacing so counter-attacks reward smart through-balls instead of sprint spamming.",
                    )
                ),
                ArticleBlock.Callout(
                    title = "HilGaming Performance Tip",
                    body = "On mid-range Snapdragon and Helio devices, lock screen resolution scaling to balanced mode and close background recording overlays before launching long tournament sessions to prevent frame drops during set pieces.",
                    tone = CalloutTone.TIP,
                ),
                ArticleBlock.StepList(
                    title = "Clean Setup Checklist",
                    steps = listOf(
                        StepItem(1, "Check Free Storage", "Keep at least 3.5 GB free so Android caches textures and shader pipelines smoothly without stuttering."),
                        StepItem(2, "Review App Permissions", "Only grant storage access needed for local save profiles and verify files originate from trusted community creators."),
                        StepItem(3, "Calibrate Touch Controls", "Set button opacity near 65% and toggle advanced shooting so low driven strikes stay reachable on tall screens."),
                        StepItem(4, "Test a Night Friendly", "Run one full half under floodlights to confirm thermal stability before starting a cup run."),
                    )
                ),
            ),
        ),
        Article(
            id = "pes-offline-camera-master-league",
            title = "PES & eFootball Offline: Best Broadcast Camera Angles & Master League Setup",
            subtitle = "Fine-tune pitch height, zoom, crowd audio, and tactical formations to turn mobile football matches into TV-grade drama.",
            category = ArticleCategory.PES,
            author = "HilGaming Editorial",
            publishedLabel = "1 day ago",
            publishedEpochMs = BASE_TIME - 1 * DAY_MS,
            readTimeMinutes = 5,
            coverKey = "pes_tactics",
            versionTag = "TACTICS V4",
            platformLabel = "Android / iOS",
            isOfflineReady = true,
            isStarterSeed = true,
            tags = listOf("PES", "eFootball", "Master League", "Camera", "Tactics"),
            blocks = listOf(
                ArticleBlock.Paragraph(
                    "A great football match on mobile feels completely different when your camera shows the entire attacking triangle. Players coming from HilGaming's PES and eFootball spotlights consistently tell us that switching away from the default camera was the single biggest upgrade to their win rate."
                ),
                ArticleBlock.DataTable(
                    title = "Camera Preset Comparison",
                    headers = listOf("Preset", "Zoom", "Height", "Best For"),
                    rows = listOf(
                        listOf("Dynamic Wide", "2 / 10", "7 / 10", "Passing lanes"),
                        listOf("Broadcast", "4 / 10", "5 / 10", "TV realism"),
                        listOf("Long View", "1 / 10", "8 / 10", "Wing switches"),
                    ),
                ),
                ArticleBlock.BulletList(
                    title = "Audio Mix for Broadcast Realism",
                    items = items(
                        "Commentary: 80% for crisp callouts without drowning out tackles.",
                        "Stadium Crowd & Chants: 100% to feel home-away momentum swings.",
                        "On-Pitch Effects (Ball strike / Nets): 90% for crisp pass feedback.",
                        "Menu Music: 35% so late-night squad management stays relaxed.",
                    )
                ),
            ),
        ),
        Article(
            id = "ppsspp-60fps-football-guide",
            title = "PPSSPP Football 60 FPS Settings Guide: Vulkan, Textures & Zero-Lag Controls",
            subtitle = "The complete Android tuning blueprint for crisp grass rendering, stutter-free audio, and responsive Bluetooth gamepad mapping.",
            category = ArticleCategory.PPSSPP,
            author = "HilGaming Tech Desk",
            publishedLabel = "2 days ago",
            publishedEpochMs = BASE_TIME - 2 * DAY_MS,
            readTimeMinutes = 7,
            coverKey = "ppsspp_handheld",
            versionTag = "PPSSPP 1.18",
            platformLabel = "Android 9+",
            isOfflineReady = true,
            isFeatured = true,
            isStarterSeed = true,
            tags = listOf("PPSSPP", "60 FPS", "Vulkan", "Controller", "Graphics"),
            blocks = listOf(
                ArticleBlock.Paragraph(
                    "Classic handheld football titles remain shockingly fun in 2026 when paired with modern PPSSPP upscaling and a clip-on mobile controller. Whether you run a flagship chipset or a budget Android phone, dialing in the right backend eliminates crackly commentary and motion blur."
                ),
                ArticleBlock.StepList(
                    title = "Step-by-Step Performance Tuning",
                    steps = listOf(
                        StepItem(1, "Switch Backend to Vulkan", "Open Settings → Graphics → Backend and select Vulkan for lower CPU overhead and cleaner thermal headroom."),
                        StepItem(2, "Enable Lazy Texture Caching", "Speed up camera pans across packed stadiums without re-uploading jersey textures every frame."),
                        StepItem(3, "Lock Audio Latency", "Set Audio Latency to Medium and turn off Bluetooth audio enhancements to eliminate whistle delay."),
                        StepItem(4, "Map Analog Deadzone", "With a physical controller, set analog stick deadzone to 0.12 so skill moves register instantaneously."),
                    )
                ),
            ),
        ),
        Article(
            id = "dls-club-branding-offline-tips",
            title = "Dream League Soccer: Custom Club Branding, Stadium Growth & Tactical Guide",
            subtitle = "How to craft sharp kit palettes, balance squad rotation, and build an iconic home ground while playing efficiently on the go.",
            category = ArticleCategory.DLS,
            author = "HilGaming Editorial",
            publishedLabel = "3 days ago",
            publishedEpochMs = BASE_TIME - 3 * DAY_MS,
            readTimeMinutes = 5,
            coverKey = "dls_club",
            versionTag = "DLS GUIDE",
            platformLabel = "Android / iOS",
            isOfflineReady = true,
            isStarterSeed = true,
            tags = listOf("DLS", "Kits", "Stadium", "Formations", "Career"),
            blocks = listOf(
                ArticleBlock.Paragraph(
                    "Dream League Soccer shines because it blends fast pick-up-and-play matches with deep club identity customization."
                ),
                ArticleBlock.BulletList(
                    title = "Top 3 Club Systems",
                    items = items(
                        "4-3-3 Holding: Ideal balance with wide pacey outlets and a deep playmaker shielding the back line.",
                        "4-1-2-1-2 Narrow Diamond: Dominates central duels when facing compact AI blocks.",
                        "3-5-2 Wingback Surge: High-risk, high-reward pressure for late-game comebacks.",
                    ),
                    ordered = true,
                ),
            ),
        ),
    )

    val initialAlerts: List<UpdateAlert> = listOf(
        UpdateAlert(
            id = "alert-seed-1",
            articleId = "ea-fc-26-mobile-showcase",
            title = "Offline Fallback Ready",
            message = "Tap Check Now or reopen online to sync up to 300 live posts from hilgaming.online.",
            category = ArticleCategory.NEWS,
            timestampEpochMs = BASE_TIME - 2 * 3_600_000L,
            isUnread = true,
        ),
    )
}
