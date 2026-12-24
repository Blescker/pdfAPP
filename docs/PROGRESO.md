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
