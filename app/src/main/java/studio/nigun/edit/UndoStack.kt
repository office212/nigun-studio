package studio.nigun.edit

/**
 * Snapshot-based undo/redo over immutable states. Every edit stores the state it replaced, so
 * undo and redo are exact. Continuous gestures (dragging a fader or a note) are coalesced into a
 * single step with begin/end.
 */
class UndoStack<T>(private val limit: Int = 300) {
    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()
    private var gestureBase: T? = null

    val canUndo get() = undo.isNotEmpty() || gestureBase != null
    val canRedo get() = redo.isNotEmpty()
    val depth get() = undo.size

    /** Record that `before` is being replaced by a new state (not inside a gesture). */
    fun push(before: T) {
        if (gestureBase != null) return
        undo.addLast(before)
        if (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    fun beginGesture(before: T) { if (gestureBase == null) gestureBase = before }

    fun endGesture(current: T) {
        val base = gestureBase ?: return
        gestureBase = null
        if (base != current) push(base)
    }

    fun undo(current: T): T? {
        endGesture(current)
        val prev = undo.removeLastOrNull() ?: return null
        redo.addLast(current)
        return prev
    }

    fun redo(current: T): T? {
        val next = redo.removeLastOrNull() ?: return null
        undo.addLast(current)
        return next
    }

    /** Rewrites every kept state (an instrument that moved to another place in the engine, for one). */
    fun map(f: (T) -> T) {
        for (states in listOf(undo, redo)) for (i in states.indices) states[i] = f(states[i])
        gestureBase = gestureBase?.let(f)
    }

    fun clear() { undo.clear(); redo.clear(); gestureBase = null }
}
