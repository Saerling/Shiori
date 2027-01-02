# Silencio — sistema de diseño de Shiori

Todo el diseño está hecho desde cero. Piezas en `app/src/main/java/com/example/lector/ui/`:

- `Signo.kt` — la luz y el signo: `Luz`, `rememberLuz()`, `EstadoSigno`, `IconoShiori`, `EnInicio`.
- `Portada.kt` — lo que dice la apertura (`DatoPortada`) e Inicio vacío (`Portada`). `Hojear.kt` — la apertura.
- `Fondo.kt` — el fondo liso (`fondoPantalla()`, `fondoPestana()`, `fondoCabecera()`), `fundir()` y `HoraClara`.
- `Theme.kt` — `LectorColors` (Día casi blanco, Noche negra, **Grafito** #1E1E1E como Obsidian, Negro puro) y `LectorType` (Inter; títulos 29 sp apretados).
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

## Diseño pulido (0.91, aprobado por Juan el 31 dic 2026)
- **Fondo liso**: casi blanco de día (#F4F5F8), negro de noche. Negro y Grafito llevan su paleta. El color lo ponen las portadas.
- **La luz** (azul con grano, `luz.webp` y `luz_noche.webp`) sale **solo al abrir**: pasan las hojas, el número corre, el signo mira y la
  luz se encoge hasta la portada grande de Inicio (`Hojeo.destino`; en tableta, la primera tarjeta). Después se suelta (`Luz.soltar`).
  Un toque la corta. «Portada» es la misma sin hojas. El número y su frase salen de `datoEnReposo` y `datoNovedad`.
- **Inicio**: lo último que lees a sangre (`HeroeSangre`), «Seguir leyendo» en tarjetas de 188×256 y «Mostrar» (En curso, Sin leer,
  Leído, Recientes) con la misma celda de la Biblioteca. La hora va clara solo mientras tiene esa portada debajo (`HoraClara`).
- **Cabeceras**: los botones van juntos en una píldora (`PastillaCabecera`); sueltos, círculos de 42 dp.
- **Filas de un mismo asunto en una sola tarjeta** (`ListaFilas`, radio 26); dentro de una hoja el relleno es `HojaFila` (`rellenoTarjeta()`).
- **Ficha**: una acción principal con favorito y descargar en la misma fila, tres datos en una tarjeta, y los parecidos detrás de los
  capítulos (no se piden hasta llegar). Editar, migrar, unir, compartir, vista previa y buscar en otras fuentes, en «Más».
- Todo texto da 4,5 o más sobre cualquiera de sus fondos; `legible()` oscurece o aclara los acentos lo justo.
- Toques de 40 dp o más. En reposo no se dibuja nada.
- **El signo**: una cinta de lectura cortada en tres. Sale en la apertura y en Inicio vacío, donde al tocarlo te mira. Instrument Serif
  solo ahí; dentro, Inter. La pantalla de inicio del sistema (`luz_media` + `signo_arranque`, con su versión de noche) y la apertura
  comparten sitio y tamaño del signo (`RADIO_SISTEMA`, `radioSigno`, `alturaSigno`): si cambias uno, cambia los tres.
- **Paneles** (`HojaLector`): lo corto crece donde tocaste y vive en `PanelesHost` (raíz de la app, sin ventana aparte); los avisos
  que salen solos van `centrado`; la hoja de abajo (`abajo = true`) queda solo para los ajustes del lector.
- **Movimiento (0.92), como la muestra**:
  - **Piezas una tras otra** (`EntradaPiezas.kt`): un solo reloj por pantalla (`ConEntrada` + `Entrada.pestana/pagina/cambio`). Las listas usan
    `ListaPiezas`, `RejillaPiezas` o `ColumnaPiezas` (mismo uso que las de Compose) y lo suelto, `Modifier.pieza(n)`. Al acabar no queda nada vivo.
  - **Páginas** (`revela` en `LectorApp`): se descubren desde lo que se tocó (`OrigenToque.recto`) en 720 ms y al volver se recogen ahí en 520.
  - **Avisos** (`AvisosHost`): píldora abajo con el signo, que trabaja y abre los ojos. `haciendo()` saca el gerundio. Toda pieza flotante de abajo
    lleva `Modifier.subeAvisos(clave)` para que el aviso salga encima.
  - **Menús** (`MenuAnclado.kt`): `MenuShiori` + `OpcionMenu` crecen desde lo que tocas. `MenuPortada` es el de las portadas de Inicio y Biblioteca;
    «Escoger varias» abre la selección múltiple.
  - Curvas: `SuaveEasing` (llega o se asienta) y `ReboteEasing` (responde al dedo).
- **No se tocan**: el contenido de Explorar, Novedades, Historial y Más, ni el deslizamiento de filas y categorías.
- Reglas de Juan para todas sus apps: https://claude.ai/artifact/2LCLEfdwu1UX2dgBhcPBEx
- Para verlo sin emulador: commit con `[capturas]` → workflow «Capturas de diseño» (con `[sin publicar]` si no debe salir versión).
- **Paneles** (`HojaLector`): lo corto crece donde tocaste y vive en `PanelesHost` (raíz de la app, sin ventana aparte); los avisos
  que salen solos van `centrado`; la hoja de abajo (`abajo = true`) queda solo para los ajustes del lector.

## Igual a la muestra (0.93, pedido por Juan el 2 ene 2027)

Medidas y piezas que salen de la muestra; no volver a las de antes.

- **Iconos** (`Trazos.kt`): de línea, trazo 1,9 sobre 24, puntas redondas (Lucide, ISC). `Icons.Rounded.X` de este paquete ya apunta a ellos: no importar los de Material. Lleno solo el de la pestaña elegida, el corazón, el marcador y «reproducir» sobre una portada.
- **Letra**: Inter. En la muestra los pesos 500 a 600 se ven SemiBold, así que `Medium` carga la SemiBold.
- **Tarjetas de filas** (`ListaFilas` + `FilaSilencio`): una tarjeta por grupo, raya de 1 dp que empieza donde el texto. Interruptor encendido en el color del texto, no en el de acento.
- **Ajustes**: primero la tarjeta de interruptores y debajo la de filas; sin títulos de sección ni explicaciones largas. Un valor entre varios es `FilaElegir` (menú con visto), uno que se arrastra es `FilaDeslizador` y una nota corta al final es `NotaAjuste`. `GrupoBotones` es el selector de arriba (tema, modo del lector).
- **Menús**: `OpcionMenu` con `elegida` y `marca`; `OpcionTri` para todos, solo estos o sin estos. Los filtros son menús, no hojas.
- **Separadores**: comas en los textos («Capítulo 20, hoy»), nunca puntos en medio ni rayas.
- **Páginas con cuenta debajo del título**: `PaginaAjustes(titulo, onBack, sub = …)`.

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
