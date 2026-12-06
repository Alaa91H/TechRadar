package com.techradar.app.data.sync

enum class CollectPhase { IDLE, FETCHING, SAVING }

/** Live progress of a collection run, driven by the sources actually completed. */
data class CollectProgress(
    val active: Boolean = false,
    val phase: CollectPhase = CollectPhase.IDLE,
    val done: Int = 0,
    val total: Int = 0,
    val inserted: Int = 0,
    val failed: Int = 0,
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}
