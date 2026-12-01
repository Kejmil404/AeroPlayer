#!/bin/bash
# AeroPlayer - budowanie JAR/JAD (JDK 8 + Sun WTK 2.5.2)
set -e
cd "$(dirname "$0")"

JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-8-openjdk-amd64}
WTK=${WTK:-$HOME/wtk252}
LIB=$WTK/lib
CP=$LIB/cldcapi11.jar:$LIB/midpapi20.jar:$LIB/jsr75.jar:$LIB/mmapi.jar
# korektor (JSR-234); w telefonie bez AMMS klasa AmmsEq po prostu sie nie zaladuje
SKIP=""
if [ -f "$LIB/jsr234.jar" ]; then
    CP=$CP:$LIB/jsr234.jar
else
    echo "Uwaga: brak $LIB/jsr234.jar - buduje bez korektora" >&2
    SKIP="$SKIP AmmsEq.java"
fi
# czujniki (JSR-256) - opcjonalne, do wykrywania odlaczenia sluchawek; jar z Sony Ericsson SDK
JSR256=${JSR256_JAR:-$(ls "$LIB"/jsr256*.jar 2>/dev/null | head -1)}
if [ -n "$JSR256" ] && [ -f "$JSR256" ]; then
    CP=$CP:$JSR256
else
    echo "Uwaga: brak jsr256.jar (ustaw JSR256_JAR=...) - buduje bez czujnikow" >&2
    SKIP="$SKIP SensorProbe.java"
fi
SRC=""
for f in src/*.java; do
    case " $SKIP " in *" $(basename "$f") "*) ;; *) SRC="$SRC $f" ;; esac
done

NAME=AeroPlayer
VERSION=1.5.1

rm -rf build
mkdir -p build/classes build/preverified dist

echo "[1/4] Kompilacja..."
"$JAVA_HOME/bin/javac" -nowarn -source 1.3 -target 1.3 -encoding UTF-8 \
    -bootclasspath "$CP" -d build/classes $SRC

echo "[2/4] Preweryfikacja..."
"$WTK/bin/preverify" -classpath "$CP" -d build/preverified build/classes

cp res/icon.png build/preverified/

cat > build/MANIFEST.MF <<EOF
MIDlet-1: $NAME,/icon.png,AeroPlayer
MIDlet-Name: $NAME
MIDlet-Vendor: Kamil
MIDlet-Version: $VERSION
MIDlet-Icon: /icon.png
MIDlet-Description: Odtwarzacz muzyki z okladkami i statystykami
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MIDlet-Permissions-Opt: javax.microedition.io.Connector.file.read, javax.microedition.io.Connector.file.write
EOF

echo "[3/4] Pakowanie JAR..."
(cd build/preverified && "$JAVA_HOME/bin/jar" cfm ../../dist/$NAME.jar ../MANIFEST.MF .)

echo "[4/4] JAD..."
SIZE=$(stat -c%s dist/$NAME.jar)
{
    cat build/MANIFEST.MF
    echo "MIDlet-Jar-URL: $NAME.jar"
    echo "MIDlet-Jar-Size: $SIZE"
} > dist/$NAME.jad

echo "Gotowe: dist/$NAME.jar ($SIZE B), dist/$NAME.jad"
