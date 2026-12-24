# Lector de PDF limpio: kit para Claude Code

Una app de Android para leer y trabajar con PDF sin anuncios, sin rastreo, sin cuenta y sin internet.

## Cómo usarlo

1. Descomprime este zip en una carpeta vacía, por ejemplo `lector-pdf/`.
2. Abre esa carpeta con Claude Code.
3. Copia el texto de `PROMPT.md` y pégalo como primer mensaje.
4. El agente lee `CLAUDE.md` y `docs/PLAN.md` y trabaja por fases. Al terminar cada fase te pide que la pruebes.

## Qué hay dentro

- `CLAUDE.md`: reglas fijas para el agente (privacidad, permisos, librerías, estilo).
- `PROMPT.md`: el primer mensaje para arrancar.
- `docs/PLAN.md`: el plan en 11 fases (de la 0 a la 10), con lo que debe quedar listo en cada una.
- `docs/INVESTIGACION.md`: qué critica la gente de otros lectores y qué valora.
- `docs/mockups/`: las 13 pantallas en HTML, claro y oscuro. Abre `index.html` en el navegador.
- `docs/icono/`: ícono adaptativo (`res/`), versión monocroma, PNG para todas las densidades, ícono de 512 px y splash claro y oscuro.

## Supuestos

- **Plataforma:** Android con Kotlin y Jetpack Compose, como tus otras apps. Si prefieres otra, avísale al agente antes de empezar.
- **Nombre:** "Lector" es provisional. Cámbialo en `CLAUDE.md` si eliges otro.
- **Word, Excel y OpenOffice:** van en la última fase, en vista simplificada (texto, tablas e imágenes), no idéntica al original. Primero sale sólido todo lo de PDF, imágenes y TXT.
- **Escanear:** el plan usa la cámara con CameraX y detección de bordes propia. El escáner de Google (ML Kit) es más fácil pero depende de los servicios de Google; el agente te preguntará antes de usarlo.
