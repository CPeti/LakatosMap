package com.pczumbel.navigator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** Every language has every text, with the same values filled in. */
class TranslationTest {

    private fun texts(folder: String): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml")).documentElement
        val out = LinkedHashMap<String, String>()
        fun add(name: String, text: String) = check(out.put(name, text) == null) { "$name is there twice" }
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            if (e.getAttribute("translatable") == "false") continue
            if (e.tagName == "plurals") {
                val items = e.getElementsByTagName("item")
                for (j in 0 until items.length) {
                    val item = items.item(j) as Element
                    add(e.getAttribute("name") + "/" + item.getAttribute("quantity"), item.textContent)
                }
            } else {
                add(e.getAttribute("name"), e.textContent)
            }
        }
        return out
    }

    /** Which argument is shown as what: "%s" is argument 1. */
    private fun placeholders(text: String) =
        Regex("%(?:(\\d+)\\$)?[,.\\d]*([a-z])").findAll(text)
            .map { (it.groupValues[1].ifEmpty { "1" }) + it.groupValues[2] }.toSortedSet()

    private val english = texts("values")

    @Test fun everyLanguageIsComplete() {
        Language.entries.filter { it != Language.ENGLISH }.forEach { language ->
            val translated = texts("values-${language.code}")
            assertEquals(language.label, english.keys, translated.keys)
            translated.forEach { (name, text) ->
                assertTrue("$name is empty", text.isNotBlank())
                assertEquals("$name in ${language.label}", placeholders(english.getValue(name)), placeholders(text))
            }
        }
    }

    @Test fun coordinatesKeepDecimalPoints() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale("hu", "HU"))
            assertEquals("47.532900, 19.016100", coordinates(47.5329, 19.0161))
        } finally {
            Locale.setDefault(before)
        }
    }
}
