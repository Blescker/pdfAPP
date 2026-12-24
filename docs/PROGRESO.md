# Progreso

El agente anota aquí qué quedó en cada fase y cómo probarlo.

## Fase 0 + Fase 1 (+ visor de imágenes adelantado de la Fase 4) — 2026-12-23

### Qué quedó
**Base (Fase 0)**
- Kotlin + Compose + Material 3, una Activity (`MainActivity`, `singleTask`), Navigation Compose (`home`, `reader?uri=`, `image?uri=`).
- Tema claro/oscuro con los colores de los mockups, sigue al sistema. Inter empaquetada (`res/font/inter.ttf`, OFL). Títulos de documento en serif del sistema.
- Ícono adaptativo, monocromo y splash (`core-splashscreen`) copiados de `docs/icono/res`.
- Sin internet: `tools:node="remove"` para INTERNET, ACCESS_NETWORK_STATE y permisos de almacenamiento.
  Tarea Gradle `verify<Variante>Permissions`: lee el Manifest combinado y **falla el build** si aparece un permiso fuera de la lista
  (CAMERA, POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK). Corre antes de `assemble*` y de las pruebas.
- `allowBackup=false` y reglas de extracción que excluyen todo: nada sale a la nube de Google.
- `PdfEngine` / `PdfDoc` (abrir, nº de páginas, tamaño de página, miniatura, búsqueda, índice). Implementación: `AndroidxPdfEngine` (androidx.pdf 1.0.0-beta01, renderizado en un proceso aislado).
- Inyección manual (`AppContainer` en `LectorApp`).

**Lector (Fase 1)**
- Abrir con `ACTION_OPEN_DOCUMENT` y permiso persistente de URI.
- "Abrir con" (`ACTION_VIEW`) y "Compartir" (`ACTION_SEND`) para PDF e imágenes.
- Visor `PdfView` de androidx.pdf: pellizcar y doble toque para zoom.
- Vista **Continua** o **Por página** (en "por página" la hoja entra entera y al soltar encaja en la siguiente/anterior; si hiciste zoom para leer un detalle, no la mueve).
- Barra inferior "34 / 120" con deslizador, botón de vista, color de página e "Ir a página".
- Recuerda página, punto y zoom por documento (DataStore, clave = hash del URI). Sobrevive a girar el teléfono.
- PDF con contraseña: diálogo; la contraseña no se guarda nunca. Avisa si es incorrecta.
- Color de página: Normal, Sepia y Nocturno (invierte y rota el tono, así las fotos conservan sus colores). Se aplica con filtro de color en GPU.
- Pantalla completa al tocar la página (se ocultan barras de la app y del sistema; atrás sale de pantalla completa).

**Imágenes (adelantado)**
- JPG, PNG, WEBP (y lo que decodifique Android: HEIC, AVIF, GIF fijo…). Respeta la orientación EXIF.
- Se decodifica con un máximo de 4096 px de lado largo para no agotar memoria.
- Pellizcar, arrastrar, doble toque para acercar/alejar, toque para ocultar la barra.

### Pruebas
- 27 pruebas (unitarias + 2 de UI con Robolectric): tipo de archivo, posición de lectura, cálculo de zoom/página actual/encaje,
  matrices de color, tamaño de imagen y límites de arrastre, barra "34 / 120" e inicio.
- `./gradlew assembleDebug assembleRelease testDebugUnitTest lintDebug` → OK.
- Manifest combinado revisado: sin INTERNET ni ACCESS_NETWORK_STATE.

### Cómo probarlo en el teléfono
1. Conecta el teléfono con depuración USB y corre: `./gradlew installDebug` (o abre el proyecto en Android Studio y dale Run).
   También puedes copiar `app/build/outputs/apk/debug/app-debug.apk` al teléfono e instalarlo.
2. Inicio → "Abrir PDF": elige un PDF largo. Prueba pellizcar, doble toque, el deslizador y "Ir a página".
3. Sal y vuelve a abrir el mismo PDF: debe quedar en la misma página y zoom. Gira el teléfono: no debe saltar.
4. "Continua" ↔ "Por página": en por página desliza un poco hacia arriba; debe encajar en la siguiente.
5. Color: Sepia y Nocturno con un PDF que tenga fotos (las fotos deben verse con sus colores, no en negativo).
6. Toca la página: barras ocultas. Toca otra vez o pulsa atrás para volver.
7. Un PDF con contraseña: pon una incorrecta (debe avisar) y luego la correcta.
8. Desde WhatsApp/Archivos: "Abrir con → Lector" un PDF y una foto. "Compartir → Lector" también.
9. Inicio → "Abrir imagen": una foto vertical del celular (debe salir derecha), pellizca y doble toque.
10. Modo avión: todo debe funcionar igual.

### Límites conocidos
- **No pude probarlo en un teléfono** (no había ninguno conectado). La lógica está probada, pero el comportamiento real del visor
  (restaurar posición, encaje por página, filtro nocturno) hay que verificarlo en el paso anterior.
- androidx.pdf no da el índice (outline): lo haré con PdfBox en la Fase 3. La búsqueda ya está en el motor; la pantalla llega en la Fase 3.
- En teléfonos con Android 11/12 sin la actualización de extensiones de SDK nivel 13, androidx.pdf usa un renderizador de respaldo que **no abre PDF con contraseña** (mostrará error).
- La barra superior se superpone al borde superior de la primera página (como en el mockup); en pantalla completa desaparece.
- El APK debug pesa ~42 MB (Compose sin minificar); el release minificado pesa ~4.4 MB.

## Correcciones tras la primera prueba (v0.2)

Lo que reportó el dueño y lo que se cambió:

- **La barra superior tapaba la página.** Ahora el visor reserva el espacio de las barras (padding del PdfView
  con `clipToPadding=false`): la hoja entera se ve sin tener que ocultarlas. Al tocar, se ocultan y queda pantalla completa.
- **Un PDF de una hoja quedaba pegado arriba.** El contenido corto se centra en vertical.
- **Lag al desplazar y al abrir.** El guardado de posición ya no relanza una corrutina por fotograma (se guarda cada 700 ms
  como máximo), los ajustes del PdfView solo se aplican cuando cambian y el documento aparece con un fundido corto en vez
  de mostrarse saltando de zoom. Al arrastrar rápido, androidx.pdf puede mostrar un momento la página en baja resolución.
- **No se veían las opciones.** Barra inferior como el mockup: contador `N / total` (toca para ir a una página), deslizador
  y **Miniaturas · Continua/Por página · Nocturno · Apariencia**. El panel **Apariencia** tiene: color de página
  (Normal/Sepia/Nocturno), vista y **tema de la app (Sistema/Claro/Oscuro)**, que se recuerda.
- **Miniaturas:** cuadrícula con la página actual marcada; toca una para saltar.
- **Imágenes:** girar a la izquierda/derecha, **convertir a PDF** (hoja A4 con margen o del tamaño de la imagen; se guarda una
  copia nueva con el selector del sistema y luego se ofrece abrirla), compartir y detalles (nombre, resolución, tamaño, tipo).
  El PDF se escribe con un generador propio mínimo (JPEG incrustado, sin dependencias).

Pruebas: 33 unitarias/UI (nuevas: estructura del PDF generado y su tabla xref, tamaños de hoja, giro de imagen, barras no
cuentan como zona visible). Manifest combinado: sin INTERNET.

APK: `Lector-0.2.apk` en la raíz del proyecto (instala encima de la 0.1).

## v0.3
- Quitado el letrero flotante "1 / 2" (y su asa) que androidx.pdf dibuja sobre la página al desplazarse: tapaba texto.
  El número queda solo en la barra inferior. Usa un ajuste que androidx.pdf marca como restringido, aislado en `PdfPages.kt`.
- Imagen girada ya no se deforma: conserva su proporción y cabe entera entre las barras.
APK: `Lector-0.3.apk`.

## v0.4: Fases 2, 3 y 4 + arreglo del letrero "1 / 2" (2026-12-24)

APK: `Lector-0.4.apk` en la raíz del proyecto (release, minificado, firmado con la clave de depuración). Se instala encima de la 0.3.

### Arreglo del letrero flotante "1 / 2"
En la 0.3 seguía saliendo. Ahora se apaga de tres maneras a la vez, por si el visor lo vuelve a crear:
se oculta en cada dibujado, sus dibujos (barra y globo) son transparentes, y se desactiva su dibujado interno
(un método interno de androidx.pdf, llamado por reflexión y protegido en `proguard-rules.pro`; comprobado en el `mapping.txt` del release).

### Fase 2: Biblioteca
- Inicio nuevo: buscador por nombre (sin importar tildes ni mayúsculas), pestañas **Recientes · Favoritos · Carpetas** y botón **Abrir** (PDF, imagen o TXT).
- **Seguir leyendo**: tarjeta con el último PDF a medias y barra de progreso.
- Cada fila: miniatura de la primera página (guardada en caché en disco, WEBP), páginas, tamaño y cuándo se abrió ("hoy", "ayer", "lunes", "12 mar").
- Menú ⋮: favorito, compartir, quitar de recientes, información.
- **Carpetas**: "Añadir carpeta" usa el selector del sistema (`ACTION_OPEN_DOCUMENT_TREE`), sin permiso de almacenamiento. Se navega por subcarpetas
  y muestra solo PDF, imágenes y TXT. Atrás sube un nivel.
- Todo en Room (`biblioteca.db`), dentro de la app. Si un archivo ya no se puede abrir (se borró o se movió), avisa y ofrece quitarlo.
- Al quitar un archivo de la biblioteca se libera también el permiso de lectura que guardaba.

### Fase 3: Navegar y buscar
- Barra superior del lector: **Buscar**, **Marcador** (marca/desmarca la página actual) y ⋮.
- Botón **Navegar** en la barra inferior (reemplaza a Miniaturas) con tres pestañas:
  - **Marcadores**: lista con nombre editable y "pág. N"; borrar; "Marcar la página N".
  - **Índice**: el índice del PDF con sus niveles; resalta la sección donde estás. Si no tiene: "Este PDF no tiene índice".
  - **Miniaturas**: la cuadrícula de antes, con la página actual resaltada.
- **Búsqueda**: contador "2 de 9", anterior/siguiente, las coincidencias marcadas en amarillo sobre la página (la actual en naranja),
  "9 resultados en 5 páginas" → hoja con cada resultado ("pág. 35" y el fragmento con la palabra en negrita).
  Si el PDF es un escaneo sin texto lo dice en vez de "0 resultados".

### Fase 4: Ajustes, compartir, imprimir, otros archivos
- **Ajustes** (ícono de engranaje en Inicio): tema de la app, color de la página, desplazamiento, mantener la pantalla encendida,
  tarjeta "Lo que esta app nunca hace", "Borrar la lista de recientes" (pide confirmación; no toca tus archivos ni favoritos) y versión.
- Lector ⋮ → **Compartir** e **Imprimir** (servicio de impresión de Android, con su vista previa; también "Guardar como PDF").
- **TXT**: visor simple, texto seleccionable, A− / A+, compartir. Lee hasta 4 MB (avisa si el archivo es más grande); entiende UTF-8, UTF-16 y Windows-1252.
  También aparece en "Abrir con".
- Las imágenes ya se abrían desde la 0.1 (JPG, PNG, WEBP…).

### Pruebas
- 53 pruebas: formatos de la biblioteca (fechas, "2,1 MB", progreso, "Seguir leyendo", búsqueda sin tildes), fragmentos de búsqueda,
  orden de carpetas, decodificación de TXT, lectura del índice con PdfBox (PDF generado con índice anidado) y UI de Inicio, barra del lector y Ajustes.
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK. Lint encontró un fallo real que ya está corregido: la miniatura WEBP se habría caído en Android 9–10.
- Manifest combinado: sin INTERNET ni ACCESS_NETWORK_STATE; el único permiso es el interno `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (lo pone AndroidX, no es de red).

### Cómo probarlo
1. Instala `Lector-0.4.apk` encima de la anterior.
2. Abre un PDF de varias páginas: **no debe aparecer el globo "1 / 2"** al deslizar.
3. Lee hasta la mitad, vuelve a Inicio: debe salir "Seguir leyendo" con su barra y la miniatura.
4. Inicio → Carpetas → "Añadir carpeta" → elige Descargas. Entra, abre un PDF desde ahí.
5. En el lector: toca el marcador arriba, luego Navegar → Marcadores; cambia el nombre. Prueba Índice con un libro o manual que tenga índice.
6. Buscar una palabra: el contador, las flechas, las marcas en la página y "Ver todos".
7. Busca en un PDF escaneado (fotos): debe decir que no tiene texto.
8. ⋮ → Imprimir → "Guardar como PDF" (prueba sin impresora). ⋮ → Compartir a WhatsApp.
9. Ajustes: cambia tema, activa "Mantener la pantalla encendida" (la pantalla no debe apagarse mientras lees), borra recientes.
10. Abre un .txt desde el botón Abrir y desde "Abrir con".

### Límites conocidos
- El APK pasó de 4.6 MB a ~11 MB por PdfBox (fuentes y tablas que necesitará en la Fase 5 para editar). Si molesta, en la Fase 5 se pueden quitar recursos que no usemos.
- Lo que se toque en la búsqueda o el índice depende de androidx.pdf (beta) y de que el PDF tenga texto. No lo pude probar en un teléfono real.
- La "hoja en blanco" para poner y escalar la imagen (Imagen a PDF) sigue en la Fase 8 (lienzo), como acordamos.

## v0.5: Fase 5, Anotar (2026-12-24)

APK: `Lector-0.5.apk` en la raíz del proyecto. Se instala encima de la 0.4.

### Qué quedó
- Lector → ícono de **lápiz** arriba → pantalla **Anotar** (igual al mockup): página entera, herramientas abajo y 5 colores
  (amarillo, verde, azul, rojo, negro). Zoom con dos dedos.
- **Resaltar** y **Subrayar** se pegan al texto: arrastra sobre las palabras, o toca una palabra para marcarla entera.
  En un escaneo sin texto se marca un rectángulo.
- **Lápiz** (trazo libre), **Texto** (toca donde va y escribe), **Nota** adhesiva (toca, escribe; al tocarla se ve con Borrar / Editar / Cerrar).
- **Borrar**: toca o pasa el dedo por encima de lo que quieras quitar. También borra anotaciones que ya traía el PDF.
- **Deshacer / Rehacer** de todo lo anterior (también entre páginas).
- **Listo** (o Atrás) con cambios → "Guardar anotaciones":
  - **Guardar copia**: crea un PDF nuevo (por defecto "nombre (anotado).pdf") y lo abre.
  - **Guardar**: sobrescribe el original, **solo después de confirmar** "¿Reemplazar el original?". Antes arma el archivo aparte y guarda un respaldo; si falla a medias, restaura.
  - **Descartar cambios**.
- Se guardan como **anotaciones PDF estándar** (Highlight, Underline, Ink, FreeText, Text) con su apariencia, para que se vean igual en Acrobat, Chrome, etc.
- El lector ahora **muestra las anotaciones** del PDF (las tuyas y las que traía de otra app).
- PDF con contraseña: se anota y al guardar conserva la contraseña y los permisos. Si el autor prohibió anotar, lo dice y no deja.

### Pruebas
- Nuevas: historial deshacer/rehacer, "pegarse al texto" (palabra, renglones), simplificar trazos, conversión de coordenadas con páginas giradas 0/90/180/270,
  ida y vuelta con PdfBox (escribir y releer cada tipo, con "Año señal"), borrar una nota existente con su ventana, aplanar para el lector (respeta enlaces),
  PDF con contraseña, y UI de Anotar (herramientas, colores, deshacer).
- Las pruebas encontraron un fallo real que ya está corregido: guardar un PDF con contraseña fallaba.
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK. Manifest combinado: sin INTERNET ni ACCESS_NETWORK_STATE.
- En el emulador (APK release): todas las herramientas, borrar, deshacer/rehacer, Guardar copia, y Guardar con confirmación; al reabrir se ve todo.

### Cómo probarlo
1. Instala `Lector-0.5.apk`. Abre un PDF con texto **desde el botón Abrir de la app**.
2. Lápiz arriba → Resaltar: arrastra sobre una frase; toca una palabra suelta. Cambia de color y Subraya otra.
3. Lápiz: dibuja. Texto: toca y escribe (prueba tildes y ñ). Nota: toca, escribe, luego tócala para verla y editarla.
4. Borrar: pasa el dedo por un trazo. Deshacer lo devuelve, Rehacer lo vuelve a quitar.
5. Listo → **Guardar copia** → elige carpeta. Se abre la copia: deben verse todas las marcas.
6. Abre esa copia en otro lector (Chrome, Drive, Acrobat): deben verse igual.
7. Anota otra vez y Listo → **Guardar** → confirma. Vuelve a Inicio y reabre: los cambios siguen.
8. Atrás con cambios sin guardar: debe preguntar, no perder nada sin avisar.

### Límites conocidos
- **Guardar** (sobrescribir) necesita permiso de escritura. Si el PDF llegó con "Abrir con" desde otra app (WhatsApp, Gmail…), muchas veces solo dan lectura:
  la app avisa y hay que usar **Guardar copia**. Desde el botón Abrir de la app sí funciona.
- El lector muestra las anotaciones a través de una copia "aplanada" guardada en caché (androidx.pdf aún no las dibuja). La primera vez que abres un PDF
  anotado tarda un momento en aparecer. Con contraseña no se hace esa copia: las anotaciones solo se ven en Anotar.
- El texto de las notas adhesivas solo se lee en Anotar (en el lector se ve el ícono).
- La caja de Texto usa Helvetica: letras con tilde y ñ bien; emojis y alfabetos no latinos se guardan como "?".
- Si abres con la contraseña del dueño, la copia guardada abre con esa misma contraseña.

## v0.6: Fase 6, Firmar (2026-12-24)

### Qué quedó
- Lector → ⋮ → **Firmar**. Arriba: Atrás, "Firmar / nombre, página N", ayuda (ⓘ) y **Aplicar**.
- **Tus firmas** (abajo): toca **Nueva**, firma con el dedo (azul o negro, Borrar, Guardar). Se guarda como PNG con fondo transparente
  **solo dentro de la app** (`firmas.db` + carpeta privada sin copia de seguridad). Puedes tener varias; mantén pulsada una para borrarla.
- Al tocar una firma se coloca en la página: si el PDF tiene una **línea de firma** (raya, rectángulo fino o "______"), se pone sobre ella;
  si no, abajo al centro.
- **Mover y escalar**: arrastra la firma o sus esquinas (mantiene la proporción). Se pega con un umbral de 8 dp a: centro, márgenes, bordes,
  otras firmas y **"Sobre la línea"** (el borde inferior de la firma sobre la línea detectada). Línea naranja con etiqueta y vibración suave al pegarse.
- Zoom con dos dedos, cambio de página con las flechas, **Quitar** la firma seleccionada.
- **Aplicar** → Guardar copia ("nombre (firmado).pdf", la abre), Guardar (reemplaza, con confirmación) o Descartar.
  La firma queda **dibujada dentro del contenido de la página** (PdfBox), así se ve en cualquier lector y en el propio.
- Ayuda: explica que es una **firma dibujada**, no una firma digital con certificado.
- Si el autor del PDF prohibió modificarlo, lo dice y no deja firmar.

### Pruebas
- Nuevas: guías del lienzo (`SnapGuides`: centro, margen, umbral, "Sobre la línea" solo por debajo y en su tramo, prioridad, escalar con esquina fija y mínimo),
  detección de líneas (trazo, rectángulo fino, guiones bajos, descarta cortas y verticales, página girada, unir tramos),
  matriz de colocación en páginas giradas 0/90/180/270, incrustación con transparencia (una sola imagen reutilizada), posición por defecto,
  dibujo de la firma a PNG, y UI de Firmar (colocar habilita Aplicar, Quitar, cambiar de página).
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK. Manifest combinado: sin INTERNET ni ACCESS_NETWORK_STATE.
- En el emulador: Nueva → firmar → Guardar, se coloca; arrastrar al margen muestra "Margen"; Aplicar → Guardar copia → se abre "spike (firmado)" con la firma.

### Cómo probarlo
1. Abre un PDF con una línea para firmar (un contrato, un formulario). ⋮ → Firmar.
2. Nueva → firma → Guardar. Debe aparecer sobre la línea.
3. Arrástrala: mira las guías naranjas (Centro, Margen, Sobre la línea). Agrándala desde una esquina.
4. Aplicar → Guardar copia. Abre la copia aquí y en otro lector: la firma debe verse igual.
5. Sal y vuelve a Firmar: tu firma sigue guardada. Mantén pulsada para borrarla.

### Límites conocidos
- Es una firma **dibujada** (imagen), no una firma digital con certificado: no prueba quién firmó.
- La detección de la línea depende de cómo esté hecho el PDF: en un escaneo (imagen) no hay líneas que detectar; se usa la posición por defecto.
- En la pantalla Firmar la página se ve sin las anotaciones que tenga (androidx.pdf no las dibuja); el PDF guardado sí las conserva.
- Pendiente pequeño del lector: en modo Página la hoja queda unos píxeles corrida a la derecha (no se corta).

## v0.7: Fase 7, Herramientas (2026-12-24)

### Qué quedó
- Inicio → ícono de **Herramientas** (arriba, junto a Ajustes). Tarjetas: Unir, Dividir, Rotar, Comprimir, Reordenar, Imágenes a PDF,
  Exportar imágenes y Escanear (este último llega en la Fase 8). Aviso: "Todo se hace en tu teléfono. Nada se sube a internet."
- **Unir PDF**: Añadir PDF (varios a la vez), mantener pulsado y arrastrar para ordenar, quitar con ✕. Si uno tiene contraseña la pide.
  Guarda "nombre (unido).pdf" donde elijas.
- **Dividir**: por rangos ("1-3, 5, 8-") o cada N páginas, con vista previa de cuántos PDF salen. Eliges la carpeta y se crea
  un PDF por parte: "nombre (págs 1-3).pdf", "nombre (pág 5).pdf".
- **Rotar / Reordenar páginas**: cuadrícula de miniaturas. Tocar elige (o "Todas"), mantener pulsado arrastra. Girar izq./der.
  (sin elegir nada gira todas), Borrar, Deshacer todo. "Guardar copia" → "nombre (girado|ordenado).pdf".
- **Comprimir**: Baja / Media / Alta. Recodifica las fotos a JPEG y las achica (2400 / 1600 / 1100 px de lado mayor); el texto no cambia.
  Al terminar muestra "Antes X, ahora Y (N % menos)". Si no se gana nada, lo dice.
- **Exportar como imagen**: desde Herramientas o desde el lector (⋮ → Exportar como imagen, que ofrece "Esta página").
  Todas / Esta página / Rango, PNG o JPG, 150 o 300 ppp, carpeta elegida. Archivos "nombre - página 01.png".
- Todo corre en segundo plano con una tarjeta de progreso y **Cancelar** (si cancelas se borra lo a medio hacer).
  Al terminar: "Listo" con **Abrir** cuando hay un PDF nuevo. **El original nunca se toca.**

### Pruebas
- Nuevas: rangos de páginas (parseo, errores, cada N, nombres), mover en listas, giros, niveles de compresión, tamaño de exportación;
  PdfBox (unir en orden y con fuente cifrada, extraer, reordenar con giros, compresión que achica una foto y conserva la transparencia,
  imágenes chicas intactas, cancelar); UI (cuadrícula de herramientas, Unir necesita 2 PDF, progreso con Cancelar, "Listo" con Abrir).
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK. Manifest combinado: sin INTERNET ni ACCESS_NETWORK_STATE.
- En el emulador con un PDF de 8 págs y 12,4 MB: Comprimir Media → 245 KB y se abre bien; Reordenar (arrastrar, borrar, girar) →
  copia con el orden y giro correctos; Exportar 8 JPG a 150 ppp (1240×1755); Dividir "1-3,5,7-" → 3 PDF; Unir 2 → 4 págs.

### Cómo probarlo
1. Herramientas → Comprimir → elige un PDF con fotos → Media → mira el antes/después y abre el resultado.
2. Herramientas → Reordenar → arrastra una página, borra otra, gira una → Guardar copia → ábrela.
3. Herramientas → Unir → añade 2 o 3 PDF, cambia el orden arrastrando → Unir.
4. Herramientas → Dividir → "1-2, 3-" → elige una carpeta (no la raíz) → revisa los archivos.
5. En el lector: ⋮ → Exportar como imagen → Esta página → PNG → carpeta.
6. Empieza a comprimir un PDF grande y toca Cancelar.

### Límites conocidos
- Comprimir solo actúa sobre fotos; un PDF de puro texto casi no baja. Fuentes incrustadas no se tocan.
- Lo que sale de **Unir** y **Dividir** queda sin contraseña aunque la fuente la tuviera; Reordenar/Girar/Comprimir conservan la protección.
- Android no deja elegir la raíz del almacenamiento ni "Descargas" entera como carpeta de destino: crea o elige una subcarpeta.
- Escanear y el lienzo de "Imágenes a PDF" llegan en la Fase 8 (por ahora Imágenes a PDF abre una imagen y la pasa a PDF como antes).

## v0.8: Fase 8, Lienzo y Escanear (2026-12-24)

### Qué quedó
**Lienzo ("Imagen a PDF")**: reemplaza al conversor viejo de una imagen. Se abre desde Herramientas → Imágenes a PDF
(eliges varias), desde el visor de imágenes ("A PDF", respeta el giro) y al terminar de escanear.
- Hoja **A4**, **Carta** o **Ajustar** (la hoja toma la forma de la primera imagen, sin margen). Vertical u horizontal y margen
  editable (⚙, 0–30 mm; por defecto 10 mm).
- Varias páginas: tira de miniaturas abajo (tocar cambia de página, mantener pulsado y arrastrar ordena, ✕ borra), "+ Página".
  Cada imagen llega en su propia página; "Añadir" pone más imágenes en la página actual.
- Arrastrar mueve; esquinas escalan **sin deformar**; los puntos de los lados estiran libre; el asa de arriba gira.
- **Guías**: centro de la hoja, márgenes, bordes y las otras imágenes. A 8 dp se pega, se ve la línea naranja con su etiqueta
  ("Centro", "Margen", "Borde", "Alineado") y vibra corto. Girar se pega a 0/90/180/270 (±5°) y muestra los grados.
- Botones: Rotar 90°, Recortar (marco con 4 esquinas, Aplicar/Cancelar), Llenar hoja, Centrar, Quitar, Añadir.
- **Crear PDF**: eliges calidad (Alta 300 ppp, Media 200, Baja 120) y dónde guardar. PdfBox arma el PDF con medidas reales
  en mm; cada imagen va recortada y a los píxeles justos para la calidad.

**Escanear** (Herramientas → Escanear). **Sin ML Kit**: la detección de bordes es propia.
- Pide la cámara en el momento. Si la niegas, explica para qué es y ofrece "Abrir ajustes".
- Vista previa de CameraX con la hoja marcada en verde. Con **Auto: sí**, cuando la hoja queda quieta ~1,2 s se captura sola
  (el aro del disparador muestra el avance) y no repite la misma hoja. Flash auto / sí / no. Disparador manual siempre.
- Cada foto: se vuelve a buscar la hoja en la foto completa, se endereza (perspectiva) y se aplica el filtro:
  **Original**, **Documento** (quita sombras: blanco parejo y tinta negra) o **Gris**. Cambiar el filtro rehace todas las páginas.
- La pila de miniaturas (con el número) abre la revisión: arrastrar las 4 esquinas, "Toda la foto", "Detectado", ver el resultado,
  borrar, anterior/siguiente.
- **Listo** → abre el lienzo en "Ajustar" con una página por hoja escaneada, para ordenar y crear el PDF.
- Las fotos quedan solo en la caché de la app y se borran solas al día siguiente.

### Pruebas
- Nuevas: lienzo (tamaños, colocar, pegarse a centro/margen/objetos, escalar con y sin giro, estirar, recorte, matriz del PDF,
  cambio de hoja, escala de decodificación), detector de bordes sobre imágenes sintéticas (hoja inclinada en mesa oscura,
  hoja sobre fondo claro, perspectiva en horizontal, mesa vacía → nada, tarjeta chica → nada), quietud para la captura sola,
  orden de esquinas, giro de coordenadas del sensor, tamaño de salida, filtro Documento con sombra; UI del lienzo.
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK (140 pruebas). Manifest combinado: solo **CAMERA** nuevo;
  sin INTERNET, ACCESS_NETWORK_STATE ni almacenamiento.
- En el emulador (release): permiso pedido al abrir, captura manual, revisión de esquinas, Listo → lienzo → PDF de 2 páginas que abre bien.
  La cámara virtual del emulador no muestra una escena, así que la detección real se prueba en el teléfono.

### Cómo probarlo
1. Herramientas → Imágenes a PDF → elige 2 o 3 fotos. Arrastra una cerca del centro: debe pegarse con la línea naranja y vibrar.
2. Agranda desde una esquina (no se deforma), gira con el asa de arriba (se pega a 90°), Recortar, Llenar hoja, Centrar.
3. Cambia a Carta y a horizontal (⚙), mueve el margen. Reordena páginas arrastrando la miniatura. Crear PDF → Media.
4. Herramientas → Escanear → pon una hoja sobre una mesa oscura y quédate quieto: se captura sola. Escanea 3 hojas.
5. Toca la pila → corrige una esquina → Ver resultado. Cambia a Gris y vuelve a Documento. Listo → Crear PDF.

### Límites conocidos
- La detección necesita contraste entre la hoja y el fondo (hoja blanca sobre mesa clara funciona peor: ajusta las esquinas a mano).
- Si Android cierra la app en segundo plano mientras armas el lienzo o escaneas, se pierde lo que no guardaste.
- Las imágenes del lienzo se guardan como JPEG (las transparencias quedan sobre blanco).

## v0.9: Fase 9, Modo lectura y Voz (2026-12-24)

### Qué quedó
**Modo lectura** (lector → ⋮ → Modo lectura).
- PdfBox saca el texto de cada página (PDFTextStripper) y se muestra corrido, acomodado a la pantalla.
  Se unen las líneas cortadas, se quita el guion de corte ("sen-/sor" → "sensor"), se detectan títulos y se descartan números de página.
- Empieza en la página que estabas viendo y sigue cargando hacia adelante y hacia atrás. Cada página lleva su separador "Página N".
- Panel "Aa": tamaño (12–28), letra Serif/Sans, interlínea 1,4 / 1,7 / 2,0, fondo Blanco / Sepia / Negro
  (tocar el elegido vuelve al del tema). Se recuerda (DataStore).
- Página sin texto → "Esta página no tiene texto (es una imagen o un escaneo)." PDF sin nada de texto → aviso claro.
- Al volver, el lector salta a la página que estabas leyendo. El altavoz arriba abre "Escuchar desde aquí".

**Leer en voz alta** (⋮ → Leer en voz alta, o el altavoz del modo lectura).
- TextToSpeech con las voces instaladas en el teléfono (las de red se excluyen: nada de internet). Prefiere español.
- La página se ve como una hoja con el texto: la frase actual resaltada y la palabra actual subrayada en el color de acento;
  se desplaza sola. Tocar un párrafo salta a esa frase.
- Frase anterior / pausa / siguiente, "Frase n de m", velocidad (0,75× a 2×), elegir voz, "Apagar en" 15/30/45/60 min.
- **Servicio en primer plano** (mediaPlayback) con notificación: anterior, pausa, siguiente, detener. Sigue con la pantalla
  apagada y con la app en segundo plano. Se pausa si se desconectan los audífonos o entra una llamada (foco de audio).
- Al salir de la pantalla de voz queda una píldora "Leyendo · pág. N" sobre el lector para pausar o volver.
- Permisos nuevos: **POST_NOTIFICATIONS** (se pide al empezar a leer, Android 13+), **FOREGROUND_SERVICE** y
  **FOREGROUND_SERVICE_MEDIA_PLAYBACK**. Nada más.

### Pruebas
- Nuevas: armado de párrafos (marcas falsas de PdfBox a media frase, guiones, títulos, números de página),
  corte en frases (abreviaturas "Dr.", iniciales, decimales, comillas, puntos suspensivos, frases largas), plan de lectura por página,
  etiquetas de velocidad y minutos; extracción real con PdfBox (Robolectric); UI de la pantalla de voz.
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK (157 pruebas, lint 0 errores).
  Manifest combinado: CAMERA, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS; sin INTERNET,
  ACCESS_NETWORK_STATE ni almacenamiento.
- En el emulador (release): modo lectura con sepia, voz avanzando frase a frase, con pantalla apagada pasó a la página 2,
  píldora en el lector, "Detener" cierra el servicio y la notificación.

### Cómo probarlo
1. Abre un PDF con texto (no escaneado) → ⋮ → Modo lectura. Cambia tamaño, Sans, interlínea 2,0 y Sepia. Vuelve: queda en la página leída.
2. ⋮ → Leer en voz alta → permite notificaciones. Mira el resaltado de frase y palabra. Siguiente/anterior, velocidad 1,5×.
3. Apaga la pantalla: debe seguir leyendo. Usa los botones de la notificación. Desconecta audífonos: se pausa.
4. "Apagar en 15 min" y deja que corra. Toca un párrafo lejano: salta ahí.

### Límites conocidos
- Los PDF escaneados o hechos de fotos no tienen texto: no se pueden leer ni en modo lectura ni en voz (no hay OCR).
- La voz lee desde la página elegida hacia adelante.
- Títulos y párrafos se adivinan por la forma del texto: en PDF con columnas o maquetación rara puede salir algún corte raro.
- Hace falta un motor de voz instalado (Servicios de voz de Google, Samsung TTS, RHVoice…). Si no hay, la app lo dice.
- No se usa WAKE_LOCK (no está en los permisos aceptados): el motor siempre tiene dos frases en cola para no cortarse con la
  pantalla apagada. En algunos teléfonos con ahorro de batería agresivo conviene quitar la app de "optimizar batería".

## v1.0: Fase 10, Word, Excel y OpenDocument (2026-12-24)

### Qué quedó
- Lector abre **.docx, .xlsx, .odt y .ods** (también .docm/.xlsm) desde "Abrir", carpetas, Recientes y "Abrir con" de otras apps.
- Lectura propia del XML dentro del zip (`core/office`): **sin dependencias nuevas** ni motores pesados. El APK no
  creció de forma notable (13,1 MB en total).
- **Vista simple de documentos** (Word, ODT): títulos, negrita, cursiva, subrayado, tachado, alineación, listas con viñeta
  o número (también las que vienen del estilo, p. ej. "List Bullet"), tablas con celdas unidas (desplazables de lado) e imágenes
  (reducidas para no gastar memoria). Texto seleccionable. Se ignoran texto borrado con control de cambios, notas y comentarios.
- **Vista simple de hojas de cálculo** (Excel, ODS): pestañas por hoja (las ocultas no se muestran), cuadrícula con letras de
  columna y números de fila fijos, desplazamiento lateral sincronizado. Fechas, horas, porcentajes y VERDADERO/FALSO se muestran
  como valores; los números se alinean a la derecha.
- Aviso arriba: **"Vista simple: … no se ve idéntico al original"**.
- **Convertir a PDF** (ícono de documento arriba): eliges dónde guardar; se arma en segundo plano con la barra de progreso de
  Herramientas y al terminar ofrece "Abrir". Documentos en A4 vertical (texto que sigue de página en página, tablas ajustadas al
  ancho, imágenes); hojas en A4 horizontal con cuadrícula, repitiendo letras de columna en cada página y partiendo en grupos de
  columnas si no entran a lo ancho.
- Compartir el archivo original. El archivo nunca se modifica.
- Errores claros: archivo con contraseña o formato antiguo (.doc / .xls), archivo dañado, formato no reconocido, sin permiso.
- Íconos propios para documento y hoja en Recientes y carpetas.

### Pruebas
- Nuevas (Robolectric, con documentos armados en memoria): DOCX (títulos, formatos, listas por párrafo y por estilo, tabla con
  celdas unidas, imagen que parte el párrafo, control de cambios, enlaces), XLSX (textos compartidos, fechas, porcentaje,
  fórmula con valor guardado, hoja oculta, rutas absolutas), ODT (estilos heredados, listas anidadas, tabla con encabezado,
  marcos de imagen, notas), ODS (celdas repetidas: una fila de 1 048 570 vacías no revienta la memoria), rechazos (.doc/.xls,
  zip roto, XML roto). Formatos de número, columnas "AB", reparto de páginas y columnas del PDF. UI de la vista (Word y Excel).
- `./gradlew assembleRelease testDebugUnitTest lintDebug` → OK (171 pruebas, lint 0 errores).
  Manifest combinado: CAMERA, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS; sin INTERNET,
  ACCESS_NETWORK_STATE ni almacenamiento.
- En el emulador (release): un .docx de 5 páginas (títulos, lista, tabla, imagen) y un .xlsx de 60 filas × 15 columnas con 2 hojas;
  ambos se vieron bien y "Convertir a PDF" dio 5 y 4 páginas correctas.

### Cómo probarlo
1. Pasa al teléfono un Word y un Excel tuyos (de verdad, con tablas e imágenes). Abrir → elígelos.
2. En el Excel desliza de lado y abajo; cambia de hoja con las pestañas.
3. Ícono de documento (arriba) → guarda el PDF → "Abrir" al terminar.
4. Prueba un .doc antiguo o un archivo con contraseña: debe explicar que no se puede.

### Límites conocidos
- **No idéntico al original**: no hay márgenes, columnas, encabezados/pies de página, cuadros de texto flotantes, colores ni
  fuentes del documento. Gráficos, formas y SmartArt no se muestran; las imágenes que no sean PNG/JPG/GIF/BMP/WebP (EMF, WMF, SVG) tampoco.
- **No abre .doc, .xls ni archivos con contraseña** (son otro formato, cifrado; haría falta una librería grande).
- Las fórmulas muestran el **último valor guardado** por Excel/LibreOffice; si el archivo nunca se guardó en uno de ellos
  (generado por un programa), la celda sale vacía. Formatos de moneda o con separador de miles se muestran como número simple.
- Límites para no colgar el teléfono: 5 000 filas × 200 columnas por hoja, 20 000 bloques por documento, entradas del zip de
  hasta 40 MB (160 MB en total). Si se pasa, se muestra lo que entra y se avisa.
- Presentaciones (.pptx, .odp) no están en el plan.

## v1.1: editar texto del PDF, moverse con zoom en Anotar y zoom en Word/Excel — 2026-12-24

### Qué quedó
- **Anotar → Editar** (herramienta nueva): tocas un texto del PDF, se abre con la línea entera y la cambias.
  Se borra el texto original del contenido de la página (no se tapa con un recuadro) y se escribe el nuevo con la **misma fuente,
  tamaño, color, espaciado y posición**. Vacío = borrarlo. La vista previa se vuelve a dibujar con el PDF real.
  Tocar un texto ya editado reabre esa edición; deshacer/rehacer funciona igual que con las demás anotaciones.
- **Moverse con zoom en Anotar**: después de pellizcar, un dedo mueve la página. Con Texto, Nota y Editar un dedo siempre mueve
  (tocar sigue colocando o editando). Con zoom aparece el botón flotante **Mover** para mover la hoja con Lápiz, Resaltar, etc.
- **Word, Excel y OpenDocument**: pellizcar para zoom (60 %–300 %). La etiqueta "NN % · volver a 100 %" lo deja como estaba.

### Límites (dichos de frente)
- Si el PDF trae la fuente recortada (solo las letras que usaba) y escribes una letra que no está, se escribe con la estándar más
  parecida (Helvetica, Times o Courier, con su negrita/cursiva) y la app avisa.
- El texto escaneado (OCR invisible) no se puede editar: es una foto.
- Texto dentro de formularios XObject: se tapa con el color de fondo en vez de borrarse.
- Si el dueño del PDF prohíbe modificarlo, la app no deja editar.

### Cómo probarlo
1. Abre un PDF → Anotar → Editar → toca un título → cámbialo → Listo. Debe verse con la misma letra. Guardar copia y abrirla.
2. Pellizca para acercar y mueve con un dedo (con Texto/Editar directo; con Lápiz activa "Mover").
3. Abre un .docx y un .xlsx y pellizca.

Pruebas: `PdfTextEditTest` (8) y `OfficeZoomTest`.
