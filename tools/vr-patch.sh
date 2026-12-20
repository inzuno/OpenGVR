#!/bin/bash
# Rend une application VR tierce (Cardboard, Gear VR...) « application VR Samsung » pour qu'elle
# s'affiche directement dans le casque Gear VR, et non dans l'écran virtuel Samsung (image double).
#
# Ajoute dans le manifeste :  com.samsung.android.vr.application.mode = vr_only
# puis re-signe l'application avec la clé de débogage de cet ordinateur.
#
# ATTENTION : l'application d'origine doit être DÉSINSTALLÉE (Android refuse une signature
# différente) : ses données (progression, réglages) sont perdues, et le Play Store ne pourra
# plus la mettre à jour.
#
# Usage : vr-patch.sh [--install] <paquet>
#   sans --install : prépare seulement l'APK modifié (dans ~/dev/opengvr/patch/<paquet>/)
set -euo pipefail
INSTALL=0
if [ "${1:-}" = "--install" ]; then INSTALL=1; shift; fi
PKG="${1:?Usage : vr-patch.sh [--install] <paquet>}"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
APKTOOL="${APKTOOL:-$HOME/dev/gearvr/tools/apktool.jar}"
export JAVA_HOME="${JAVA_HOME:-$(ls -d $HOME/opt/jdk-21* | head -1)}"
ADB="$SDK/platform-tools/adb ${ADB_SERIAL:+-s $ADB_SERIAL}"
KS="$HOME/.android/debug.keystore"
W="$HOME/dev/opengvr/patch/$PKG"
rm -rf "$W"; mkdir -p "$W/orig" "$W/signed"

echo "== Récupération de $PKG"
for p in $($ADB shell pm path "$PKG" | sed 's/^package://' | tr -d '\r'); do
    $ADB pull "$p" "$W/orig/" >/dev/null
done
ls "$W/orig"

echo "== Modification du manifeste"
"$JAVA_HOME/bin/java" -jar "$APKTOOL" d -f -s -o "$W/dec" "$W/orig/base.apk" >/dev/null
M="$W/dec/AndroidManifest.xml"
if grep -q 'com.samsung.android.vr.application.mode' "$M"; then
    sed -i 's#\(android:name="com.samsung.android.vr.application.mode"[^>]*android:value="\)[^"]*"#\1vr_only"#; s#\(android:value="\)[^"]*"\([^>]*android:name="com.samsung.android.vr.application.mode"\)#\1vr_only"\2#' "$M"
else
    python3 - "$M" <<'PY'
import sys,re
p=sys.argv[1]; s=open(p,encoding='utf-8').read()
m=re.search(r'<application\b[^>]*?(/?)>', s)
if m.group(1)=='/':   # <application .../> : on l'ouvre
    s=s[:m.start()]+s[m.start():m.end()-2]+'>\n        <meta-data android:name="com.samsung.android.vr.application.mode" android:value="vr_only"/>\n    </application>'+s[m.end():]
else:
    s=s[:m.end()]+'\n        <meta-data android:name="com.samsung.android.vr.application.mode" android:value="vr_only"/>'+s[m.end():]
open(p,'w',encoding='utf-8').write(s)
PY
fi
grep -n 'com.samsung.android.vr.application.mode' "$M"

echo "== Recompilation et signature"
"$JAVA_HOME/bin/java" -jar "$APKTOOL" b -o "$W/unsigned.apk" "$W/dec" >/dev/null
sign() {  # $1 = entrée, $2 = sortie
    "$BT/zipalign" -f -p 4 "$1" "$2.tmp"
    "$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey \
        --out "$2" "$2.tmp"
    rm -f "$2.tmp"
}
sign "$W/unsigned.apk" "$W/signed/base.apk"
for s in "$W"/orig/split_*.apk; do
    [ -e "$s" ] || continue
    sign "$s" "$W/signed/$(basename "$s")"
done
ls -la "$W/signed"

if [ $INSTALL = 1 ]; then
    echo "== Remplacement de l'application (données perdues)"
    $ADB uninstall "$PKG"
    if $ADB install-multiple -r --no-incremental "$W"/signed/*.apk; then
        echo "OK : $PKG est maintenant une application VR Samsung."
    else
        echo "ÉCHEC de l'installation (Play Protect ?) : réinstallation de l'application d'origine." >&2
        $ADB install-multiple -r --no-incremental "$W"/orig/*.apk || true
        echo "L'APK modifié reste disponible : $W/signed/ (à installer depuis le téléphone, « Installer quand même »)." >&2
        exit 1
    fi
else
    echo "APK prêt (non installé). Relancer avec --install pour remplacer l'application."
fi
