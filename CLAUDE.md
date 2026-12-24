# CLAUDE.md: Lector de PDF limpio

Responde y documenta en español. El dueño es Blesscker: desarrollador, prefiere explicaciones directas y probar en su teléfono al final de cada fase.

## Qué es
Una app Android para leer y editar PDF. Nombre provisional: **Lector** (paquete sugerido `pe.blesscker.lector`, cámbialo si el dueño pide otro).
Pantallas y estilo: `docs/mockups/` (abre `index.html`). Plan: `docs/PLAN.md`. Sigue los mockups lo más fiel que se pueda.

## Reglas que no se rompen
1. **Sin internet.** El Manifest final NO tiene `android.permission.INTERNET` ni `ACCESS_NETWORK_STATE`. Agrega en el Manifest
   `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>` para que ninguna librería lo meta.
   Revisa el Manifest combinado (`app/build/intermediates/merged_manifests/...`) al cerrar cada fase.
2. **Sin anuncios, analítica, crash reporting remoto ni cuentas.** Nada de Firebase, Google Analytics, Facebook SDK, AppLovin, Sentry, etc.
3. **Permisos mínimos.** No pidas acceso a todo el almacenamiento (`MANAGE_EXTERNAL_STORAGE`, `READ/WRITE_EXTERNAL_STORAGE`).
   Abre y guarda con el Storage Access Framework (`ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT_TREE`) y guarda los permisos persistentes de URI.
   Únicos permisos aceptados: `CAMERA` (solo al escanear, pedido en el momento), `POST_NOTIFICATIONS` y `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (solo para leer en voz alta en segundo plano).
4. **Todo local.** La biblioteca, marcadores, notas y firmas se guardan en Room / DataStore dentro de la app. Las firmas nunca se exportan solas.
5. **Nunca modifiques el PDF original sin que el usuario lo pida.** Guardar cambios = "Guardar" (sobrescribe, con confirmación) o "Guardar copia".
6. **Sin dependencias que no sean de código abierto con licencia compatible** (Apache 2.0, MIT, BSD). Pregunta al dueño antes de añadir una GPL/AGPL o una de Google Play Services.

## Pila técnica
- Kotlin, Jetpack Compose, Material 3, una sola Activity, Navigation Compose, ViewModel + StateFlow, Hilt (o inyección manual si prefieres algo más simple), Room, DataStore, WorkManager solo si hace falta.
- minSdk 28, targetSdk y compileSdk los más recientes estables.
- **Ver PDF:** `androidx.pdf` (Jetpack PDF, en beta: `pdf-viewer-fragment` / composable `PdfViewer`) para mostrar, zoom, búsqueda, selección, formularios y tinta.
  Comprueba la última versión en la página de versiones de androidx.pdf. NO uses `pdf-ocr-play-services` (depende de Google Play Services).
  Si una API está marcada `@ExperimentalPdfApi`, aíslala detrás de una interfaz propia (`PdfEngine`) para poder cambiarla.
  Respaldo para miniaturas y exportar a imagen: `android.graphics.pdf.PdfRenderer`.
- **Editar PDF (unir, dividir, rotar, comprimir, insertar imágenes, firmar, aplanar anotaciones):** PdfBox-Android (`com.tom-roush:pdfbox-android`, Apache 2.0). Verifica la última versión en Maven Central.
- **Cámara:** CameraX. Detección de bordes propia (Kotlin, sobre la imagen en escala de grises) y ajuste manual de esquinas.
- **Voz:** `android.speech.tts.TextToSpeech` con las voces instaladas en el teléfono, dentro de un servicio en primer plano de tipo mediaPlayback.

## Estilo visual (de los mockups)
- Fuente: Inter (empaquétala en `res/font`, no la descargues). Títulos del documento en serif del sistema.
- Claro: fondo `#F6F6F3`, superficie `#FFFFFF`, superficie 2 `#ECECE8`, texto `#1B1C1E`, texto suave `#5C6066`, línea `#DEDED9`, acento `#0F766E`, acento suave `#D7EEEB`, guías `#D9480F`.
- Oscuro: fondo `#121314`, superficie `#1C1D20`, superficie 2 `#26282B`, texto `#ECECEC`, texto suave `#A3A7AD`, línea `#2E3034`, acento `#5CCFC2`, acento suave `#173A37`, guías `#FF8A4C`.
- Radios: tarjetas 16–18 dp, botones 12–18 dp. Toques de al menos 44 dp. Contraste de texto de al menos 4.5:1.
- Ícono y splash listos en `docs/icono/res`: cópialos a `app/src/main/res` (ver `docs/icono/LEEME-icono.md`).

## Cómo trabajar
- Una fase a la vez, en el orden de `docs/PLAN.md`. Al cerrar cada fase: compila, corre las pruebas, revisa el Manifest combinado, haz commit y escribe en `docs/PROGRESO.md` qué quedó y cómo probarlo.
- Escribe pruebas unitarias para la lógica (guías del lienzo, rangos de páginas, compresión) y alguna prueba de UI para los flujos principales.
- Si algo del plan no se puede hacer bien, dilo y propone una alternativa antes de improvisar.
