#!/bin/bash
# Mide Shiori con 500 y con 3000 novedades (y la versión de antes con 500): abrir la app, memoria y deslizar la pantalla.
# Necesita en la carpeta: antes-prueba.apk antes-real.apk ahora-prueba.apk ahora-real.apk. Resultado: novedades.txt.
PKG=com.example.lector.silencio; ACT=$PKG/com.example.lector.MainActivity; OUT=novedades.txt; : > $OUT
TAM=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${TAM%x*}; H=${TAM#*x}
cpu_ms() { local p; p=$(adb shell pidof $PKG | tr -d '\r'); [ -z "$p" ] && { echo 0; return; }; adb shell cat /proc/$p/stat | awk '{print ($14+$15)*10}'; }
abrir() { adb shell am start -W -n $ACT "$@" 2>/dev/null | grep -oE "TotalTime: [0-9]+" | grep -oE "[0-9]+"; }
instalar() { adb install -r "$1" >/dev/null || echo "NO SE INSTALÓ $1" >> $OUT; }
poner() { # $1 origen, $2 destino dentro de la app
  adb push "$1" /data/local/tmp/x >/dev/null; adb shell chmod 644 /data/local/tmp/x; adb shell run-as $PKG cp /data/local/tmp/x "$2"; }

medir() { # $1 = nombre, $2 = APK real
  instalar "$2"; adb shell cmd package compile -f -m speed $PKG >/dev/null 2>&1
  abrir >/dev/null; sleep 12
  local t; t=$(for i in 1 2 3 4 5 6 7 8 9; do adb shell am force-stop $PKG; sleep 1; abrir; sleep 3; done | sort -n | tr '\n' ' ')
  echo "$1 | abrir en frío (ms, ordenados): $t" >> $OUT
  sleep 6; echo "$1 | memoria en Inicio: $(adb shell dumpsys meminfo $PKG | grep -E 'Java Heap:|TOTAL PSS:' | sed 's/  */ /g' | tr '\n' ';' | cut -c1-90)" >> $OUT
  local a b; a=$(cpu_ms); abrir --es destino actualizaciones >/dev/null; sleep 5; b=$(cpu_ms)
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1
  echo "$1 | entrar a Novedades: cpu=$((b-a))ms; se ve: $(grep -oE 'text="[^"]+"' u.xml | sed 's/text=//' | head -8 | tr '\n' ' ')" >> $OUT
  adb shell dumpsys gfxinfo $PKG reset >/dev/null; a=$(cpu_ms)
  # Pocos y más hacia abajo que hacia arriba: sin llegar al final con 500 ni volver arriba del todo (tirar ahí lanza una revisión).
  for t in 1 2; do
    for i in 1 2 3 4; do adb shell input swipe $((W/2)) $((H*80/100)) $((W/2)) $((H*35/100)) 160; sleep 0.5; done
    for i in 1 2 3; do adb shell input swipe $((W/2)) $((H*35/100)) $((W/2)) $((H*80/100)) 160; sleep 0.5; done
  done
  sleep 1; b=$(cpu_ms)
  echo "$1 | deslizar: cpu=$((b-a))ms $(adb shell dumpsys gfxinfo $PKG | grep -E 'Total frames rendered|50th percentile|90th percentile|99th percentile' | head -4 | sed 's/  */ /g' | tr '\n' ';')" >> $OUT
  echo "$1 | memoria tras deslizar: $(adb shell dumpsys meminfo $PKG | grep -E 'Java Heap:|TOTAL PSS:' | sed 's/  */ /g' | tr '\n' ';' | cut -c1-90)" >> $OUT
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1
  echo "$1 | al final se ve: $(grep -oE 'text="[^"]+"' u.xml | sed 's/text=//' | grep -E 'nuevos|numero|número|Revisando' | head -4 | tr '\n' ' ')" >> $OUT
  adb shell am force-stop $PKG; }

# Biblioteca de prueba grande, una sola vez.
instalar antes-prueba.apk; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
abrir >/dev/null; sleep 8; adb shell am force-stop $PKG
poner pruebas/tachibk/enorme.tachibk files/enorme.tachibk; adb logcat -c
abrir --es destino "probar-restaurar:/data/user/0/$PKG/files/enorme.tachibk" >/dev/null
for i in $(seq 1 96); do adb logcat -d | grep -q "restaurar ms=" && break; sleep 5; done
echo "biblioteca: $(adb logcat -d | grep -o 'restaurar ms=.*' | tail -1)" >> $OUT; sleep 5

for vuelta in 1 2; do
  # La versión de antes, con 500 en las preferencias.
  instalar antes-prueba.apk; adb shell am force-stop $PKG; adb shell run-as $PKG rm -f files/novedades.txt
  adb exec-out run-as $PKG cat shared_prefs/lector.xml > lector.xml
  python3 -I .github/scripts/novedades.py 500 prefs lector.xml; poner lector.xml shared_prefs/lector.xml
  medir "v$vuelta antes, 500" antes-real.apk
  # Se actualiza encima: las 500 tienen que seguir ahí, en su archivo.
  instalar ahora-prueba.apk; abrir >/dev/null; sleep 10; adb shell am force-stop $PKG
  echo "v$vuelta al actualizar: $(adb exec-out run-as $PKG cat files/novedades.txt | wc -l) en el archivo; quedan en las preferencias: $(adb exec-out run-as $PKG cat shared_prefs/lector.xml | grep -c 'name="actualizaciones"')" >> $OUT
  medir "v$vuelta ahora, 500" ahora-real.apk
  instalar ahora-prueba.apk; adb shell am force-stop $PKG
  python3 -I .github/scripts/novedades.py 3000 archivo n.txt; poner n.txt files/novedades.txt
  medir "v$vuelta ahora, 3000" ahora-real.apk
done
adb logcat -d | grep -E "FATAL EXCEPTION|OutOfMemoryError" | head -5 >> $OUT
cat $OUT
