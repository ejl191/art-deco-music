package com.ejl191.music.widget

import kotlinx.serialization.Serializable

@Serializable
enum class Metal(val label: String, val color: Int) {
    BRASS("Brass", 0xFFD4AF61.toInt()),
    SILVER("Silver", 0xFFC9D1DB.toInt()),
    COPPER("Copper", 0xFFE0936A.toInt()),
    JADE("Jade", 0xFF7FC4A5.toInt()),
}

@Serializable
enum class Contents(val label: String) { RECENT("Recent plays"), TOP("Top artists this week") }

@Serializable
data class WidgetConfig(val contents: Contents = Contents.RECENT, val metal: Metal = Metal.BRASS, val opacity: Float = 1f, val frame: Boolean = true)
