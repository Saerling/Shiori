# Silencio — sistema de diseño de Shiori

Todo el diseño está hecho desde cero. Piezas en `app/src/main/java/com/example/lector/ui/`:

- `Theme.kt` — `LectorColors` (Claro, **Grafito** #1E1E1E como Obsidian, Negro puro) y `LectorType` (Inter; títulos 32 sp apretados).
- `Piezas.kt` — medidas (`MargenLateral` 20 dp), estilos (`EstiloDatos` monoespaciado para metadatos), `Regla` (línea de 0,6 dp),
  botones (`BotonCirculo`, `BotonLeer`), filas (`FilaPortada`, `FilaCapitulo`), gestos (`DeslizarCapitulo`), búsqueda
  (`CampoBuscar`, `CabeceraBusqueda`), resultados, vacíos, tarjetas de portada, menús y aparición.
- `FichaPiezas.kt` — la ficha como página de álbum: portada nítida centrada sobre su versión desenfocada.
- `BibliotecaPiezas.kt` — celdas de estante (sombra suave, borde fino, insignias monoespaciadas).
- `Lectura.kt` — propiedades y #etiquetas (Obsidian) y mapa de lectura (Anx Reader / Readest).
- `PaginaPerfil.kt` — páginas de extensión y fuente.
- `Aspecto.kt` — preferencias de aspecto, animaciones y gestos de capítulos.

Reglas: monocromo; el color lo ponen las portadas y el acento. Separaciones con líneas finas, no con sombras.
Metadatos en monoespaciada y en mayúsculas. Nada de ondas de Material: pulsar encoge o vela.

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
