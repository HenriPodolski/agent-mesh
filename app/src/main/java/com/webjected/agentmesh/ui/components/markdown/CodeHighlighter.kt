package com.webjected.agentmesh.ui.components.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.webjected.agentmesh.ui.theme.AgentMeshExtendedColors
import com.webjected.agentmesh.ui.theme.DarkExtendedColors
import com.webjected.agentmesh.ui.theme.LightExtendedColors

/**
 * Lightweight, allocation-conscious syntax highlighter driven directly by
 * [AgentMeshExtendedColors] so code tokens remain consistent with the
 * Alabaster & Glacier (Light) and Obsidian & Luminous Glacier (Dark) theme.
 */
object CodeHighlighter {

    private val COMMON_KEYWORDS = setOf(
        "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum",
        "override", "private", "public", "internal", "protected", "suspend", "inline",
        "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "throw", "import", "package", "null", "true", "false", "is", "in", "as", "by",
        "def", "async", "await", "with", "yield", "lambda", "None", "True", "False",
        "function", "const", "let", "default", "new", "this", "typeof", "void",
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "UPDATE", "DELETE", "CREATE", "TABLE",
        "JOIN", "LEFT", "RIGHT", "ON", "ORDER", "GROUP", "BY", "LIMIT", "AS", "AND", "OR",
        "select", "from", "where", "insert", "into", "update", "delete", "create", "table",
        "echo", "export", "local", "then", "fi", "done", "esac", "static", "final", "extends",
        "implements", "super", "throws",
    )

    private val TOKEN_REGEX = Regex(
        pattern = buildString {
            append("""(?<comment>//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*|--[^\n]*)""")
            append("""|(?<string>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)""")
            append("""|(?<annotation>@[A-Za-z_][A-Za-z0-9_]*)""")
            append("""|(?<number>\b\d+(?:\.\d+)?(?:L|f|F)?\b)""")
            append("""|(?<ident>\b[A-Za-z_][A-Za-z0-9_]*\b)""")
        },
    )

    private const val MAX_HIGHLIGHT_CHARS = 64_000

    fun highlight(
        code: String,
        language: String,
        isDark: Boolean,
    ): AnnotatedString = highlight(
        code = code,
        language = language,
        colors = if (isDark) DarkExtendedColors else LightExtendedColors,
    )

    fun highlight(
        code: String,
        language: String,
        colors: AgentMeshExtendedColors,
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        if (code.length > MAX_HIGHLIGHT_CHARS) return AnnotatedString(code)
        val isJson = language.equals("json", ignoreCase = true)

        return buildAnnotatedString {
            append(code)
            for (match in TOKEN_REGEX.findAll(code)) {
                val range = match.range
                val groups = match.groups
                when {
                    groups["comment"] != null && !isJson -> {
                        addStyle(
                            SpanStyle(color = colors.codeComment, fontStyle = FontStyle.Italic),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["string"] != null -> {
                        val isJsonKey = isJson && isFollowedByColon(code, range.last + 1)
                        addStyle(
                            SpanStyle(color = if (isJsonKey) colors.codeTypeOrKey else colors.codeString),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["annotation"] != null -> {
                        addStyle(
                            SpanStyle(color = colors.codeTypeOrKey, fontWeight = FontWeight.Medium),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["number"] != null -> {
                        addStyle(
                            SpanStyle(color = colors.codeNumber),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["ident"] != null -> {
                        val word = match.value
                        when {
                            word in COMMON_KEYWORDS -> {
                                addStyle(
                                    SpanStyle(color = colors.codeKeyword, fontWeight = FontWeight.Medium),
                                    range.first,
                                    range.last + 1,
                                )
                            }
                            word.first().isUpperCase() && word.any { it.isLowerCase() } -> {
                                addStyle(
                                    SpanStyle(color = colors.codeTypeOrKey),
                                    range.first,
                                    range.last + 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    internal fun isFollowedByColon(code: String, startIndex: Int): Boolean {
        var idx = startIndex
        while (idx < code.length && code[idx].isWhitespace()) {
            idx++
        }
        return idx < code.length && code[idx] == ':'
    }
}
