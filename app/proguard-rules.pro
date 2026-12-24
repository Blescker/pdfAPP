# Reglas propias de Lector. androidx.pdf trae sus propias reglas de consumidor.

# PdfPages apaga por reflexión el dibujo del letrero flotante "1 / 2" de PdfView.
-keepclassmembers class androidx.pdf.view.PdfView {
    public void setEnableDefaultFastScrollerRendering$pdf_viewer(boolean);
}

# PdfBox-Android: el decodificador JPEG 2000 es opcional y no lo incluimos (solo leemos el índice).
-dontwarn com.gemalto.jp2.**
