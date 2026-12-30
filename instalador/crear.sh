#!/usr/bin/env bash
# Crea el instalador del sistema en el que se ejecuta, con su propio Java. Antes: mvn package
# Uso: instalador/crear.sh VERSION   (por ejemplo, 1.0.0). El resultado queda en instalador/salida.
set -euo pipefail
cd "$(dirname "$0")"
version=${1:?Falta la versión}
java="${JAVA_HOME:?Falta JAVA_HOME}/bin"
[[ "$("$java/jlink" --version 2>/dev/null)" == 25* ]] || { echo "Hace falta Java 25 en JAVA_HOME" >&2; exit 1; }
destino=../aplicacion/target
rm -rf taller salida
mkdir -p taller/app salida
cp "$destino/cuadro-de-mando.jar" ../LICENSE ../NOTICE taller/app/
cp -r "$destino/lib" ../licencias taller/app/

# El Java incluido lleva el programa «java», que hace falta para el proceso del código, y no solo sus bibliotecas.
"$java/jlink" --add-modules java.se,jdk.charsets,jdk.crypto.ec,jdk.localedata,jdk.naming.dns,jdk.net,jdk.security.auth,jdk.unsupported,jdk.zipfs \
  --strip-debug --no-header-files --no-man-pages --output taller/java

opciones=(--name CuadroDeMando --app-version "$version" --vendor "Cuadro de mando" --description "Cuadro de mando integral"
  --input taller/app --main-jar cuadro-de-mando.jar --runtime-image taller/java --dest salida
  --java-options -Dcuadro.escritorio=true --java-options --enable-native-access=ALL-UNNAMED --java-options -Dfile.encoding=UTF-8)
case "$(uname -s)" in
  Linux) opciones+=(--icon icono.png); instalador=(--type deb --linux-shortcut --linux-menu-group Office) ;;
  Darwin) opciones+=(--icon icono.icns); instalador=(--type dmg) ;;
  *) opciones+=(--icon icono.ico); instalador=(--type msi --win-per-user-install --win-menu --win-shortcut --win-dir-chooser
    --win-upgrade-uuid 6d0c7b0e-5f0b-4e6e-9d53-0f6a7a3f2c11) ;;
esac
"$java/jpackage" "${opciones[@]}" "${instalador[@]}"
# Además, la carpeta lista para usar sin instalar nada.
"$java/jpackage" "${opciones[@]}" --type app-image
rm -rf taller
ls -l salida
