#!/bin/bash
# Búsqueda global con la extensión Hitomi en varios idiomas a la vez: memoria máxima, cierres y resultado de cada
# fuente. Solo anota cifras; no guarda capturas (contenido para adultos).
PKG=com.example.lector.silencio
EXT=eu.kanade.tachiyomi.extension.all.hitomi
R=memoria.txt; : > $R
echo "tamaños de los índices (bytes):" >> $R
for i in index-all index-english index-spanish index-japanese index-chinese popular/year-all; do
  echo "  $i $(curl -sSI -m 20 -H 'Referer: https://hitomi.la/' https://ltn.gold-usergeneratedcontent.net/$i.nozomi 2>&1 | tr -d '\r' | grep -iE '^HTTP|^content-length|^curl' | tr '\n' ' ')" >> $R
done
curl -sL -o indice.pb https://github.com/yuzono/cursed-manga-repo/raw/repo/index.pb
(gzip -dc indice.pb 2>/dev/null || cat indice.pb) > indice.bin
URL=$(grep -aoE 'https://github\.com/yuzono/cursed-manga-repo/releases/download/[0-9]+/tachiyomi-all\.hitomi-v[0-9.]+[0-9]\.apk' indice.bin | head -1)
echo "extensión: $URL" >> $R
curl -sL -o hitomi.apk "$URL"
# Mismo techo que el Galaxy A57 (512 MB con largeHeap). Hace falta reiniciar Android para que lo tome.
adb root >/dev/null; sleep 3
adb shell setprop dalvik.vm.heapgrowthlimit 256m; adb shell setprop dalvik.vm.heapsize 512m
adb shell stop; sleep 2; adb shell start; sleep 5
adb wait-for-device; for i in $(seq 1 60); do adb shell pm path android >/dev/null 2>&1 && [ "$(adb shell getprop init.svc.bootanim | tr -d '\r')" = stopped ] && break; sleep 3; done; sleep 10
adb install -r hitomi.apk >> $R 2>&1
adb install -r app/build/outputs/apk/silencio/app-silencio.apk >> $R 2>&1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
n=-1
escena() { # $1 consulta, $2 idiomas, $3 segundos como mucho, $4 modo, $5 cuántas fuentes se esperan
  n=$((n+1)); adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb logcat -c
  adb shell "am start -n $PKG/com.example.lector.MainActivity --es destino 'probar-memoria:$EXT|$1|$2|$4'" >/dev/null
  sleep 12
  for i in $(seq 1 $(( ($3-12)/3 ))); do
    sleep 3; [ -z "$(adb shell pidof $PKG)" ] && break
    [ "$(adb logcat -d -s LectorPrueba | grep -c ' busqueda ')" -ge "$5" ] && { sleep 6; break; }
  done
  adb logcat -d > "logcat-memoria-$n.txt"
  { echo; echo "===== $n: «$1» idiomas=${2:-todos} $4 ====="
    grep "LectorPrueba" "logcat-memoria-$n.txt" | grep -E "memoria|busqueda" | sed 's/.*LectorPrueba: //' | head -34
    echo "heap: $(grep -oE 'heap usado=[0-9]+' "logcat-memoria-$n.txt" | grep -oE '[0-9]+' | tr '\n' ' ')"
    echo "pico: $(grep -oE 'heap .*pico=.*' "logcat-memoria-$n.txt" | tail -1)"
    echo "respuestas más grandes:"; grep -oE 'red [0-9]+ .*' "logcat-memoria-$n.txt" | sort -k3 -n -r | uniq | head -4
    echo "peticiones: $(grep -c 'LectorPrueba: red ' "logcat-memoria-$n.txt")"
    grep -E "OutOfMemoryError|SIN MEMORIA" "logcat-memoria-$n.txt" | cut -c1-260 | cut -d' ' -f6- | sort | uniq -c | sort -rn | head -6
    grep -A9 "FATAL EXCEPTION" "logcat-memoria-$n.txt" | cut -c32-250 | head -20
    [ -n "$(adb shell pidof $PKG)" ] && echo "RESULTADO: la app sigue abierta" || echo "RESULTADO: LA APP SE CERRÓ"
  } >> $R; }
LARGO="ore_no_imouto_ga_konna_ni_kawaii_wake_ga_nai_to_omou_no_wa_boku_dake_kamo_shirenai"
escena "one_piece" "es,en,all" 50 "" 3 # calentamiento
escena "the_love_of_my_life" "" 75 "" 26
escena "$LARGO" "ja" 45 relacionados 1
escena "$LARGO" "en,ja,es,all" 45 relacionados 4
escena "$LARGO" "" 90 "" 26
escena "the_love_of_my_life" "" 75 lastre300 26
escena "$LARGO" "en,ja,es" 45 relacionados,lastre300 3
cat $R
