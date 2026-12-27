package app.taktfahrplan.core.model

private val betweenWords = Regex("""[^\p{L}\p{N}]+""")

/** Whether [new] says something else than [old]. Another spelling of the same words does not, nor do case, spaces and punctuation. */
public fun isAnotherTitle(old: String, new: String): Boolean {
    val before = old.words()
    val after = new.words()
    if (before.joinToString("") == after.joinToString("")) return false
    return before.size != after.size || before.zip(after).any { (a, b) -> !isSpellingOf(a, b) }
}

private fun String.words() = lowercase().split(betweenWords).filter { it.isNotEmpty() }

/** Short words and numbers have no typos: `go` and `do` are two words, and so are `39c3` and `40c3`. */
private fun isSpellingOf(a: String, b: String): Boolean {
    if (a == b) return true
    if ((a + b).any { it.isDigit() }) return false
    val allowed = when (minOf(a.length, b.length)) {
        in 0..3 -> 0
        in 4..6 -> 1
        else -> 2
    }
    return editsBetween(a, b) <= allowed
}

/** How many letters to add, remove or replace. */
private fun editsBetween(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val current = IntArray(b.length + 1)
        current[0] = i + 1
        for (j in b.indices) {
            val replaced = previous[j] + if (a[i] == b[j]) 0 else 1
            current[j + 1] = minOf(replaced, previous[j + 1] + 1, current[j] + 1)
        }
        previous = current
    }
    return previous[b.length]
}
