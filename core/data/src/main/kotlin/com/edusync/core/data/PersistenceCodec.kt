package com.edusync.core.data

/**
 * Shared pipe-delimited line serialization helper for local repository persistence.
 * Escapes backslashes, pipes, and newlines consistently across all stores.
 */
internal object PersistenceCodec {

    fun joinFields(vararg values: Any?): String =
        values.joinToString("|") { escapeField(it?.toString() ?: "") }

    fun escapeField(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    fun splitFields(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                when (line[i + 1]) {
                    '\\' -> current.append('\\')
                    'p' -> current.append('|')
                    'n' -> current.append('\n')
                    'r' -> current.append('\r')
                    else -> current.append(line[i + 1])
                }
                i += 2
            } else if (ch == '|') {
                result.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        result.add(current.toString())
        return result
    }
}
