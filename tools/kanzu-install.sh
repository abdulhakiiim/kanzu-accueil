#!/bin/bash
# Kanzu Accueil · installation sur les TV Android de l'hôtel depuis un Mac (même Wi-Fi que les TV).
#
# Usage :
#   bash kanzu-install.sh                      -> cherche les TV et installe partout où c'est possible
#   bash kanzu-install.sh --url https://...    -> adresse de la page d'accueil à afficher
#   bash kanzu-install.sh --home               -> active aussi le mode accueil (touche Home)
#   bash kanzu-install.sh 192.168.1.20 ...     -> seulement ces TV
#
# Méthode : ADB par le réseau (port 5555). Les TV où ADB est fermé sont listées avec la méthode manuelle.

APK_URL="https://github.com/abdulhakiiim/kanzu-accueil/releases/latest/download/kanzu-accueil.apk"
PKG="sn.kanzudigital.accueil"
PAGE_URL=""
HOME_MODE=0
IPS=()

while [ $# -gt 0 ]; do
  case "$1" in
    --url) PAGE_URL="$2"; shift ;;
    --home) HOME_MODE=1 ;;
    *) IPS+=("$1") ;;
  esac
  shift
done

if ! command -v adb >/dev/null 2>&1; then
  echo "Installation de l'outil adb..."
  brew install android-platform-tools || { echo "Installez Homebrew puis relancez."; exit 1; }
fi

APK="$(mktemp -d)/kanzu-accueil.apk"
echo "Téléchargement de l'appli..."
curl -fsSL -o "$APK" "$APK_URL" || { echo "Téléchargement impossible (Internet ?)"; exit 1; }

# Recherche des TV qui acceptent ADB par le réseau
if [ ${#IPS[@]} -eq 0 ]; then
  MYIP=$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null)
  [ -z "$MYIP" ] && { echo "Mac non connecté au Wi-Fi."; exit 1; }
  NET=${MYIP%.*}
  echo "Recherche des TV sur $NET.0/24 (30 s)..."
  TMP=$(mktemp)
  for i in $(seq 1 254); do
    ( nc -z -G 1 "$NET.$i" 5555 >/dev/null 2>&1 && echo "$NET.$i" >> "$TMP" ) &
    [ $((i % 64)) -eq 0 ] && wait
  done
  wait
  while read -r ip; do IPS+=("$ip"); done < <(sort -t. -k4 -n "$TMP")
  rm -f "$TMP"
fi

if [ ${#IPS[@]} -eq 0 ]; then
  echo
  echo "Aucune TV n'accepte l'installation par le réseau (ADB fermé)."
  echo "Méthode manuelle sur chaque TV : Play Store > « Downloader » > adresse :"
  echo "   abdulhakiiim.github.io/kanzu-accueil"
  echo "puis « Télécharger l'appli » et installer."
  exit 0
fi

OK=(); KO=()
for ip in "${IPS[@]}"; do
  D="$ip:5555"
  echo
  echo "== TV $ip =="
  adb connect "$D" >/dev/null 2>&1
  st=$(adb -s "$D" get-state 2>&1)
  if echo "$st" | grep -q unauthorized; then
    echo "   Acceptez le message « Autoriser le débogage » sur la TV (cochez Toujours), puis relancez le script."
    KO+=("$ip (à autoriser sur la TV)"); continue
  fi
  if [ "$st" != "device" ]; then
    echo "   Connexion impossible."; KO+=("$ip (connexion)"); continue
  fi
  name=$(adb -s "$D" shell settings get global device_name 2>/dev/null | tr -d '\r')
  echo "   Appareil : ${name:-?}"
  if adb -s "$D" install -r "$APK" 2>&1 | grep -q Success; then
    adb -s "$D" shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
    adb -s "$D" shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1
    adb -s "$D" shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1
    EXTRA=(--es autostart on)
    [ -n "$PAGE_URL" ] && EXTRA+=(--es url "$PAGE_URL")
    [ $HOME_MODE -eq 1 ] && EXTRA+=(--es home on)
    adb -s "$D" shell am start -n "$PKG/.MainActivity" "${EXTRA[@]}" >/dev/null 2>&1
    if [ $HOME_MODE -eq 1 ]; then
      sleep 2
      adb -s "$D" shell cmd package set-home-activity "$PKG/.HomeAlias" >/dev/null 2>&1 \
        && echo "   Mode accueil activé." || echo "   Mode accueil : à choisir sur la TV (touche Home > Kanzu Accueil > Toujours)."
    fi
    echo "   Installée et ouverte."
    OK+=("${name:-$ip}")
  else
    echo "   Échec de l'installation."; KO+=("$ip (installation)")
  fi
done

echo
echo "===== Résultat ====="
echo "Installée sur : ${OK[*]:-aucune}"
[ ${#KO[@]} -gt 0 ] && printf 'À reprendre : %s\n' "${KO[@]}"
