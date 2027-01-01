#!/bin/bash
# vigia.sh <pid>: si el emulador se apaga solo, lo dice, cuenta por qué (memoria del servidor y avisos del núcleo) y termina la prueba.
# Sin esto, adb se quedaba esperándolo una hora.
mal=0
while sleep 5 && kill -0 $1 2>/dev/null; do
  echo "$(date +%T) usada/libre MB $(free -m | awk 'NR==2{print $3"/"$7}') emulador MB $(ps -eo rss,args | awk '/qemu-system/ && !/awk/{s+=$1} END{print int(s/1024)}')" >> memoria-servidor.txt
  if timeout 4 adb get-state 2>/dev/null | grep -q device; then mal=0; else mal=$((mal+1)); fi
  if [ $mal -ge 9 ]; then
    echo "EL EMULADOR SE APAGÓ"; tail -16 memoria-servidor.txt; sudo dmesg | grep -iE "segfault|oom|killed process|qemu|traps" | tail -12
    pkill -9 -P $1; kill -9 $1; exit
  fi
done
