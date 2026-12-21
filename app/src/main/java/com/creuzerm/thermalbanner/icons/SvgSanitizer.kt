package com.creuzerm.thermalbanner.icons

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class SvgSanitizeResult(
    val sanitizedSvg: String,
    val strippedElementCount: Int,
    val strippedAttributeCount: Int,
    val strippedDarkBackground: Boolean,
    val elementCount: Int
)

/**
 * Pure-Kotlin / standard-JAXP SVG allowlist sanitizer and thermal normalizer.
 * Safe to invoke on both JVM unit tests and Android API 26+ devices.
 */
object SvgSanitizer {
    const val MAX_SVG_BYTES = 512 * 1024
    const val MAX_ELEMENTS = 5000
    const val MAX_DEPTH = 48

    private val ALLOWED_ELEMENTS = setOf(
        "svg", "g", "path", "rect", "circle", "ellipse",
        "polygon", "polyline", "line", "defs", "clippath",
        "mask", "title", "desc"
    )

    private val ALLOWED_ATTRIBUTES = setOf(
        "xmlns", "viewbox", "width", "height",
        "x", "y", "x1", "y1", "x2", "y2",
        "cx", "cy", "r", "rx", "ry",
        "d", "points", "fill", "fill-rule", "fill-opacity",
        "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin",
        "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset",
        "stroke-opacity", "opacity", "transform", "id",
        "clip-path", "clip-rule", "mask", "preserveaspectratio"
    )

    private val FORBIDDEN_PROLOG_PATTERNS = listOf(
        "<!doctype",
        "<!entity",
        "<?xml-stylesheet"
    )

    private val UNSAFE_URI_SCHEMES = listOf(
        "javascript:",
        "vbscript:",
        "http://",
        "https://",
        "file://",
        "data:"
    )

    private val DARK_COLOR_TOKENS = setOf(
        "#000", "#000000", "black", "rgb(0,0,0)", "rgb(0, 0, 0)"
    )

    private val WHITE_COLOR_TOKENS = setOf(
        "#fff", "#ffffff", "white", "rgb(255,255,255)", "rgb(255, 255, 255)"
    )

    private data class SanitizedNode(
        val tagName: String,
        val attributes: LinkedHashMap<String, String>,
        val children: MutableList<SanitizedNode> = mutableListOf(),
        var textContent: String? = null
    )

    fun sanitize(rawSvg: String, normalizeDarkBackground: Boolean = true): SvgSanitizeResult {
        val rawBytes = rawSvg.toByteArray(Charsets.UTF_8)
        require(rawBytes.isNotEmpty()) { "SVG input is empty" }
        require(rawBytes.size <= MAX_SVG_BYTES) {
            "SVG exceeds maximum size of $MAX_SVG_BYTES bytes"
        }

        val lowerInput = rawSvg.lowercase()
        for (pattern in FORBIDDEN_PROLOG_PATTERNS) {
            require(!lowerInput.contains(pattern)) {
                "Disallowed XML declaration or prolog ($pattern)"
            }
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isValidating = false
            isExpandEntityReferences = false
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }

        val doc = ByteArrayInputStream(rawBytes).use { stream ->
            factory.newDocumentBuilder().parse(stream)
        }
        val rootElem = doc.documentElement
            ?: throw IllegalArgumentException("Missing SVG root element")
        require(rootElem.tagName.lowercase().substringAfter(':') == "svg") {
            "Root XML element must be <svg>, found <${rootElem.tagName}>"
        }

        var strippedElements = 0
        var strippedAttributes = 0
        var elementCount = 0

        fun walk(elem: Element, depth: Int): SanitizedNode? {
            require(depth <= MAX_DEPTH) { "SVG nesting exceeds maximum depth of $MAX_DEPTH" }
            val tag = elem.tagName.lowercase().substringAfter(':')
            if (tag !in ALLOWED_ELEMENTS) {
                strippedElements++
                return null
            }
            elementCount++
            require(elementCount <= MAX_ELEMENTS) {
                "SVG element count exceeds maximum of $MAX_ELEMENTS"
            }

            val attrs = LinkedHashMap<String, String>()
            val namedAttrs = elem.attributes
            for (i in 0 until namedAttrs.length) {
                val attr = namedAttrs.item(i)
                val attrNameLower = attr.nodeName.lowercase()
                val attrValue = attr.nodeValue ?: ""
                if (!isAllowedAttribute(attrNameLower, attrValue)) {
                    strippedAttributes++
                    continue
                }
                val canonicalKey = canonicalAttributeName(attrNameLower)
                attrs[canonicalKey] = attrValue
            }

            val node = SanitizedNode(tag, attrs)
            if (tag == "title" || tag == "desc") {
                val txt = elem.textContent?.trim()
                if (!txt.isNullOrEmpty()) {
                    node.textContent = txt
                }
                return node
            }

            val childNodes = elem.childNodes
            for (i in 0 until childNodes.length) {
                val child = childNodes.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val sanitizedChild = walk(child as Element, depth + 1)
                    if (sanitizedChild != null) {
                        node.children.add(sanitizedChild)
                    }
                }
            }
            return node
        }

        val root = walk(rootElem, 1)
            ?: throw IllegalArgumentException("Root <svg> element rejected")

        root.attributes["xmlns"] = "http://www.w3.org/2000/svg"
        if (!root.attributes.containsKey("viewBox")) {
            val w = parsePositiveSvgDimension(root.attributes["width"])
            val h = parsePositiveSvgDimension(root.attributes["height"])
            root.attributes["viewBox"] = if (w != null && h != null) {
                "0 0 ${formatDim(w)} ${formatDim(h)}"
            } else {
                "0 0 512 512"
            }
        }

        var strippedDarkBg = false
        if (normalizeDarkBackground) {
            strippedDarkBg = normalizeDarkBackgroundNodes(root)
        }

        val serialized = StringBuilder(rawBytes.size.coerceAtMost(64 * 1024))
        serializeNode(root, serialized)

        return SvgSanitizeResult(
            sanitizedSvg = serialized.toString(),
            strippedElementCount = strippedElements,
            strippedAttributeCount = strippedAttributes,
            strippedDarkBackground = strippedDarkBg,
            elementCount = elementCount
        )
    }

    private fun isAllowedAttribute(nameLower: String, value: String): Boolean {
        if (nameLower.startsWith("on")) return false
        if (nameLower !in ALLOWED_ATTRIBUTES) return false
        val valueLower = value.trim().lowercase()
        if (nameLower == "xmlns") {
            return valueLower == "http://www.w3.org/2000/svg"
        }
        val compactValue = valueLower.filterNot { it.isWhitespace() }
        for (scheme in UNSAFE_URI_SCHEMES) {
            if (compactValue.contains(scheme)) return false
        }
        return true
    }

    private fun canonicalAttributeName(nameLower: String): String = when (nameLower) {
        "viewbox" -> "viewBox"
        "preserveaspectratio" -> "preserveAspectRatio"
        else -> nameLower
    }

    private fun normalizeDarkBackgroundNodes(root: SanitizedNode): Boolean {
        val viewBoxDims = parseViewBoxDims(root.attributes["viewBox"])
        val hasWhiteForeground = containsWhitePaint(root)
        if (!hasWhiteForeground) return false

        var removed = false
        val iter = root.children.iterator()
        while (iter.hasNext()) {
            val child = iter.next()
            if (isFullBleedDarkBackground(child, viewBoxDims)) {
                iter.remove()
                removed = true
            }
        }
        if (removed) {
            rewriteWhiteToBlack(root)
        }
        return removed
    }

    private fun isFullBleedDarkBackground(
        node: SanitizedNode,
        viewBoxDims: Pair<Float, Float>?
    ): Boolean {
        val fillNorm = node.attributes["fill"]?.trim()?.lowercase()
        val isExplicitDark = fillNorm in DARK_COLOR_TOKENS
        val isImplicitBlackPath = fillNorm == null && node.tagName == "path"
        if (!isExplicitDark && !isImplicitBlackPath) return false

        if (node.tagName == "rect") {
            val x = node.attributes["x"]?.trim()?.toFloatOrNull() ?: 0f
            val y = node.attributes["y"]?.trim()?.toFloatOrNull() ?: 0f
            if (x > 1f || y > 1f) return false
            val wAttr = node.attributes["width"]?.trim()?.lowercase()
            val hAttr = node.attributes["height"]?.trim()?.lowercase()
            if (wAttr == "100%" && hAttr == "100%") return true
            val w = wAttr?.toFloatOrNull() ?: return false
            val h = hAttr?.toFloatOrNull() ?: return false
            val vbW = viewBoxDims?.first ?: 512f
            val vbH = viewBoxDims?.second ?: 512f
            return w >= vbW * 0.95f && h >= vbH * 0.95f
        }

        if (node.tagName == "path") {
            val d = node.attributes["d"]?.replace(Regex("[\\s,]+"), " ")?.trim()?.lowercase() ?: return false
            val vbW = viewBoxDims?.first?.toInt() ?: 512
            val vbH = viewBoxDims?.second?.toInt() ?: 512
            return d == "m0 0h${vbW}v${vbH}h0z" ||
                d == "m 0 0 h $vbW v $vbH h 0 z" ||
                d == "m0 0h512v512h0z" ||
                d == "m0 0l512 0l512 512l0 512z" ||
                d == "m0 0h${vbW}v${vbH}h-${vbW}z"
        }
        return false
    }

    private fun containsWhitePaint(node: SanitizedNode): Boolean {
        val fill = node.attributes["fill"]?.trim()?.lowercase()
        val stroke = node.attributes["stroke"]?.trim()?.lowercase()
        if (fill in WHITE_COLOR_TOKENS || stroke in WHITE_COLOR_TOKENS) {
            return true
        }
        return node.children.any { containsWhitePaint(it) }
    }

    private fun rewriteWhiteToBlack(node: SanitizedNode) {
        val fill = node.attributes["fill"]?.trim()?.lowercase()
        if (fill in WHITE_COLOR_TOKENS) {
            node.attributes["fill"] = "#000000"
        }
        val stroke = node.attributes["stroke"]?.trim()?.lowercase()
        if (stroke in WHITE_COLOR_TOKENS) {
            node.attributes["stroke"] = "#000000"
        }
        for (child in node.children) {
            rewriteWhiteToBlack(child)
        }
    }

    private fun parseViewBoxDims(viewBox: String?): Pair<Float, Float>? {
        if (viewBox.isNullOrBlank()) return null
        val parts = viewBox.trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
        if (parts.size < 4) return null
        return if (parts[2] > 0f && parts[3] > 0f) parts[2] to parts[3] else null
    }

    private fun parsePositiveSvgDimension(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removeSuffix("px").trim()
        val num = cleaned.toFloatOrNull() ?: return null
        return if (num > 0f) num else null
    }

    private fun formatDim(value: Float): String {
        val asInt = value.toInt()
        return if (asInt.toFloat() == value) asInt.toString() else value.toString()
    }

    private fun serializeNode(node: SanitizedNode, out: StringBuilder) {
        out.append('<').append(node.tagName)
        for ((k, v) in node.attributes) {
            out.append(' ').append(k).append("=\"")
            appendEscapedXml(v, out)
            out.append('"')
        }
        if (node.children.isEmpty() && node.textContent == null) {
            out.append("/>")
            return
        }
        out.append('>')
        if (node.textContent != null) {
            appendEscapedXml(node.textContent!!, out)
        }
        for (child in node.children) {
            serializeNode(child, out)
        }
        out.append("</").append(node.tagName).append('>')
    }

    private fun appendEscapedXml(value: String, out: StringBuilder) {
        for (ch in value) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(ch)
            }
        }
    }
}
