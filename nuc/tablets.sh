#!/bin/bash
# Keeps every wall tablet reachable over Wi-Fi, from the NUC.
# Fire tablets forget wireless debugging at every restart, and only a USB cable can turn it back on. So whenever a
# tablet shows up on this machine's USB it is switched to Wi-Fi and remembered, and remembered ones are kept connected.
# A tablet seen for the first time asks once, on its own screen, to trust this computer.
set -u
KNOWN="${HOME}/tablets.txt"   # serial address model
touch "$KNOWN"

on_wifi() { adb devices | grep -q "^$1:5555[[:space:]]*device"; }

one_round() {
  adb devices | awk '$2=="device" && $1 !~ /:/ {print $1}' | while read -r serial; do
    # A tablet that lives on the cable shows up both ways. Switching it again would drop it, so leave it be.
    ip=$(awk -v s="$serial" '$1==s {print $2}' "$KNOWN")
    [ -n "$ip" ] && on_wifi "$ip" && continue
    ip=$(adb -s "$serial" shell ip -4 addr show wlan0 </dev/null | tr -d '\r' | awk '/inet /{sub("/.*","",$2); print $2; exit}')
    [ -n "$ip" ] || { echo "$serial has no Wi-Fi yet"; continue; }
    model=$(adb -s "$serial" shell getprop ro.product.model </dev/null | tr -d '\r' | tr ' ' '_')
    adb -s "$serial" tcpip 5555 </dev/null >/dev/null && echo "$model ($serial) switched to Wi-Fi at $ip"
    grep -v "^$serial " "$KNOWN" > "$KNOWN.new"; echo "$serial $ip $model" >> "$KNOWN.new"; mv "$KNOWN.new" "$KNOWN"
    sleep 4
  done
  while read -r serial ip model; do
    on_wifi "$ip" && continue
    adb disconnect "$ip:5555" >/dev/null 2>&1
    timeout 8 adb connect "$ip:5555" 2>&1 | grep -q '^connected' && echo "$model connected at $ip"
  done < "$KNOWN"
}

adb start-server
if [ "${1:-}" = once ]; then one_round; exit; fi
while true; do one_round; sleep 20; done
