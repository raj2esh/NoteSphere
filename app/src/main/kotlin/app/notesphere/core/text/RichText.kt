package app.notesphere.core.text

/** Minimal inline formatting: **bold**, *italic*, ~~strike~~ and `code`. Deliberately small — no nesting beyond bold+italic, no block syntax. */
enum class SpanStyle { BOLD, ITALIC, STRIKE, CODE }
data class Span(val start: Int, val end: Int, val style: SpanStyle)
data class Parsed(val text: String, val spans: List<Span>)

object RichText {
    private val markers = listOf("**" to SpanStyle.BOLD, "~~" to SpanStyle.STRIKE, "`" to SpanStyle.CODE, "*" to SpanStyle.ITALIC)

    fun parse(src: String): Parsed {
        val out = StringBuilder(); val spans = ArrayList<Span>()
        var i = 0
        while (i < src.length) {
            var matched = false
            for ((m, st) in markers) {
                if (src.startsWith(m, i)) {
                    var close = src.indexOf(m, i + m.length)
                    // "**bold *x***": the closing run is three stars; give the extra one to the inner italic
                    if (close >= 0 && m == "**") while (close + 2 < src.length && src[close + 2] == '*') close++
                    if (close > i + m.length && !src.substring(i + m.length, close).contains('\n')) {
                        val inner = parse(if (st == SpanStyle.CODE) src.substring(i + m.length, close).replace("*", "\u0001") else src.substring(i + m.length, close))
                        val start = out.length
                        out.append(inner.text.replace("\u0001", "*"))
                        spans += inner.spans.map { Span(it.start + start, it.end + start, it.style) }
                        spans += Span(start, out.length, st)
                        i = close + m.length; matched = true; break
                    }
                }
            }
            if (!matched) { out.append(src[i]); i++ }
        }
        return Parsed(out.toString(), spans.sortedWith(compareBy({ it.start }, { it.end })))
    }

    fun strip(src: String) = parse(src).text

    /** Wraps [sel] in [marker], or unwraps it when already wrapped (used by the editor's format buttons). */
    fun toggle(text: String, selStart: Int, selEnd: Int, marker: String): Triple<String, Int, Int> {
        val s = selStart.coerceIn(0, text.length); val e = selEnd.coerceIn(s, text.length)
        val before = text.substring(0, s); val mid = text.substring(s, e); val after = text.substring(e)
        return if (before.endsWith(marker) && after.startsWith(marker))
            Triple(before.dropLast(marker.length) + mid + after.drop(marker.length), s - marker.length, e - marker.length)
        else Triple(before + marker + mid + marker + after, s + marker.length, e + marker.length)
    }
}
