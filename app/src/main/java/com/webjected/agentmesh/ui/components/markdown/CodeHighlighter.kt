package com.webjected.agentmesh.ui.components.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * Lightweight, allocation-conscious syntax highlighter tuned for the
 * Alabaster & Glacier (Light) and Obsidian & Luminous Glacier (Dark) palettes.
 */
object CodeHighlighter {

    private data class Palette(
        val keyword: Color,
        val string: Color,
        val comment: Color,
        val number: Color,
        val typeOrKey: Color,
    )

    private val LightPalette = Palette(
        keyword = Color(0xFF1565A8),
        string = Color(0xFF1B8755),
        comment = Color(0xFF7B8794),
        number = Color(0xFFB45309),
        typeOrKey = Color(0xFF6B3FA0),
    )

    private val DarkPalette = Palette(
        keyword = Color(0xFF7CC4FA),
        string = Color(0xFF6DD58C),
        comment = Color(0xFF7A8694),
        number = Color(0xFFF6AD55),
        typeOrKey = Color(0xFFD6BCFA),
    )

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

    fun highlight(
        code: String,
        language: String,
        isDark: Boolean,
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val palette = if (isDark) DarkPalette else LightPalette
        val isJson = language.equals("json", ignoreCase = true)

        return buildAnnotatedString {
            append(code)
            for (match in TOKEN_REGEX.findAll(code)) {
                val range = match.range
                val groups = match.groups
                when {
                    groups["comment"] != null && !isJson -> {
                        // In bash/python/etc. '#' is a comment; avoid stripping '#' inside hex colors in CSS/Kotlin if needed
                        addStyle(
                            SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["string"] != null -> {
                        val afterIdx = range.last + 1
                        val isJsonKey = isJson && code.drop(afterIdx).trimStart().startsWith(":")
                        addStyle(
                            SpanStyle(color = if (isJsonKey) palette.typeOrKey else palette.string),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["annotation"] != null -> {
                        addStyle(
                            SpanStyle(color = palette.typeOrKey, fontWeight = FontWeight.Medium),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["number"] != null -> {
                        addStyle(
                            SpanStyle(color = palette.number),
                            range.first,
                            range.last + 1,
                        )
                    }
                    groups["ident"] != null -> {
                        val word = match.value
                        when {
                            word in COMMON_KEYWORDS -> {
                                addStyle(
                                    SpanStyle(color = palette.keyword, fontWeight = FontWeight.Medium),
                                    range.first,
                                    range.last + 1,
                                )
                            }
                            word.first().isUpperCase() && word.any { it.isLowerCase() } -> {
                                addStyle(
                                    SpanStyle(color = palette.typeOrKey),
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
}
