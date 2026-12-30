#!/usr/bin/env bash
# Abre la aplicación creada por crear.sh y comprueba que responde y que el código en proceso aparte funciona.
set -euo pipefail
cd "$(dirname "$0")/salida"
case "$(uname -s)" in
  Linux) programa=CuadroDeMando/bin/CuadroDeMando ;;
  Darwin) programa=CuadroDeMando.app/Contents/MacOS/CuadroDeMando ;;
  *) programa=CuadroDeMando/CuadroDeMando.exe ;;
esac
export CUADRO_PUERTO=8397
CUADRO_DATOS=$(mktemp -d)
export CUADRO_DATOS
"./$programa" &
trap 'kill %1 2>/dev/null || true' EXIT
api=http://127.0.0.1:$CUADRO_PUERTO/api
for _ in $(seq 60); do curl -sf "$api/estado" >/dev/null && break; sleep 1; done
galletas=$CUADRO_DATOS/galletas
enviar() { curl -sS --fail-with-body -b "$galletas" -c "$galletas" -H 'X-Cuadro: 1' -d "$2" "$api/$1"; }
enviar configurar '{"cuenta": "prueba", "nombre": "Prueba", "clave": "solo para probar", "ejemplo": true}'
for lenguaje in GROOVY PYTHON; do
  respuesta=$(enviar programas/probar "{\"lenguaje\": \"$lenguaje\", \"texto\": \"resultado = 6 * 7\", \"variables\": {}}") || true
  [[ "$respuesta" == *'"valor":42'* ]] || { echo "$lenguaje: $respuesta"; ls -R CuadroDeMando* | grep -w java; exit 1; }
done
enviar copias/hacer '{}'
echo " Funciona"
