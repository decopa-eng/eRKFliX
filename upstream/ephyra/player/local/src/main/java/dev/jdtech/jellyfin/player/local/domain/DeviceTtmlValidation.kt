package dev.jdtech.jellyfin.player.local.domain

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val TTML_NS = "http://www.w3.org/ns/ttml"
private val rootHint = Regex("""<(?:[A-Za-z_][\w.-]*:)?tt(?:\s|>)""")
private val prohibitedDeclaration = Regex("""<!\s*(DOCTYPE|ENTITY)\b""", RegexOption.IGNORE_CASE)
private val encodingDeclaration = Regex("""^\s*<\?xml\b[^?]*\bencoding\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)

internal fun looksLikeDeviceTtml(text: String): Boolean = rootHint.containsMatchIn(text.take(4096))

/** Validate a bounded local text TTML document without resolving external entities.
 * Native playback remains responsible for supported styling and timing semantics.
 */
internal fun validDeviceTtml(text: String): Boolean {
    // The importer writes UTF-8. Reject a conflicting XML declaration.
    val encoding = encodingDeclaration.find(text)?.groupValues?.get(1)
    if (encoding != null && !encoding.equals("UTF-8", ignoreCase = true)) return false
    if (prohibitedDeclaration.containsMatchIn(text)) return false
    return try {
        var depth = 0
        var root = false
        var bodyDepth = 0
        var paragraphDepth = 0
        var hasDialogue = false
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                throw SAXException("External entities are forbidden")

            override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                depth++
                if (depth > 64) throw SAXException("TTML nesting limit")
                if (depth == 1) {
                    root = uri == TTML_NS && localName == "tt"
                    if (!root) throw SAXException("Not a TTML root")
                }
                if (uri == TTML_NS && localName == "body" && depth == 2) bodyDepth = depth
                if (bodyDepth > 0 && uri == TTML_NS && localName == "p" &&
                    !attributes.getValue("begin").isNullOrBlank() &&
                    !attributes.getValue("end").isNullOrBlank()) paragraphDepth = depth
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (paragraphDepth > 0 && (start until start + length).any { !ch[it].isWhitespace() }) {
                    hasDialogue = true
                }
            }

            override fun endElement(uri: String, localName: String, qName: String) {
                if (depth == paragraphDepth) paragraphDepth = 0
                if (depth == bodyDepth) bodyDepth = 0
                depth--
            }
        }
        val parser = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
        }.newSAXParser()
        parser.parse(InputSource(StringReader(text)), handler)
        root && depth == 0 && hasDialogue &&
            AutoSyncSubtitleCueParser.parse(text, "subtitle.ttml").any { it.endTimeMs > it.startTimeMs }
    } catch (_: Exception) {
        false
    }
}
