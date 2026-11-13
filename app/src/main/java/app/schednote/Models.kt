package app.schednote

/** A notification seen by the listener (either still in the drawer or from history). */
data class Captured(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val posted: Long,
)

/** A saved reminder. */
data class Task(
    val id: Long,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val due: Long,
    val done: Boolean,
)
