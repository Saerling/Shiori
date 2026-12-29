#!/bin/bash
# Mediciones de rendimiento de Shiori en el emulador (mismas pasadas antes y después de cada optimización):
# arranque en frío, memoria, fotogramas con saltos al desplazar, y lo que gasta la app QUIETA (CPU y fotogramas que
# dibuja sin que nadie la toque: si pinta en reposo, gasta batería). Deja el resumen en rendimiento.txt.
PKG=${PKG:-com.example.lector.silencio}
APK=${APK:-app/build/outputs/apk/silencio/app-silencio.apk}
OUT=rendimiento.txt
: > $OUT
adb install -r "$APK" >/dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
# Un aviso del sistema («… no responde») encima de la app se tragaba los toques y las medidas salían en cero.
adb shell settings put global hide_error_dialogs 1
TAM=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${TAM%x*}; H=${TAM#*x}
ACT=$PKG/com.example.lector.MainActivity

mediana() { sort -n | awk '{a[NR]=$1} END {if (NR==0) print "-"; else print a[int((NR+1)/2)]}'; }
arranque() { # arranque en frío, 5 veces: tiempo total que informa el sistema
  for i in 1 2 3 4 5; do adb shell am force-stop $PKG; sleep 1
    adb shell am start -W -n $ACT 2>/dev/null | grep -oE "TotalTime: [0-9]+" | grep -oE "[0-9]+"; sleep 3; done | mediana; }
cpu_ms() { # tiempo de CPU (usuario + sistema) del proceso, en ms
  local pid; pid=$(adb shell pidof $PKG | tr -d '\r'); [ -z "$pid" ] && { echo 0; return; }
  adb shell cat /proc/$pid/stat | awk '{print ($14+$15)*10}'; }
memoria() { adb shell dumpsys meminfo $PKG | grep -E "Java Heap:|Native Heap:|Graphics:|TOTAL PSS:" | sed 's/  */ /g' | tr '\n' ';' | cut -c1-200; }
reposo() { # $1 = nombre. 15 s sin tocar nada: CPU gastada y fotogramas dibujados.
  sleep 4; adb shell dumpsys gfxinfo $PKG reset >/dev/null
  local a b; a=$(cpu_ms); sleep 15; b=$(cpu_ms)
  local f; f=$(adb shell dumpsys gfxinfo $PKG | grep -m1 "Total frames rendered" | grep -oE "[0-9]+")
  echo "reposo $1: cpu=$((b-a))ms/15s fotogramas=${f:-?}" >> $OUT; }
desplazar() { # $1 = nombre. 12 deslizamientos rápidos y la estadística de fotogramas.
  adb shell dumpsys gfxinfo $PKG reset >/dev/null
  local a b; a=$(cpu_ms)
  for i in 1 2 3 4 5 6; do adb shell input swipe $((W/2)) $((H*80/100)) $((W/2)) $((H*25/100)) 120; sleep 0.4; done
  for i in 1 2 3 4 5 6; do adb shell input swipe $((W/2)) $((H*25/100)) $((W/2)) $((H*80/100)) 120; sleep 0.4; done
  sleep 1; b=$(cpu_ms)
  local g; g=$(adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames:|90th percentile|99th percentile" | head -4 | sed 's/  */ /g' | tr '\n' ';')
  echo "desplazar $1: cpu=$((b-a))ms $g" >> $OUT
  case "$g" in "Total frames rendered: 0;"*) echo "  nada se movió; delante está: $(adb shell dumpsys window | grep -m1 mCurrentFocus)" >> $OUT
    adb logcat -d | grep -E "ANR in" | tail -3 >> $OUT;; esac; }
pantalla() { adb shell am start -n $ACT --es destino "probar-pantalla:$1" >/dev/null; sleep 4; }
pestana() { # toca la pestaña con ese texto (en el APK no depurable no hay atajos de prueba)
  adb shell am start -n $ACT >/dev/null; sleep 3
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  local b; b=$(grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" ui.xml | head -1 | grep -oE '[0-9]+' | tail -4 | tr '\n' ' ')
  [ -z "$b" ] && { echo "  no encontré la pestaña $1" >> $OUT; return; }
  set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 4; }

echo "===== Rendimiento ($PKG) =====" >> $OUT
echo "APK: $(stat -c %s "$APK") bytes" >> $OUT
echo "arranque en frío (biblioteca vacía): $(arranque) ms" >> $OUT
reposo inicio-vacio
pantalla Library; reposo biblioteca-vacia
echo "memoria (vacía): $(memoria)" >> $OUT

# Biblioteca grande: copia de Mihon con 600 mangas y 48.000 capítulos.
adb shell am force-stop $PKG
adb push pruebas/tachibk/enorme.tachibk /data/local/tmp/enorme.tachibk >/dev/null
adb shell chmod 644 /data/local/tmp/enorme.tachibk
adb shell run-as $PKG cp /data/local/tmp/enorme.tachibk files/enorme.tachibk
adb logcat -c
adb shell am start -n $ACT --es destino "probar-restaurar:/data/user/0/$PKG/files/enorme.tachibk" >/dev/null
for i in $(seq 1 96); do adb logcat -d | grep -q "restaurar ms=" && break; sleep 5; done
echo "restaurar copia enorme: $(adb logcat -d | grep -o 'restaurar ms=[0-9]*' | tail -1)" >> $OUT
echo "memoria tras restaurar: $(memoria)" >> $OUT
sleep 5
echo "arranque en frío (600 mangas): $(arranque) ms" >> $OUT
reposo inicio-lleno; desplazar inicio
pantalla Library; sleep 6; reposo biblioteca-llena
desplazar biblioteca
pantalla Updates; sleep 3; reposo novedades; desplazar novedades
pantalla History; sleep 3; desplazar historial
pantalla More; reposo mas
echo "memoria tras recorrer: $(memoria)" >> $OUT
# En segundo plano: la app no debería gastar nada.
adb shell input keyevent KEYCODE_HOME; sleep 5
a=$(cpu_ms); sleep 20; b=$(cpu_ms); echo "segundo plano: cpu=$((b-a))ms/20s" >> $OUT
echo "trabajos programados: $(adb shell dumpsys jobscheduler | grep -c "$PKG")" >> $OUT
adb shell run-as $PKG du -sk files cache 2>/dev/null | tr '\n' ' ' | sed 's/^/disco (KB): /' >> $OUT; echo >> $OUT
echo "disco por carpeta (KB): $(adb shell run-as $PKG sh -c 'du -sk files/* shared_prefs 2>/dev/null' | sort -rn | head -8 | tr '\t\n' ': ')" >> $OUT
adb logcat -d | grep -E "FATAL EXCEPTION|OutOfMemoryError" | head -5 >> $OUT

# La versión que se instala de verdad (no depurable): recién instalada, como tras una actualización, y después de
# que Android la compile con su perfil (lo que hace él solo con el móvil en reposo).
if [ -f "$APK_REAL" ]; then
  # Misma firma: se instala encima y conserva la biblioteca de 600 mangas.
  adb install -r "$APK_REAL" >/dev/null
  echo "---- APK optimizado (no depurable), con los 600 mangas ----" >> $OUT
  echo "arranque en frío recién actualizada: $(arranque) ms" >> $OUT
  reposo inicio-real
  pestana Biblioteca; sleep 4; desplazar biblioteca-real
  pestana Historial; sleep 3; desplazar historial-real
  echo "memoria (real): $(memoria)" >> $OUT
  adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n $PKG/androidx.profileinstaller.ProfileInstallReceiver >/dev/null 2>&1; sleep 5
  adb shell am force-stop $PKG; adb shell cmd package compile -f -m speed-profile $PKG >/dev/null 2>&1
  echo "arranque en frío tras compilar el perfil: $(arranque) ms" >> $OUT
  pestana Biblioteca; sleep 4; desplazar biblioteca-real-perfil
fi
cat $OUT
