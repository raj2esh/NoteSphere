package app.notesphere.core.history

/** Snapshot-based undo/redo with labelled steps, gesture coalescing (same [key] merges into one step) and a size bound. */
class UndoStack<T>(private val limit: Int = 200) {
    private class Step<T>(val label: String, val before: T, var after: T, val key: String?)
    private val undo = ArrayDeque<Step<T>>()
    private val redo = ArrayDeque<Step<T>>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val undoLabel get() = undo.lastOrNull()?.label
    val redoLabel get() = redo.lastOrNull()?.label

    fun record(label: String, before: T, after: T, key: String? = null) {
        if (before == after) return
        val last = undo.lastOrNull()
        if (key != null && last != null && last.key == key && redo.isEmpty()) { last.after = after; return }
        undo.addLast(Step(label, before, after, key)); redo.clear()
        while (undo.size > limit) undo.removeFirst()
    }
    /** Ends coalescing of the current gesture. */
    fun seal() { val l = undo.lastOrNull() ?: return; if (l.key != null) { undo.removeLast(); undo.addLast(Step(l.label, l.before, l.after, null)) } }
    fun undo(): Pair<String, T>? { val s = undo.removeLastOrNull() ?: return null; redo.addLast(s); return s.label to s.before }
    fun redo(): Pair<String, T>? { val s = redo.removeLastOrNull() ?: return null; undo.addLast(s); return s.label to s.after }
    fun clear() { undo.clear(); redo.clear() }
}
