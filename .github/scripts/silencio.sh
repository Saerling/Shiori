#!/bin/bash
# Recorrido completo de Shiori Silencio en el emulador: todas las pestañas, Más, Ajustes y sus páginas, Explorar con una
# extensión real (Alejandría · Eternal Mangas), catálogo, ficha, lector, biblioteca, búsqueda global y un monkey test.
# Deja capturas numeradas (cap-NN-nombre.png), el logcat y un resumen en fallos.txt.
PKG=com.example.lector.silencio
N=0
R=resultado.txt
: > $R
adb install -r app/build/outputs/apk/silencio/app-silencio.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow 2>/dev/null
# Extensión real desde el repo propio (Alejandría).
curl -sL -o ext.apk https://raw.githubusercontent.com/Saerling/Alejandria/repo/apk/tachiyomi-es.eternalmangas-v1.4.2.apk && adb install -r ext.apk && echo "extensión instalada" >> $R
adb logcat -c

abrir() { adb shell am start -n $PKG/com.example.lector.MainActivity >/dev/null; sleep "${1:-8}"; }
vivo() { [ -n "$(adb shell pidof $PKG)" ]; }
cap() { N=$((N+1)); local arch; arch=$(printf "cap-%02d-%s.png" $N "$1"); adb exec-out screencap -p > "$arch"
  if vivo; then echo "$1: ok" >> $R; else echo "$1: SE CERRÓ" >> $R; adb logcat -d | grep -A30 "FATAL EXCEPTION" | tail -32 >> $R; abrir 10; fi; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  # El emulador a veces enseña «Pixel Launcher isn't responding» encima de todo: se descarta con «Wait».
  if grep -q "isn't responding\|no responde" ui.xml; then
    local w; w=$(grep -oE "text=\"(Wait|Esperar)\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" ui.xml | head -1 | grep -oE '[0-9]+' | tail -4 | tr '\n' ' ')
    if [ -n "$w" ]; then set -- $w; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2
      adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1; fi
  fi; }
centro() { # bounds del primer nodo con ese texto/descripción (coincidencia exacta)
  grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" ui.xml | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]'; }
tocar() { # toca el nodo; si no está, desplaza hacia abajo hasta 6 veces. Si está sin ancho (pestaña de la barra
  # recogida al bajar por una lista), sube primero para que la barra se vuelva a abrir.
  local b="" c
  for k in 1 2 3 4 5 6 7; do dump; b=$(centro "$1")
    if [ -n "$b" ]; then c=($(echo $b | grep -oE '[0-9]+')); [ $(( c[2] - c[0] )) -gt 4 ] && break; b=""; arriba; continue; fi
    # Primer fallo: quizá la barra está recogida (sus pestañas ni aparecen en el árbol); se sube antes de bajar.
    [ $k -eq 1 ] && { arriba; continue; }
    adb shell input swipe 540 1700 540 900 300; sleep 1; done
  if [ -z "$b" ]; then echo "  no encontré «$1» (en pantalla: $(grep -oE '(text|content-desc)="[^"]+"' ui.xml | head -14 | cut -d'"' -f2 | tr '\n' '|'))" >> $R; return 1; fi
  set -- $(echo $b | grep -oE '[0-9]+'); adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2; return 0; }
mantener() { dump; local b=$(centro "$1"); [ -z "$b" ] && { echo "  no encontré «$1» para mantener" >> $R; return 1; }
  set -- $(echo $b | grep -oE '[0-9]+'); local x=$(( ($1+$3)/2 )) y=$(( ($2+$4)/2 )); adb shell input swipe $x $y $x $y 900; sleep 2; }
atras() { # si la pantalla sigue igual, el emulador se tragó la tecla: se apunta y se repite (sin esto, el resto del recorrido se queda ahí)
  dump; cp ui.xml antes.xml; adb shell input keyevent 4; sleep 2; dump
  if cmp -s antes.xml ui.xml; then echo "  «atrás» no hizo nada, se repite" >> $R; adb shell input keyevent 4; sleep 2; fi; }
arriba() { for k in 1 2 3; do adb shell input swipe 540 700 540 1800 200; done; sleep 1; }
bajar() { adb shell input swipe 540 1700 540 700 400; sleep 2; }

abrir 12
cap inicio-vacio
for t in Biblioteca Explorar Novedades Historial; do tocar "$t" && sleep 2; cap "tab-$t"; done

# ── Más y cada fila
tocar "Más"; cap mas; bajar; cap mas-abajo; arriba
for fila in "Categorías" "Estadísticas" "Migraciones recientes" "Datos y almacenamiento" "Acerca de"; do
  arriba; tocar "$fila" && { sleep 2; cap "mas-$fila"; bajar; cap "mas-$fila-abajo"; atras; }
done

# ── Ajustes y sus páginas
arriba; tocar "Ajustes"; cap ajustes
for fila in "Aspecto" "Biblioteca" "Visor" "Descargas" "Seguimiento" "Explorar" "Datos y almacenamiento" "Seguridad y privacidad" "Avanzado" "Acerca de"; do
  arriba; tocar "$fila" && { sleep 2; cap "aj-$fila"; bajar; cap "aj-$fila-2"; bajar; cap "aj-$fila-3"; atras; }
done
# Tema claro y negro puro, para ver los tres.
arriba; tocar "Aspecto" && { tocar "Negro"; cap aspecto-negro; tocar "Grafito"; cap aspecto-grafito; tocar "Día"; cap aspecto-dia; tocar "Noche"; cap aspecto-noche; atras; }
atras

# ── Explorar: extensiones, fuentes, catálogo, ficha y lector
tocar "Explorar"; cap explorar
tocar "Extensiones"; sleep 4; cap explorar-extensiones
tocar "Confiar" && { cap confiar; tocar "Confiar en todas"; sleep 3; cap confiada; }
arriba; tocar "Fuentes"; sleep 3; cap explorar-fuentes
tocar "Eternal Mangas" && { sleep 10; cap catalogo; bajar; sleep 4; cap catalogo-abajo; arriba
  # Mantener pulsada la primera portada: menú.
  dump; p=$(grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' ui.xml | sed -n '40p'); echo "  portada: $p" >> $R
  adb shell input swipe 270 900 270 900 900; sleep 2; cap catalogo-mantener; atras
  adb shell input tap 270 900; sleep 10; cap ficha
  bajar; cap ficha-2; bajar; cap ficha-3; bajar; cap ficha-capitulos; arriba
  tocar "Añadir a la biblioteca" && cap ficha-en-biblioteca
  # Leer: el botón principal.
  dump; leer=$(grep -oE '(text)="(Empezar a leer|Continuar[^"]*|Leer)"' ui.xml | head -1 | cut -d'"' -f2); echo "  botón leer: $leer" >> $R
  [ -n "$leer" ] && tocar "$leer" && { sleep 12; cap lector; adb shell input tap 540 1200; sleep 2; cap lector-barras; adb shell input tap 980 1200; sleep 3; cap lector-pag2; atras; sleep 2; cap tras-lector; }
  # Deslizar un capítulo (gesto).
  bajar; adb shell input swipe 200 1500 800 1500 300; sleep 2; cap ficha-deslizar
  atras; atras; }

# ── Cómic local: se genera un .cbz de 8 páginas, se importa con el selector del sistema, ficha y lector
for k in 1 2 3; do atras; done; abrir 6
python3 - <<'PY'
import zlib, struct, zipfile
def png(w, h, rgb):
    raw = b''.join(b'\x00' + bytes(rgb) * w for _ in range(h))
    def ch(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    return b'\x89PNG\r\n\x1a\n' + ch(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + ch(b'IDAT', zlib.compress(raw, 9)) + ch(b'IEND', b'')
with zipfile.ZipFile('Prueba.cbz', 'w') as z:
    for i in range(8): z.writestr('%02d.png' % i, png(600, 900, ((40 + i * 25) % 255, 90, (200 - i * 20) % 255)))
PY
adb push Prueba.cbz /sdcard/Download/Prueba.cbz
adb shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1; sleep 3
tocar "Inicio"; tocar "Añadir cómic" && { sleep 5; cap selector
  tocar "Prueba.cbz" || { tocar "Show roots" || tocar "Mostrar raíces"; tocar "Downloads" || tocar "Descargas"; sleep 2; tocar "Prueba.cbz"; }
  sleep 8; cap tras-importar
  tocar "Biblioteca"; sleep 2; tocar "Prueba" && { sleep 3; cap ficha-local; bajar; cap ficha-local-2; arriba
    tocar "Leer" || tocar "Reanudar"; sleep 6; tocar "Got it" || tocar "Entendido"; sleep 1; cap lector-local; adb shell input tap 540 1200; sleep 2; cap lector-local-barras
    adb shell input tap 540 1200; sleep 1; adb shell input tap 100 1200; sleep 2; adb shell input tap 100 1200; sleep 2; cap lector-local-pag3
    dump; echo "  lector: $(grep -oE 'text="[0-9]+ / [0-9]+"' ui.xml | head -1)" >> $R
    atras; sleep 2; cap tras-lector-local; atras; } ; }

# ── Con algo en la biblioteca
for k in 1 2 3; do atras; done; abrir 6
tocar "Biblioteca"; sleep 3; cap biblioteca-llena
bajar; cap biblioteca-barra-recogida; arriba; cap biblioteca-barra-abierta
tocar "Filtrar y ordenar" && { cap biblioteca-panel; atras; }
tocar "Inicio"; sleep 3; cap inicio-portada
tocar "Inicio"; sleep 2; cap inicio-contenido; bajar; cap inicio-contenido-2
tocar "Historial"; sleep 3; cap historial-lleno
tocar "Novedades"; sleep 3; cap novedades

# ── Búsqueda global
tocar "Explorar"; tocar "Búsqueda global" && { adb shell input text "solo"; adb shell input keyevent 66; sleep 15; cap busqueda-global; atras; }

# ── Rotación (tablet / horizontal)
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; cap horizontal
adb shell settings put system user_rotation 0; sleep 3

# ── Monkey: 2500 toques al azar para cazar cierres
adb shell monkey -p $PKG --throttle 120 --pct-syskeys 0 --pct-appswitch 2 -s 7 -v 2500 > monkey.txt 2>&1
# Si se colgó, qué estaba haciendo el hilo principal (y quién tenía lo que esperaba).
if grep -q "ANR in" monkey.txt; then
  adb root >/dev/null 2>&1; sleep 3
  { echo "===== Colgada (ANR) ====="; grep -A4 "ANR in" monkey.txt | cut -c1-220
    f=$(adb shell ls -t /data/anr 2>/dev/null | head -1 | tr -d '\r'); adb shell cat "/data/anr/$f" > anr.txt
    grep -m1 -A45 '^"main"' anr.txt; echo "-- hilos de la app:"; grep -E '^"' anr.txt | cut -c1-90 | head -60
    grep -E "waiting to lock|locked <" anr.txt | sort | uniq -c | sort -rn | head -12; grep -E "Total number of allocations|Heap:|Total time waiting for GC" anr.txt; } > colgada.txt
fi
cap tras-monkey

adb logcat -d > logcat-silencio.txt
{ echo "===== Recorrido ====="; cat $R
  echo "===== Cierres (FATAL) ====="; grep -B2 -A30 "FATAL EXCEPTION" logcat-silencio.txt | head -200
  [ -f colgada.txt ] && cat colgada.txt
  echo "===== Monkey ====="; grep -E "CRASH|ANR|Monkey finished|Events injected" monkey.txt | head -20
  echo "===== Errores de Compose / avisos graves ====="; grep -E "E AndroidRuntime|IllegalArgument|IllegalState|NullPointer|IndexOutOfBounds" logcat-silencio.txt | head -40
  echo "===== Red / fuente (catálogo) ====="; grep -iE "eternal|HttpException|SocketTimeout|UnknownHost|SSLHandshake|cloudflare|HTTP error|LectorPrueba" logcat-silencio.txt | tail -20 | cut -c1-260
  echo "===== ultimo_fallo ====="; adb shell run-as $PKG cat files/ultimo_fallo.txt 2>/dev/null | head -80; } > fallos.txt
cat fallos.txt
