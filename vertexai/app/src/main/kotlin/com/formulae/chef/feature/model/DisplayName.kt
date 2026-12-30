package com.formulae.chef.feature.model

/** The limits of `profiles/{uid}.displayName`, the same as in `firestore.rules`. */
object DisplayName {
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 30

    enum class Problem { TOO_SHORT, TOO_LONG, INVALID_CHARACTERS, CONTAINS_AT_SIGN }

    private val FORBIDDEN_TYPES = setOf(
        Character.CONTROL.toInt(),
        Character.LINE_SEPARATOR.toInt(),
        Character.PARAGRAPH_SEPARATOR.toInt()
    )

    /** What is stored for [input]: without the spaces that keyboards leave around a word. */
    fun normalize(input: String): String = input.trim { Character.isSpaceChar(it) }

    /** Null when [name] can be saved. Length counts UTF-16 units, as the rules do. */
    fun problem(name: String): Problem? = when {
        name.any { Character.getType(it) in FORBIDDEN_TYPES } -> Problem.INVALID_CHARACTERS
        // An email address must not be shown to others.
        '@' in name -> Problem.CONTAINS_AT_SIGN
        name.length < MIN_LENGTH -> Problem.TOO_SHORT
        name.length > MAX_LENGTH -> Problem.TOO_LONG
        else -> null
    }
}
