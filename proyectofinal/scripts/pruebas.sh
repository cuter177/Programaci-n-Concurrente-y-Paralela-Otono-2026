#!/usr/bin/env bash
# Compila y ejecuta las cuatro baterías de pruebas.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROYECTO="$(dirname "$SCRIPT_DIR")"
OUT="$PROYECTO/servidor/out"

"$SCRIPT_DIR/compilar.sh"

for prueba in PruebaModelo PruebaClinica PruebaConsultas PruebaServidor; do
    echo "--- $prueba ---"
    java -cp "$OUT" "$prueba"
done

echo "Todas las pruebas ejecutadas correctamente."
