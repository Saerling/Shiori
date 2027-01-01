#!/bin/bash
# Lo que gasta Shiori al buscar y al leer, la versión de antes contra la de ahora, con fuentes de mentira (pruebas/).
# $1 = escena: busqueda | larga | normal | manga | biblioteca. Necesita apk/{antes,ahora}.apk, apk/ahora-prueba.apk y apk/ext/*.apk.
# cpu: CPU de la app. todo: CPU de la máquina virtual entera, que incluye lo que dibuja (el emulador no tiene GPU).
bash .github/scripts/vigia.sh $$ &
E=$1; VUELTAS=${2:-2}; PKG=com.example.lector.silencio; ACT=$PKG/com.example.lector.MainActivity; OUT=consumo-$E.txt; : > $OUT
AY="python3 -I .github/scripts/consumo.py"
TAM=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${TAM%x*}; H=${TAM#*x}
QEMU=$(pgrep -f 'qemu-system' | head -1)
cpu() { local p; p=$(adb shell pidof $PKG | tr -d '\r'); [ -z "$p" ] && { echo 0; return; }; adb shell cat /proc/$p/stat | awk '{print ($14+$15)*10}'; }
todo() { awk '{print ($14+$15)*10}' /proc/$QEMU/stat; }
poner() { adb push "$1" /data/local/tmp/x >/dev/null; adb shell chmod 644 /data/local/tmp/x; adb shell run-as $PKG cp /data/local/tmp/x "$2"; }
tocar() { # $1 = texto o descripción, $2 = cuál (0 el primero, -1 el último)
  local i p; for i in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1
    p=$($AY punto u.xml "$1" ${2:-0}); [ -n "$p" ] && { adb shell input tap $p; return 0; }; sleep 2
  done
  echo "  NO ENCONTRÉ «$1»; se ve: $(grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | head -14 | tr '\n' '|')" >> $OUT; return 1; }
desde() { adb shell dumpsys gfxinfo $PKG reset >/dev/null; C0=$(cpu); T0=$(todo); M0=$(date +%s%N); }
hasta() { # $1 = nombre de la medida
  local c t m g; c=$(cpu); t=$(todo); m=$(date +%s%N)
  g=$(adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|50th percentile|90th percentile|99th percentile|Number Slow bitmap uploads|Number Missed Vsync" | head -6 | sed -E 's/^ *//; s/Total frames rendered/fotogramas/; s/th percentile/%/; s/Number Slow bitmap uploads/subidas lentas/; s/Number Missed Vsync/vsync perdidos/' | tr '\n' ';')
  echo "$NOMBRE | $1 | cpu=$((c-C0))ms todo=$((t-T0))ms en $(( (m-M0)/1000000 ))ms | $g" >> $OUT; }
memoria() { echo "$NOMBRE | memoria | $(adb shell dumpsys meminfo $PKG | grep -E 'Java Heap:|Native Heap:|Graphics:|TOTAL PSS:' | sed 's/  */ /g' | tr '\n' ';' | cut -c1-150)" >> $OUT
  echo "$NOMBRE | reparto (KB) | $(adb shell dumpsys meminfo $PKG | awk '/^ *(Dalvik Other|Unknown|Native Heap|Dalvik Heap|\.[a-z]+ mmap|Other mmap|Other dev|Ashmem|Stack) /{n=$1" "$2; for(i=2;i<=NF;i++) if($i ~ /^[0-9]+$/){ if($i>4000) printf "%s=%s; ", n, $i; break}}')" >> $OUT; }

abrir() { adb shell am force-stop $PKG; adb shell "rm -rf /data/data/$PKG/cache/paginas /data/data/$PKG/cache/imagenes"; : > peticiones.txt
  desde; C0=0; local w; w=$(adb shell am start -W -n $ACT | grep -oE "TotalTime: [0-9]+"); sleep 40; hasta "abrir la app (40 s)"
  echo "$NOMBRE | abrir, por hilo (ms) | $w; $(adb shell "cat /proc/\$(pidof $PKG)/task/*/stat" | sed -E 's/^[0-9]+ \(([^)]*)\) /\1|/' | awk -F'|' '{split($2,c," "); n=$1; gsub(/[-0-9 ]+$/,"",n); t[n]+=(c[12]+c[13])*10} END{for(n in t) if(t[n]>=60) print t[n], n}' | sort -rn | head -9 | tr '\n' ';')" >> $OUT; }
buscar() { abrir; memoria
  # «abrir-url» con un texto cualquiera abre la búsqueda global con él ya escrito.
  desde; adb shell "am start -n $ACT --es destino 'abrir-url:prueba'" >/dev/null; sleep 100; hasta "100 s buscando en 560 fuentes"
  echo "$NOMBRE | van | $($AY buscadas peticiones.txt _)" >> $OUT
  adb exec-out screencap -p > "pantalla-$E-$V-buscando.png"
  desde; for i in 1 2 3 4 5 6; do adb shell input swipe $((W/2)) $((H*80/100)) $((W/2)) $((H*30/100)) 150; sleep 0.6; done; hasta "bajar por los resultados"
  tocar "Resultado *" 4 && { sleep 12; : > peticiones.txt; desde; adb shell input keyevent KEYCODE_BACK; sleep 40; hasta "volver de un manga a la búsqueda (40 s)"
  echo "$NOMBRE | al volver | $($AY buscadas peticiones.txt _)" >> $OUT; }
  memoria; adb exec-out screencap -p > "pantalla-$E-$V.png"
  adb shell input keyevent KEYCODE_HOME; sleep 15; echo "$NOMBRE | en segundo plano:" >> $OUT; memoria; }
leer() { # $1 = serie, $2 = título
  abrir; tocar Explorar; sleep 3; tocar "Prueba 1001"; sleep 5; tocar "$2"; sleep 6
  desde; tocar "Empezar a leer|Continuar cap*"; sleep 10; hasta "abrir el capítulo (10 s)"
  desde
  for i in $(seq 1 22); do
    if [ "$1" = manga ]; then adb shell input tap $((W/2)) $((H*88/100)); sleep 0.9
    else adb shell input swipe $((W/2)) $((H*78/100)) $((W/2)) $((H*22/100)) 130; sleep 0.5; fi
  done; hasta "leer"
  sleep 6; desde; sleep 8; hasta "8 s con la página quieta"; memoria
  echo "$NOMBRE | páginas | $($AY pedidas peticiones.txt $1)" >> $OUT
  adb exec-out screencap -p > "pantalla-$E-$V.png"; }
biblioteca() { abrir; tocar Biblioteca; sleep 5; tocar Buscar; sleep 2; tocar "Título, autor:, genero:, fuente:, -excluir"; sleep 1
  desde; for l in m a n g a; do adb shell input text $l; sleep 0.35; done; for i in 1 2 3 4 5; do adb shell input keyevent KEYCODE_DEL; sleep 0.35; done; sleep 1; hasta "escribir y borrar 5 letras"; memoria; }

(python3 pruebas/servidor.py > servidor.txt 2>&1 &)
adb root >/dev/null; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1 # el aviso de que el lanzador no responde tapaba la app
adb push apk/ext /data/local/tmp/ >/dev/null
adb shell 'cd /data/local/tmp/ext && ls | xargs -n 1 -P 4 pm install -r >/dev/null 2>&1; rm -rf /data/local/tmp/ext'
echo "extensiones instaladas: $(adb shell pm list packages | grep -c extension.es.prueba)" >> $OUT
adb install -r apk/ahora-prueba.apk >/dev/null; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
grep -q listo servidor.txt || sleep 15
adb logcat -c; adb shell "am start -n $ACT --es destino 'probar-memoria:eu.kanade.tachiyomi.extension.es.prueba*|x||'" >/dev/null
for i in $(seq 1 60); do sleep 4; adb logcat -d -s LectorPrueba | grep -q "memoria: " && break; done; sleep 4
echo "$(adb logcat -d -s LectorPrueba | grep -oE 'memoria: .*|heap .*max=.*' | head -2 | tr '\n' ' ')" >> $OUT
adb shell am force-stop $PKG
adb exec-out run-as $PKG cat shared_prefs/lector.xml > lector.xml; $AY modos lector.xml; poner lector.xml shared_prefs/lector.xml
if [ $E = biblioteca ]; then
  poner pruebas/tachibk/enorme.tachibk files/enorme.tachibk; adb logcat -c
  adb shell am start -n $ACT --es destino "probar-restaurar:/data/user/0/$PKG/files/enorme.tachibk" >/dev/null
  for i in $(seq 1 96); do adb logcat -d | grep -q "restaurar ms=" && break; sleep 5; done; sleep 5
fi
for n in $(seq 1 $VUELTAS); do for V in antes ahora; do
  adb install -r apk/$V.apk >/dev/null || echo "NO SE INSTALÓ $V" >> $OUT
  adb shell cmd package compile -f -m speed $PKG >/dev/null 2>&1
  NOMBRE="$V $n"; adb logcat -c
  case $E in busqueda) buscar;; biblioteca) biblioteca;; larga) leer larga "Tira larga";; normal) leer normal "Tira normal";; manga) leer manga "Manga paginado";; esac
  [ -z "$(adb shell pidof $PKG)" ] && echo "$NOMBRE | LA APP SE CERRÓ" >> $OUT
  adb logcat -d | grep -E "FATAL EXCEPTION|OutOfMemoryError|ANR in" | head -4 >> $OUT
done; done
cat $OUT
# Las capturas, pequeñas y en texto: el registro es lo único que se puede leer desde fuera.
for f in pantalla-$E-*.png; do [ -f "$f" ] && echo "CAPTURA $f" && python3 -c "
import base64,io,sys;from PIL import Image
i=Image.open(sys.argv[1]).convert('RGB');i.thumbnail((360,800));b=io.BytesIO();i.save(b,'JPEG',quality=60);print(base64.b64encode(b.getvalue()).decode())" "$f"; done; true
