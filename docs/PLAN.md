# Plan por fases

Cada fase termina con: compila sin advertencias nuevas, pruebas en verde, Manifest combinado sin `INTERNET`, commit, nota en `docs/PROGRESO.md` con cómo probarla. Espera el OK del dueño antes de seguir.

Mockup de referencia entre corchetes, en `docs/mockups/`.

## Fase 0. Proyecto base
- Proyecto Kotlin + Compose + Material 3, una Activity, Navigation Compose.
- Tema claro y oscuro con los colores de `CLAUDE.md`; sigue el tema del sistema por defecto.
- Ícono adaptativo, monocromo y splash desde `docs/icono/res` (core-splashscreen).
- Manifest con `INTERNET` eliminado (`tools:node="remove"`). Una tarea Gradle o prueba que falle si el Manifest combinado tiene `INTERNET`.
- Interfaz `PdfEngine` (abrir, contar páginas, renderizar miniatura, buscar, índice) para no atar la app a una librería.

## Fase 1. Abrir y leer [Lector.html]
- Abrir con `ACTION_OPEN_DOCUMENT` y guardar el permiso persistente del URI.
- Recibir `ACTION_VIEW` de `application/pdf` para que la app salga en "Abrir con" de otras apps.
- Visor con androidx.pdf: zoom con pellizco y doble toque, vista continua o por página, barra inferior con "34 / 120" y deslizador.
- Recordar la última página y el zoom por documento.
- PDF con contraseña: pedirla en un diálogo; no guardarla.
- Color de página: normal, sepia y nocturna (invertida respetando imágenes en lo posible).
- Pantalla completa al tocar la página: se ocultan las barras.

## Fase 2. Biblioteca [Biblioteca.html]
- Room: documentos abiertos (URI, nombre, páginas, tamaño, última página, fecha, favorito).
- Pestañas Recientes, Favoritos y Carpetas. Carpetas = carpetas elegidas con `ACTION_OPEN_DOCUMENT_TREE`, sin pedir permisos de almacenamiento.
- Tarjeta "Seguir leyendo" con barra de progreso.
- Miniatura de la primera página (caché en disco interno).
- Buscar por nombre. Menú de cada archivo: favorito, compartir, quitar de recientes, información.
- Sello "Sin anuncios · Sin rastreo · Funciona sin internet" fijo, tal como el mockup.

## Fase 3. Navegar y buscar [Notas.html, Busqueda.html]
- Panel Navegar: marcadores, índice (outline del PDF) y miniaturas en cuadrícula; la página actual resaltada.
- Marcadores con nombre editable, guardados en Room.
- Búsqueda en el texto: contador "2 de 9", anterior y siguiente, hoja de resultados con fragmento y número de página, resaltado en la página.
- Mensaje claro cuando el PDF es un escaneo sin texto.

## Fase 4. Ajustes, compartir, imprimir, otros archivos [Ajustes.html]
- Ajustes: tema de la app, color de página, desplazamiento, mantener pantalla encendida, borrar la lista de recientes.
- Tarjeta "Lo que esta app nunca hace" (texto fijo del mockup).
- Compartir (FileProvider) e imprimir (PrintManager).
- Abrir JPG, PNG, WEBP y TXT en un visor simple.

## Fase 5. Anotar [Anotar.html]
- Herramientas: resaltar y subrayar (se pegan al texto), lápiz, texto, nota adhesiva, borrar; 5 colores; deshacer y rehacer.
- Base: `EditablePdfViewerFragment` / tinta de androidx.pdf si cubre todo; si no, capa propia y escritura con PdfBox.
- Guardar como anotaciones PDF estándar, para que se vean en otros lectores. "Guardar" (con confirmación) o "Guardar copia".

## Fase 6. Firmar [Firmar.html]
- Dibujar firma en un panel, varias firmas guardadas (PNG con transparencia, solo en la app).
- Colocar sobre la página: mover, escalar, con las mismas guías del lienzo (Fase 8) y la guía "Sobre la línea" cuando la base de la firma queda sobre una línea horizontal del PDF (si se puede detectar).
- Al aplicar: incrustar con PdfBox y guardar copia. Es una firma dibujada, no una firma digital con certificado; dilo en la ayuda.

## Fase 7. Herramientas [Herramientas.html, Exportar.html]
- Unir varios PDF (ordenar arrastrando), dividir por rangos o cada N páginas, rotar páginas, reordenar y borrar páginas.
- Comprimir: niveles Baja, Media, Alta, recodificando imágenes; mostrar tamaño antes y después.
- Exportar páginas a PNG o JPG: todas, la actual o un rango; 150 o 300 ppp; carpeta elegida con el selector.
- Todo en segundo plano con progreso y opción de cancelar. Nunca se toca el original.

## Fase 8. Imagen a PDF con lienzo y escanear [Lienzo.html, Escanear.html]
Lienzo:
- Hoja A4, Carta o "Ajustar a imagen"; vertical u horizontal; margen de 10 mm editable.
- Varias imágenes y varias páginas (tira de páginas abajo, "Añadir imagen").
- Mover, escalar con asas (manteniendo proporción, sin ella con un modificador), rotar con el asa superior.
- **Guías que se pegan:** centro vertical y horizontal de la hoja, márgenes, bordes de la hoja y bordes/centros de otras imágenes. Umbral de 8 dp; al entrar en el umbral la imagen se pega, aparece la línea naranja y la etiqueta ("Centro", "Margen"), y vibra un toque corto. Rotación que se pega a 0, 90, 180 y 270 grados (±5°).
- Botones Rotar 90°, Recortar, Llenar hoja y Centrar.
- La lógica de guías va en una clase pura de Kotlin con pruebas unitarias (posición de entrada, lista de guías, salida ajustada).
- Crear PDF con PdfBox respetando la posición en milímetros; calidad de imagen elegible.
Escanear:
- CameraX con vista previa, detección de bordes propia y captura automática cuando el documento está quieto; ajuste manual de las 4 esquinas.
- Corrección de perspectiva, filtros Original, Documento (blanco y negro limpio) y Gris.
- Varias páginas, luego pasa al lienzo para ordenar y crear el PDF.
- Antes de usar ML Kit Document Scanner (Google Play Services), pregunta al dueño.

## Fase 9. Modo lectura y leer en voz alta [ModoLectura.html, Voz.html]
- Modo lectura: extraer texto por página (PdfBox `PDFTextStripper` o el texto de androidx.pdf) y mostrarlo fluido. Tamaño, letra serif/sans, interlínea, fondo blanco/sepia/negro. Aviso cuando la página no tiene texto.
- Voz: TextToSpeech con voces del teléfono, frase actual resaltada y palabra subrayada, anterior/siguiente frase, velocidad, elegir voz, apagar en X minutos. Servicio en primer plano con notificación y controles; sigue con la pantalla apagada.

## Fase 10. Word, Excel y OpenOffice en vista simple
- DOCX, XLSX, ODT, ODS: leer el XML dentro del zip y mostrar texto con formato básico, tablas e imágenes. No idéntico al original; decirlo en la pantalla.
- Sin motores pesados (nada de LibreOffice). Mantener el APK cerca de su tamaño actual.
- Opción "Convertir a PDF" desde esa vista (render simple).
