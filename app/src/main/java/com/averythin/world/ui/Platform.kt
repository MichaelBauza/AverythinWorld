package com.averythin.world.ui

/** What the game is running on. The PC version sets [desktop] before anything else starts. */
object Platform {
    @JvmField var desktop = false
    /** Where the pause menu's Update window gets its answers. Null where the game can't update itself, which hides the button. */
    @JvmField var updates: GameUpdates? = null
}

/** The state of the updater, for the Update window to show. Everything here is used from the main thread. */
interface GameUpdates {
    enum class State { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, WORKING, FAILED }
    val state: State
    val version: Int
    /** The newer version on offer, how big it is, and what changed. */
    val newVersion: Int
    val newSizeMb: Int
    val notes: String
    /** What is happening, or what went wrong. */
    val message: String
    val progress: Float
    /** When the last check finished, in plain words. */
    val lastChecked: String
    /** What the Update window says under the progress bar, about what happens when it finishes. */
    val workingNote: String get() = "The game saves your world, then closes and opens again by itself."
    fun check()
    fun update()
    fun cancel()
    /** Told about every change; the flag is false when only [message] and [progress] moved. */
    var onChange: ((Boolean) -> Unit)?
}
