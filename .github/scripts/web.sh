#!/bin/bash
# El WebView de la app en el emulador: qué tapa la app, teclado, ventanas que abre la web, giro y Manta de verdad.
PKG=com.example.lector.silencio; ACT=$PKG/com.example.lector.MainActivity; mkdir -p caps; OUT=caps/web.txt; : > $OUT
AY="python3 -I .github/scripts/consumo.py"
arbol() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1; }
punto() { local i; for i in 1 2 3 4; do arbol; P=$($AY punto u.xml "$1" 0); [ -n "$P" ] && return 0; sleep 2; done
  echo "  NO ENCONTRÉ «$1»; se ve: $(grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | head -24 | tr '\n' '|')" >> $OUT; return 1; }
tocar() { punto "$1" && adb shell input tap $P && sleep 3; }
cap() { [ -z "$(adb shell pidof $PKG)" ] && { echo "$1: SE CERRÓ" >> $OUT; adb logcat -d | grep -A25 "FATAL EXCEPTION" | tail -26 >> $OUT; adb logcat -c; adb shell am start -n $ACT; sleep 8; }
  adb exec-out screencap -p > "caps/$1.png"; arbol; echo "$1: $(grep -oE 'text="(MIDE|ventana:)[^"]*"' u.xml | tr '\n' ' ')" >> $OUT; }
abrir() { adb shell am force-stop $PKG; sleep 1; adb shell "am start -n $ACT --es destino 'probar-web:$1'" >/dev/null; sleep ${2:-14}; }
(cd pruebas/web && python3 -m http.server 8000 >/dev/null 2>&1 &)
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put secure show_ime_with_hard_keyboard 1
adb install -r app/build/outputs/apk/silencio/app-silencio.apk >/dev/null; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell am start -n $ACT >/dev/null; sleep 20
abrir http://10.0.2.2:8000/index.html 20; cap 01-pagina
adb shell input tap 540 1247; sleep 4; cap 02-teclado
adb shell dumpsys input_method | grep -q "mInputShown=true" && { adb shell input keyevent 4; sleep 2; } || echo "  el teclado no salió" >> $OUT
tocar "Abrir ventana"; cap 03-ventana; tocar "Entrar"; cap 04-tras-entrar
tocar "Enlace nuevo"; cap 05-enlace-nuevo; adb shell input keyevent 4; sleep 2; cap 06-atras-cierra-ventana
tocar "Más"; cap 07-menu; adb shell input keyevent 4; sleep 1
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; cap 08-girado; adb shell settings put system user_rotation 0; sleep 3
tocar "Cerrar"; cap 09-cerrado
abrir "https://manta.net/en/series/7389" 22; cap 10-manta-obra; tocar "Decline all" && cap 11-manta-sin-aviso
abrir "https://manta.net/en/episodes/267964" 25; cap 12-manta-episodio18
tocar "Decline all"; adb shell input tap 540 740; sleep 5; cap 13-manta-entrar
adb shell input keyevent 4; sleep 2; punto "Continue with Google*" || { adb shell input tap 540 740; sleep 4; }
tocar "Continue with Google*" && { sleep 9; cap 14-google; tocar "Cerrar ventana"; cap 15-vuelta-google; }
tocar "Continue with Facebook" && { sleep 9; cap 16-facebook; tocar "Cerrar ventana"; }
abrir "https://manta.net/en/episodes/266685" 25; cap 17-manta-lector
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" -A20 | head -60 >> $OUT
cat $OUT; pkill -f "http.server 8000"; true
