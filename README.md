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

- **Visor pequeño**, como mirar por la mirilla de plástico. El contador de rueda
  dice cuántas fotos te quedan.
- **Rueda de avance**: después de cada foto hay que pasar el carrete deslizando la
  rueda hacia la izquierda (clic, clic, clic). Hasta entonces no se puede disparar.
- **Avisos**: si hay muy poca luz y no has puesto el flash, o estás demasiado
  cerca, se enciende un piloto rojo y vibra; si disparas igual, pita. La foto sale
  igual (mal).
- **Flash**: púlsalo y espera a que cargue (pita y se enciende la luz verde).
  Se gasta con la siguiente foto, como en las de verdad.
- **Límite diario**: 10 fotos al día. A medianoche se renueva.
- **Revelado**: al terminar el carrete eliges cómo se revela: **exprés** (1 hora,
  y se nota: más grano, negros lavados y algún churrete), **normal** (24 horas) o
  **con mimo** (una semana, más fino y con mejor color). Se puede cambiar mientras
  está en el laboratorio. A la hora de recogida te llega un aviso, y las fotos
  aparecen en **Fotos** y en la galería, en `Pictures/Carrete`.
  La app no se queda funcionando en segundo plano: solo deja una alarma a esa hora.
- **Aspecto de carrete**: un punto cálido, grano, viñeta, poca nitidez y la fecha
  naranja en la esquina.
- **📍 Lugar** (desactivado de entrada): guarda la zona aproximada donde hiciste
  cada foto; sale en el dorso y se puede abrir en el mapa. No sale de la app.

## No todas salen bien

Como en una desechable de verdad, la exposición y el enfoque son fijos, así que
cómo hagas la foto importa (el móvil lo mide al disparar):

- **Poca luz y sin flash**: sale oscura y con más grano.
- **Flash**: funciona bien hasta unos 3 metros. Pegado al sujeto, la foto se
  quema; muy lejos, no llega. El fondo siempre queda algo más oscuro.
- **Demasiado cerca** (menos de un metro): desenfocada.
- **Si mueves mucho el móvil** al disparar: movida.
- **Contra una luz fuerte**: halo rojizo y, a veces, reflejos del objetivo.

Y de vez en cuando, el carrete tiene sus manías: cada uno tiene un tono de color
ligeramente distinto, alguno deja pasar algo de luz, puede aparecer una mota de
polvo, la primera foto a veces sale velada y la última puede quedarse a medias.

## Carretes

Al estrenar un carrete puedes elegir cuál metes (toca la etiqueta roja de arriba):

- **Color 400**: el de siempre.
- **Blanco y negro**: con contraste y algo más de grano.
- **Color 800**: aguanta mejor la poca luz, a cambio de más grano.
- **Caducado**: colores raros y desvaídos, cada carrete a su manera.
- Y otros que se desbloquean según vas revelando carretes: **Verano**, **Invierno**
  y **Cine**.

Con **◑** cambias a la cámara delantera; si usas el flash, la pantalla se
pone blanca para iluminarte.

## Tus fotos

En **Fotos** está el laboratorio:

- **Carretes, Todas y Favoritas**, ordenadas por más recientes o más antiguas.
- Cada carrete revelado llega en su **sobre**: tócalo para abrirlo.
- Ponle **nombre** al carrete (✎).
- Marca **favoritas** (★) y **dale la vuelta** a una foto para escribir en el dorso.
- **Restaurar**: si a una foto le tocó un defecto del carrete (polvo, un pelo, una
  fuga de luz...), puedes cambiarla por una copia sin él, ya revelada, y volver
  a la original cuando quieras. Lo que salió mal por cómo hiciste la foto no
  tiene arreglo, como en la vida real.
- **Compartir** la foto tal cual, como **post de Instagram (4:5)** en copia de
  papel o como **historia (9:16)**.
- Del carrete entero: **pase de diapositivas**, **hoja de contactos** (como la del
  laboratorio) y **carrusel para Instagram**.

- **Retocar** (✎): cuánto se nota el efecto de película (de nada al doble), brillo, contraste, calidez, color, blanco y negro, recortar
  y girar, quitar o poner la fecha naranja, más o menos grano, y **decorarla**
  como una copia de papel: corazones y estrellas de rotulador, brillitos, cinta
  adhesiva, flechas, caritas, un círculo para señalar a alguien o unas palabras
  a mano. El revelado original no se toca: puedes deshacerlo cuando quieras.
- **Borrar** (🗑): se va de la app y de la galería.
- **Elegir varias**: mantén pulsada una foto y toca las demás para compartirlas,
  borrarlas o montar una **página de álbum de recortes** (hasta 6 fotos torcidas,
  con cinta adhesiva y lo que escribiste en su dorso debajo).
- **Recuerdos**: el día que se cumple un mes o un año de un carrete, te lo recuerda.
- **Copia de seguridad** (⋮ en el laboratorio): todo en un `.zip` (carretes, notas,
  retoques, copias limpias) para cambiar de móvil o reinstalar sin perder nada.

Lo que montas para Instagram se guarda también en `Pictures/Carrete/Instagram`.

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
