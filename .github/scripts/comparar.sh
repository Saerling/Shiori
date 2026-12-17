#!/bin/bash
# Shiori frente a Komikku en el mismo emulador: instala el último APK publicado de cada una y la misma extensión
# (MangaDex, de keiyoushi), recorre las pestañas, Ajustes, una fuente, una ficha y el lector, y mide arranque,
# memoria y tamaño. Deja capturas (cmp-<app>-NN-nombre.png) y comparacion.txt.
R=comparacion.txt
: > $R
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  if grep -q "isn't responding" ui.xml; then tocar_en "Wait" 1; fi; }
caja() { # bounds del primer nodo cuyo texto o descripción coincide (expresión regular, sin distinguir mayúsculas)
  grep -oiE "(text|content-desc)=\"($1)\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" ui.xml | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]'; }
tocar_en() { local b; b=$(caja "$1"); [ -z "$b" ] && return 1
  set -- $(echo $b | grep -oE '[0-9]+'); adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2; return 0; }
tocar() { # $1 regex; reintenta bajando la pantalla hasta 4 veces
  for k in 1 2 3 4 5; do dump; tocar_en "$1" && return 0; adb shell input swipe 540 1600 540 900 300; sleep 1; done
  echo "  [$APP] no encontré «$1» (en pantalla: $(grep -oE '(text|content-desc)="[^"]+"' ui.xml | head -12 | cut -d'"' -f2 | tr '\n' '|'))" >> $R; return 1; }
cap() { N=$((N+1)); adb exec-out screencap -p > "$(printf "cmp-%s-%02d-%s.png" $APP $N "$1")"
  [ -z "$(adb shell pidof $PKG)" ] && { echo "  [$APP] $1: SE CERRÓ" >> $R; adb logcat -d | grep -A20 "FATAL EXCEPTION" | tail -22 >> $R; lanzar; }; }
lanzar() { adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8; }
atras() { adb shell input keyevent 4; sleep 2; }
bajar() { adb shell input swipe 540 1700 540 700 400; sleep 2; }
medir() {
  local act; act=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $PKG | tail -1 | tr -d '\r')
  local t=""; for k in 1 2 3; do adb shell am force-stop $PKG; sleep 2
    t="$t $(adb shell am start -W -n "$act" | grep TotalTime | grep -oE '[0-9]+')"; sleep 6; done
  echo "[$APP] arranque en frío (ms): $t" >> $R
  echo "[$APP] tamaño del APK: $(du -k "$1" | cut -f1) KB" >> $R; }
memoria() { echo "[$APP] memoria $1: $(adb shell dumpsys meminfo $PKG | grep -E 'TOTAL PSS:' | sed 's/  */ /g' | cut -c1-80)" >> $R; }

adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0

# ── Extensión común (MangaDex de keiyoushi)
curl -sL https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json -o idx.json
EXT=$(grep -oE '"apk":"tachiyomi-all\.mangadex-v[^"]+\.apk"' idx.json | head -1 | cut -d'"' -f4)
curl -sL -o ext.apk "https://raw.githubusercontent.com/keiyoushi/extensions/repo/apk/$EXT" && adb install -r ext.apk >/dev/null && echo "extensión: $EXT" >> $R

# ══ Komikku
APP=komikku; PKG=$(aapt2 dump badging komikku.apk 2>/dev/null | grep -oE "package: name='[^']+'" | cut -d"'" -f2); N=0
[ -z "$PKG" ] && PKG=app.komikku
adb install -r komikku.apk >/dev/null && echo "[$APP] instalado ($PKG)" >> $R
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow 2>/dev/null
lanzar; cap bienvenida
# Bienvenida: tema → carpeta (selector del sistema) → permisos → guías
tocar "Next"; cap tema
tocar "Select a folder"; sleep 3
# La raíz no se puede elegir: se crea una carpeta «Komikku» y se usa esa.
dump; tocar_en "Create new folder|CREATE NEW FOLDER|New folder"; sleep 2; adb shell input text Komikku; sleep 1; dump; tocar_en "OK"; sleep 3
dump; tocar_en "Use this folder|USE THIS FOLDER"; sleep 2; dump; tocar_en "Allow|ALLOW"; sleep 3; cap carpeta
tocar "Next"; tocar "Next"; cap permisos; tocar "Get started|Next"; sleep 4; dump; tocar_en "Get started" ; sleep 3
dump; tocar_en "Close|OK|Dismiss|Cancel"; cap inicio
for t in "Library" "Updates" "History" "Browse" "More"; do tocar "$t" && cap "tab-$t"; done
tocar "More"; tocar "Settings"; cap ajustes; bajar; cap ajustes-2
for f in "Appearance" "Library" "Reader" "Downloads" "Tracking" "Browse" "Data and storage" "Security and privacy" "Advanced"; do
  dump; tocar_en "$f" || { adb shell input swipe 540 800 540 1700 300; tocar "$f"; } && { cap "aj-$f"; bajar; cap "aj-$f-2"; bajar; cap "aj-$f-3"; atras; }
done
atras; atras
# Fuente, catálogo, ficha y lector
tocar "Browse"; dump; tocar_en "Extensions"; sleep 3; dump; tocar_en "Trust"; cap extensiones; tocar_en "Sources"; sleep 2; dump
tocar "MangaDex" && { sleep 8; cap catalogo; memoria catalogo
  adb shell input tap 270 750; sleep 8; cap ficha; bajar; cap ficha-2
  dump; tocar_en "Start|Read|Resume" && { sleep 10; cap lector; adb shell input tap 540 1200; sleep 2; cap lector-menu; memoria lector; atras; atras; }
  atras; atras; }
medir komikku.apk; memoria final
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 >> $R

# ══ Shiori
APP=shiori; PKG=$(aapt2 dump badging shiori.apk 2>/dev/null | grep -oE "package: name='[^']+'" | cut -d"'" -f2); N=0
[ -z "$PKG" ] && PKG=com.example.lector
adb install -r shiori.apk >/dev/null && echo "[$APP] instalado ($PKG)" >> $R
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow 2>/dev/null
adb logcat -c
lanzar; sleep 4; dump; tocar_en "Más tarde"; dump; tocar_en "Permitir|Allow|Aceptar|Entendido|Cerrar"; cap inicio
for t in "Biblioteca" "Explorar" "Novedades" "Historial" "Más"; do tocar "$t" && cap "tab-$t"; done
tocar "Más"; tocar "Ajustes"; cap ajustes; bajar; cap ajustes-2
for f in "Aspecto" "Biblioteca" "Visor" "Descargas" "Seguimiento" "Explorar" "Datos y almacenamiento" "Seguridad y privacidad" "Avanzado"; do
  dump; tocar_en "$f" || { adb shell input swipe 540 800 540 1700 300; tocar "$f"; } && { cap "aj-$f"; bajar; cap "aj-$f-2"; bajar; cap "aj-$f-3"; atras; }
done
atras; atras
tocar "Explorar"; sleep 3; dump; tocar_en "Confiar|Trust"; cap explorar
tocar "MangaDex" && { sleep 8; cap catalogo; memoria catalogo
  adb shell input tap 270 750; sleep 8; cap ficha; bajar; cap ficha-2
  dump; tocar_en "Leer|Empezar|Continuar|Comenzar" && { sleep 10; cap lector; adb shell input tap 540 1200; sleep 2; cap lector-menu; memoria lector; atras; atras; }
  atras; atras; }
medir shiori.apk; memoria final
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 >> $R
echo "capturas: $(ls cmp-*.png | wc -l)" >> $R
