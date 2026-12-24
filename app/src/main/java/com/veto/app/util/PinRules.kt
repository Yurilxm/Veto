package com.veto.app.util

/** Formato do PIN, usado em todo lugar que cria ou lê um. */
object PinRules {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8

    // '0'..'9' e não Char::isDigit, que aceita dígitos de outros alfabetos
    private fun isPinDigit(char: Char) = char in '0'..'9'

    fun isValid(pin: String): Boolean = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all(::isPinDigit)

    fun sanitize(input: String): String = input.filter(::isPinDigit).take(MAX_LENGTH)
}
