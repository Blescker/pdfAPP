package pe.blesscker.lector.core.office

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Árbol XML mínimo: nombre local, espacio de nombres, atributos (por nombre local) y
 * contenido mezclado (elementos y texto). El parser de Android no resuelve entidades externas.
 */
class XNode(val ns: String, val name: String, val attrs: Map<String, String>) {
    val content = ArrayList<Any>(2)
    val children: Sequence<XNode> get() = content.asSequence().filterIsInstance<XNode>()

    fun attr(local: String): String? = attrs[local]
    fun child(local: String): XNode? = children.firstOrNull { it.name == local }
    fun all(local: String): Sequence<XNode> = children.filter { it.name == local }

    /** Todos los descendientes (en orden). */
    fun descendants(): Sequence<XNode> = sequence {
        for (c in children) { yield(c); yieldAll(c.descendants()) }
    }

    /** Texto directo e interno, concatenado. */
    fun text(): String = buildString { appendText(this@XNode) }

    private fun StringBuilder.appendText(n: XNode) {
        for (c in n.content) if (c is String) append(c) else appendText(c as XNode)
    }

    override fun toString() = "<$name>"
}

object XmlTree {
    fun parse(bytes: ByteArray): XNode {
        val p = newParser(bytes)
        val root = XNode("", "#root", emptyMap())
        val stack = ArrayDeque<XNode>().apply { addLast(root) }
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> {
                    val attrs = HashMap<String, String>(p.attributeCount * 2)
                    for (i in 0 until p.attributeCount) attrs[p.getAttributeName(i)] = p.getAttributeValue(i)
                    val node = XNode(p.namespace.orEmpty(), p.name, attrs)
                    stack.last().content += node
                    stack.addLast(node)
                }
                XmlPullParser.END_TAG -> stack.removeLast()
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                    val t = p.text
                    if (!t.isNullOrEmpty()) stack.last().content += t
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return root
    }

    fun newParser(bytes: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(ByteArrayInputStream(bytes), null)
    }
}
