# 📷 Carrete

Una cámara desechable de las de antes, en el móvil Android.

Tienes **27 fotos por carrete** y **10 fotos al día**. No puedes ver lo que has hecho
ni borrarlo: cuando gastas el carrete, va al laboratorio y **tarda 24 horas en revelarse**.
Hasta entonces, sorpresa.

<p align="center">
  <img src="docs/camara.png" width="240" alt="Pantalla de la cámara">
  &nbsp;
  <img src="docs/laboratorio.png" width="240" alt="Laboratorio con un carrete revelado">
  &nbsp;
  <img src="docs/foto.jpg" width="240" alt="Ejemplo de foto revelada">
</p>

## Instalar

1. Desde el móvil, descarga **[Carrete.apk](https://github.com/sayalero123-ops/carrete/raw/main/apk/Carrete.apk)**.
2. Ábrelo. Si Android avisa de que es de una fuente desconocida, permite instalar apps
   desde el navegador (solo hace falta la primera vez).
3. Abre Carrete y dale permiso para usar la cámara.

Necesita Android 10 o superior. No usa internet: todo se queda en el móvil.

## Cómo funciona

- **Visor pequeño**, como mirar por la mirilla de plástico. El contador de arriba
  dice cuántas fotos te quedan.
- **Flash**: púlsalo y espera a que cargue (pita y se enciende la luz verde).
  Se gasta con la siguiente foto, como en las de verdad.
- **Límite diario**: 10 fotos al día. A medianoche se renueva.
- **Revelado**: al terminar el carrete, la app apunta la hora a la que estará
  revelado. Cuando vuelvas a abrirla a partir de esa hora, las fotos aparecen en
  **Fotos** y también en la galería, en `Pictures/Carrete`.
  La app no se queda funcionando en segundo plano.
- **Aspecto de carrete**: colores cálidos, grano, viñeta, poca nitidez, alguna fuga
  de luz de vez en cuando y la fecha naranja en la esquina.

## Compilar

Proyecto de Android Studio (Kotlin + Jetpack Compose + CameraX).

```sh
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew assembleRelease    # firmada si existe keystore.properties
```

Las reglas (fotos por carrete, límite diario, horas de revelado) están en
`app/src/main/java/com/sayalero/carrete/Config.kt`.

---

<sub>Revelado con paciencia · ↑ ↑ ↓ ↓ ← → ← → B A</sub>
