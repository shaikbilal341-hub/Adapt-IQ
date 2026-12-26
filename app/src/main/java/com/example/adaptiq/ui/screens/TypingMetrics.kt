package com.example.adaptiq.ui.screens

internal data class TypingEdit(
    val position: Int,
    val inserted: Int,
    val removed: Int,
    val incorrect: Int
)

/** Describes the changed part of an IME update, including replacements and paste. */
internal fun measureTypingEdit(previous: String, next: String, target: String): TypingEdit {
    val start = previous.commonPrefixWith(next).length
    val suffix = previous.drop(start).commonSuffixWith(next.drop(start)).length
    val added = next.length - start - suffix
    val removed = previous.length - start - suffix
    val errors = (start until start + added).count { next[it] != target.getOrNull(it) }
    return TypingEdit(start, added, removed, errors)
}
