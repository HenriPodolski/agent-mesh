package com.webjected.agentmesh

import com.webjected.agentmesh.data.text.AppText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.net.SocketTimeoutException
import javax.xml.parsers.DocumentBuilderFactory

/** Real texts from `res/values*` for JVM tests, which have no Android resources. */
object TestTexts {
    private val resDir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    data class Texts(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    /** `values` (English) and every `values-xx` folder with texts. */
    val folders: List<String> = resDir.listFiles().orEmpty()
        .filter { File(it, "strings.xml").isFile }.map { it.name }.sorted()

    fun load(folder: String): Texts {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(resDir, "$folder/strings.xml")).documentElement
        fun elements(parent: Element, tag: String) = parent.getElementsByTagName(tag).let { nodes ->
            List(nodes.length) { nodes.item(it) as Element }
        }
        fun text(element: Element) = element.textContent.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n")
        return Texts(
            strings = elements(root, "string").filter { folder != "values" || it.getAttribute("translatable") != "false" }
                .associate { it.getAttribute("name") to text(it) },
            plurals = elements(root, "plurals").associate { plural ->
                plural.getAttribute("name") to elements(plural, "item").associate { it.getAttribute("quantity") to text(it) }
            },
        )
    }

    fun installEnglish() {
        val texts = load("values")
        val names = (R.string::class.java.fields + R.plurals::class.java.fields).associate { it.getInt(null) to it.name }
        fun fill(text: String, args: Array<out Any>) = if (args.isEmpty()) text else text.format(*args)
        AppText.install(object : AppText.Source {
            override fun string(id: Int, args: Array<out Any>) = fill(texts.strings.getValue(names.getValue(id)), args)
            override fun plural(id: Int, count: Int, args: Array<out Any>): String {
                val forms = texts.plurals.getValue(names.getValue(id))
                return fill((if (count == 1) forms["one"] else null) ?: forms.getValue("other"), args)
            }
        })
    }
}

class TranslationsTest {
    private val placeholder = Regex("""%(\d+\$)?[.\d]*[a-zA-Z]""")
    private val english = TestTexts.load("values")
    private val others = TestTexts.folders.filter { it != "values" }.associateWith(TestTexts::load)

    @Test
    fun everyTextExistsInEveryLanguage() {
        assertEquals(11, others.size)
        others.forEach { (folder, texts) ->
            assertEquals(folder, english.strings.keys, texts.strings.keys)
            assertEquals(folder, english.plurals.keys, texts.plurals.keys)
            assertTrue(folder, (texts.strings.values + texts.plurals.values.flatMap { it.values }).none { it.isBlank() })
        }
    }

    @Test
    fun placeholdersMatchEnglish() {
        fun found(text: String) = placeholder.findAll(text.replace("%%", "")).map { it.value }.toSortedSet().toList()
        others.forEach { (folder, texts) ->
            texts.strings.filterKeys { it != "about_tip_subtitle" }.forEach { (key, text) ->
                assertEquals("$folder/$key", found(english.strings.getValue(key)), found(text))
            }
            texts.plurals.forEach { (key, forms) ->
                val expected = found(english.plurals.getValue(key).getValue("other"))
                forms.forEach { (quantity, text) -> assertEquals("$folder/$key/$quantity", expected, found(text)) }
            }
        }
    }

    /** A text that reads the same in all languages was most likely never translated. */
    @Test
    fun noSentenceIsLeftInEnglish() {
        val namesAndFormatsOnly = setOf("drawer_tagline", "attach_doc_subtitle", "models_section_cloud")
        val leftovers = (english.strings - namesAndFormatsOnly).filter { (key, text) ->
            text.count { it == ' ' } >= 3 && others.values.count { it.strings[key] == text } >= 2
        }
        assertEquals(emptyMap<String, String>(), leftovers)
    }

    @Test
    fun networkErrorsAreExplainedInsteadOfShowingTheSystemMessage() {
        TestTexts.installEnglish()
        assertEquals(english.strings["error_timeout"], AppText.forError(SocketTimeoutException("timeout")))
        assertEquals("Server says no", AppText.forError(IllegalStateException("Server says no")))
        assertEquals(english.strings["error_unexpected"], AppText.forError(IllegalStateException()))
    }
}
