# Ícono y splash

Hoja crema con la esquina doblada y una cinta de marcador, sobre verde azulado `#0F766E`.

- Copia todo `res/` dentro de `app/src/main/res/` (combina `values/` y `values-night/` si ya existen).
- En el Manifest: `android:icon="@mipmap/ic_launcher"` y `android:roundIcon="@mipmap/ic_launcher_round"`.
- Splash: dependencia `androidx.core:core-splashscreen`, tema `Theme.Lector.Splash` en la Activity, `installSplashScreen()` antes de `super.onCreate()`. Cambia `postSplashScreenTheme` por el nombre real de tu tema.
- `ic_launcher-playstore-512.png` es por si algún día la subes a una tienda.
- `icono.svg` es la fuente editable.
