package pe.blesscker.lector.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Íconos de trazo copiados de los SVG de los mockups (24×24, trazo 2). */
object LectorIcons {
    private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = if (filled) SolidColor(Color.Black) else null,
                    stroke = if (filled) null else SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Back = icon("Back", "M15 18l-6-6 6-6")
    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Grid = icon(
        "Grid",
        "M5 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1z",
        "M14 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1z",
        "M5 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z",
        "M14 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z",
    )
    val Appearance = icon("Appearance", "M4 19l5-14h2l5 14", "M6.5 13h7", "M17 9.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5z M19.5 12v3")
    val RotateRight = icon("RotateRight", "M20 12a8 8 0 1 1 -2.3 -5.7", "M20 4v4h-4")
    val RotateLeft = icon("RotateLeft", "M4 12a8 8 0 1 0 2.3 -5.7", "M4 4v4h4")
    val Share = icon("Share", "M18 3.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5z", "M6 9.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5z", "M18 15.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5z", "M8.2 10.8l7.6 -4.1M8.2 13.2l7.6 4.1")
    val Info = icon("Info", "M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0 -18z", "M12 11v5M12 7.5v.01")
    val ToPdf = icon("ToPdf", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8z", "M14 3v5h5", "M12 11v6M9 14l3 3 3-3")
    val More = icon(
        "More",
        "M12 3.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0 -3.6z",
        "M12 10.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0 -3.6z",
        "M12 17.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0 -3.6z",
        filled = true,
    )
    val Continuous = icon("Continuous", "M7 3h10a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1V4a1 1 0 0 1 1 -1z", "M7 13h10a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1z")
    val SinglePage = icon("SinglePage", "M7 3h10a1 1 0 0 1 1 1v16a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1V4a1 1 0 0 1 1 -1z", "M9 8h6M9 12h6M9 16h4")
    val Moon = icon("Moon", "M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z")
    val Sun = icon("Sun", "M12 8a4 4 0 1 1 0 8a4 4 0 1 1 0 -8z", "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4 -1.4M17.7 6.3l1.4 -1.4")
    val Sepia = icon("Sepia", "M6 3h9l4 4v14H6z", "M15 3v4h4", "M9 12h6M9 16h6")
    val GoTo = icon("GoTo", "M4 12h12M12 6l6 6-6 6", "M20 5v14")
    val FilePdf = icon("FilePdf", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8z", "M14 3v5h5", "M9 13h6M9 17h4")
    val Image = icon("Image", "M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1z", "M8.5 7.5a1.5 1.5 0 1 1 0 3a1.5 1.5 0 1 1 0 -3z", "M20 15l-5-5L5 20")
    val Lock = icon("Lock", "M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1 -1 1H6a1 1 0 0 1 -1 -1v-8a1 1 0 0 1 1 -1z", "M8 11V7a4 4 0 0 1 8 0v4")
    val Shield = icon("Shield", "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z", "M9 12l2 2 4-4")
    val Rotate = icon("Rotate", "M4 12a8 8 0 1 0 2.3 -5.7", "M4 4v4h4")
    val Fit = icon("Fit", "M4 9V5a1 1 0 0 1 1 -1h4M15 4h4a1 1 0 0 1 1 1v4M20 15v4a1 1 0 0 1 -1 1h-4M9 20H5a1 1 0 0 1 -1 -1v-4")
    val Alert = icon("Alert", "M12 3l9.5 17H2.5z", "M12 10v4M12 17.5v.01")
    val Settings = icon(
        "Settings",
        "M12 9a3 3 0 1 1 0 6a3 3 0 1 1 0 -6z",
        "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1 -2.8 2.8l-.1-.1a1.7 1.7 0 0 0 -1.8 -.3 1.7 1.7 0 0 0 -1 1.5V21a2 2 0 1 1 -4 0v-.1a1.7 1.7 0 0 0 -1.1 -1.5 1.7 1.7 0 0 0 -1.8 .3l-.1.1a2 2 0 1 1 -2.8 -2.8l.1-.1a1.7 1.7 0 0 0 .3 -1.8 1.7 1.7 0 0 0 -1.5 -1H3a2 2 0 1 1 0 -4h.1a1.7 1.7 0 0 0 1.5 -1.1 1.7 1.7 0 0 0 -.3 -1.8l-.1-.1a2 2 0 1 1 2.8 -2.8l.1.1a1.7 1.7 0 0 0 1.8 .3H9a1.7 1.7 0 0 0 1 -1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8 -.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0 -.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0 -1.5 1z",
    )
    val Search = icon("Search", "M11 4a7 7 0 1 1 0 14a7 7 0 1 1 0 -14z", "M20 20l-4 -4")
    val Folder = icon("Folder", "M3 7a2 2 0 0 1 2 -2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2z")
    val FolderPlus = icon("FolderPlus", "M3 7a2 2 0 0 1 2 -2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2z", "M12 10v6M9 13h6")
    val Star = icon("Star", "M12 3.5l2.6 5.3 5.9 .9 -4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9 -.9z")
    val StarFilled = icon("StarFilled", "M12 3.5l2.6 5.3 5.9 .9 -4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9 -.9z", filled = true)
    val Plus = icon("Plus", "M12 5v14M5 12h14")
    val Remove = icon("Remove", "M4 7h16", "M10 11v6M14 11v6", "M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2 -2l1 -12", "M9 7V4h6v3")
    val Bookmark = icon("Bookmark", "M7 3h10a1 1 0 0 1 1 1v17l-6 -4 -6 4V4a1 1 0 0 1 1 -1z")
    val BookmarkFilled = icon("BookmarkFilled", "M7 3h10a1 1 0 0 1 1 1v17l-6 -4 -6 4V4a1 1 0 0 1 1 -1z", filled = true)
    val Print = icon("Print", "M7 9V3h10v6", "M6 18H4a1 1 0 0 1 -1 -1v-6a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v6a1 1 0 0 1 -1 1h-2", "M7 14h10v7H7z")
    val ListIcon = icon("List", "M9 6h11M9 12h11M9 18h11", "M4.5 6h.01M4.5 12h.01M4.5 18h.01")
    val ChevronRight = icon("ChevronRight", "M9 6l6 6-6 6")
    val ChevronUp = icon("ChevronUp", "M6 15l6-6 6 6")
    val ChevronDown = icon("ChevronDown", "M6 9l6 6 6-6")
    val FileText = icon("FileText", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8z", "M14 3v5h5", "M9 12h6M9 16h6")
    val FileDoc = icon("FileDoc", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8z", "M14 3v5h5", "M8.5 12l1.25 5 1.25 -3.5 1.25 3.5 1.25 -5")
    val FileSheet = icon("FileSheet", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8z", "M14 3v5h5", "M8 11h8v7H8z", "M8 14.5h8M12 11v7")
    val Edit = icon("Edit", "M4 20h4l10.5 -10.5a2.1 2.1 0 0 0 -3 -3L5 17v3z", "M13.5 6.5l3 3")
    val Navigate = icon("Navigate", "M4 6h16M4 12h10M4 18h7")
    val Undo = icon("Undo", "M9 14L4 9l5-5", "M4 9h11a5 5 0 0 1 0 10h-3")
    val Redo = icon("Redo", "M15 14l5-5-5-5", "M20 9H9a5 5 0 0 0 0 10h3")
    val Highlight = icon("Highlight", "M9 11l-5 5v4h4l5-5", "M14 6l4 4-5 5-4-4z")
    val Underline = icon("Underline", "M7 4v6a5 5 0 0 0 10 0V4M5 20h14")
    val Pen = icon("Pen", "M4 20l4-1 11-11-3-3L5 16z")
    val TextTool = icon("TextTool", "M5 6V4h14v2M12 4v16M9 20h6")
    val EditText = icon("EditText", "M4 7V5h10v2M9 5v14M7 19h4", "M14 19l1-3 5-5 2 2-5 5z")
    val Note = icon("Note", "M4 4h16v12l-4 4H4z", "M16 20v-4h4")
    val Eraser = icon("Eraser", "M8 20h12M5 15l9-9 5 5-9 9H7z")
    val ChevronLeft = icon("ChevronLeft", "M15 6l-6 6 6 6")
    val Signature = icon("Signature", "M3 16c2.5 0 3.5-8 6-8 2 0 0 8 3 8 2 0 2.5-3 4.5-3 1.5 0 2 2 4.5 2", "M3 20h18")
    val Crop = icon("Crop", "M6 2v16h16M2 6h16v16")
    val FillSheet = icon("FillSheet", "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5")
    val CenterIt = icon("CenterIt", "M12 3v18M3 12h18", "M8 7h8a1 1 0 0 1 1 1v8a1 1 0 0 1 -1 1H8a1 1 0 0 1 -1 -1V8a1 1 0 0 1 1 -1z")
    val Rotate90 = icon("Rotate90", "M20 12a8 8 0 1 1 -2.3 -5.7", "M20 4v5h-5")
    val Trash = icon("Trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13")
    val Tools = icon("Tools", "M14.7 6.3a4 4 0 0 0 -5.4 5.4L4 17v3h3l5.3 -5.3a4 4 0 0 0 5.4 -5.4l-2.5 2.5 -2.4 -.6 -.6 -2.4z")
    val Merge = icon("Merge", "M4 3h6a1 1 0 0 1 1 1v9a1 1 0 0 1 -1 1H4a1 1 0 0 1 -1 -1V4a1 1 0 0 1 1 -1z", "M14 10h6a1 1 0 0 1 1 1v9a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1v-9a1 1 0 0 1 1 -1z")
    val Split = icon("Split", "M5 3h14a1 1 0 0 1 1 1v16a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V4a1 1 0 0 1 1 -1z", "M4 12h2M9 12h2M14 12h2M19 12h1")
    val Compress = icon("Compress", "M8 4l4 4 4-4M8 20l4-4 4 4M4 12h16")
    val Reorder = icon("Reorder", "M7 4v16M4 7l3-3 3 3M17 20V4M14 17l3 3 3-3")
    val Export = icon("Export", "M12 3v12M7 8l5-5 5 5M5 15v5h14v-5")
    val Camera = icon("Camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M12 9.5a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0 -7z")
    val DragHandle = icon("DragHandle", "M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01")

    val Book = icon("Book", "M3 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0 -2 -2H3z", "M21 5h-6a3 3 0 0 0 -3 3v12a2 2 0 0 1 2 -2h7z")
    val Listen = icon("Listen", "M11 5L6 9H3v6h3l5 4z", "M15.5 8.5a5 5 0 0 1 0 7M18.5 5.5a9 9 0 0 1 0 13")
    val TextSize = icon("TextSize", "M3 19l5-13 5 13M5 14h6M15 19l3-8 3 8M16 16.5h4")
    val Play = icon("Play", "M7 5v14l12-7z", filled = true)
    val Pause = icon("Pause", "M7 5h2a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1V6a1 1 0 0 1 1 -1z", "M15 5h2a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1V6a1 1 0 0 1 1 -1z", filled = true)
    val PrevSentence = icon("PrevSentence", "M18 6v12l-9-6zM6 6h2v12H6z", filled = true)
    val NextSentence = icon("NextSentence", "M6 6v12l9-6zM16 6h2v12h-2z", filled = true)
    val Stop = icon("Stop", "M7 6h10a1 1 0 0 1 1 1v10a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1V7a1 1 0 0 1 1 -1z", filled = true)
}
