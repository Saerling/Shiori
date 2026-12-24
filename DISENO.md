# Silencio — sistema de diseño de Shiori

Todo el diseño está hecho desde cero. Piezas en `app/src/main/java/com/example/lector/ui/`:

- `Signo.kt` — **la luz y el signo** (diciembre 2026, 0.85): `Luz`, `rememberLuz()`, `EstadoSigno`, `IconoShiori`, `SobreLuz`.
- `Portada.kt` — la portada de Inicio (`Portada`, `DatoPortada`) y la apertura (`AperturaLuz`).
- `Theme.kt` — `LectorColors` (Claro crema #FBF8F1, **Grafito** #1E1E1E como Obsidian, Negro puro) y `LectorType` (Inter; títulos 32 sp apretados).
- `Piezas.kt` — medidas (`MargenLateral` 20 dp), estilos (`EstiloDatos` monoespaciado para metadatos), `Regla` (línea de 0,6 dp),
  botones (`BotonCirculo`, `BotonLeer`), filas (`FilaPortada`, `FilaCapitulo`), gestos (`DeslizarCapitulo`), búsqueda
  (`CampoBuscar`, `CabeceraBusqueda`), resultados, vacíos, tarjetas de portada, menús y aparición.
- `FichaPiezas.kt` — la ficha como página de álbum: portada nítida centrada sobre su versión desenfocada.
- `BibliotecaPiezas.kt` — celdas de estante (sombra suave, borde fino, insignias monoespaciadas).
- `Lectura.kt` — propiedades y #etiquetas (Obsidian) y mapa de lectura (Anx Reader / Readest).
- `PaginaPerfil.kt` — páginas de extensión y fuente.
- `Aspecto.kt` — preferencias de aspecto, animaciones y gestos de capítulos.

Reglas: monocromo; el color lo ponen las portadas y el acento. Separaciones con líneas finas, no con sombras.
Metadatos en Inter con cifras tabulares (nada de monoespaciada ni mayúsculas espaciadas). Nada de ondas de Material: pulsar encoge o vela.

## Portada, luz y paneles (0.85)

Reglas de Juan para todas sus apps: https://claude.ai/artifact/2LCLEfdwu1UX2dgBhcPBEx

- **La luz** (azul con grano) está solo en la portada y en el icono. Dentro, negro / crema / blanco y el acento «Luz» (#93B8FF;
  sobre crema, #2F46B8), que es el de por defecto. Es una imagen quieta de 3 KB con una teja de grano: 0 fotogramas en reposo.
- **El signo**: una cinta de lectura cortada en tres. En reposo está cortada; si llegaron capítulos desde la última vez
  (`datoNovedad`) se cierra, abre los ojos, lo dice y vuelve al reposo. Tocar la luz: te mira. Con «Quitar animaciones», quieto.
- **Instrument Serif solo en la portada**; dentro, Inter.
- **Portada → Inicio**: es el primer elemento de la lista de Inicio, a pantalla completa. Al soltar no se queda a medias. Tocar
  «Inicio» estando en Inicio va y viene. Sobre la luz, la barra y el mini lector pasan a tinta (`SobreLuz.cromo`) y los iconos del
  sistema también (`SobreLuz.barraEstado`).
- **Apertura**: la pantalla de inicio del sistema (color `luz_media` + signo), `AperturaLuz` y la portada comparten sitio y tamaño
  del signo (`RADIO_SISTEMA`, `radioSigno`, `ALTURA_SIGNO`): si cambias uno, cambia los tres.
- **Paneles** (`HojaLector`): lo corto crece donde tocaste y vive en `PanelesHost` (raíz de la app, sin ventana aparte); los avisos
  que salen solos van `centrado`; la hoja de abajo (`abajo = true`) queda solo para los ajustes del lector.
- **Listas de ajustes**: una tarjeta por fila (`FilaSilencio`), como en Más.
- **No se tocan**: Explorar, Novedades, Historial, Más y el deslizamiento de filas y categorías.
- Para verlo sin emulador: commit con `[capturas]` → workflow «Capturas de diseño».

## Vida (diciembre 2026)

`Vida.kt` reúne lo que hace que la interfaz responda como un objeto (ideas de iOS 26/27 y HyperOS 3/4):

- `BarraCompacta`: la barra de pestañas se recoge en la pestaña activa al bajar por una lista y vuelve al subir o al tocarla.
- `destelloToque()`: el vidrio se ilumina bajo el dedo y da un destello al soltar (solo dibuja, no recompone).
- `ColoresPortada`: el color medio de cada portada se recuerda entre sesiones; el hueco sale de ese color y la imagen entra
  enfocándose (`ImagenRemota`).
- Sin islas: las descargas van en la píldora sobre la barra y la copia de seguridad en su notificación.
- Indicadores de carga: los puntos en órbita (`ui/orbes`, thinking orbs de Jakub Antalik, modo «orbits»).
- `arrastrarParaCerrar()`: la ficha local se cierra arrastrándola hacia abajo; decide por distancia o velocidad.
- La ficha local también crece desde su portada (`OrigenToque.rectCapa`), y todas las portadas de Biblioteca, Inicio,
  Historial y Novedades son origen de la ficha (`origenTransicion()`).
- Cabecera de la ficha: paralaje de la portada al desplazar y estirón al tirar para recargar.
