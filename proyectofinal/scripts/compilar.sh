#!/usr/bin/env bash
# Compila todo el código fuente (incluidas las pruebas) en servidor/out.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROYECTO="$(dirname "$SCRIPT_DIR")"
FUENTES="$PROYECTO/servidor/src"
SALIDA="$PROYECTO/servidor/out"

mkdir -p "$SALIDA"
mapfile -d '' ARCHIVOS < <(find "$FUENTES" -type f -name '*.java' -print0)
if [ ${#ARCHIVOS[@]} -eq 0 ]; then
    echo "No hay archivos .java en $FUENTES" >&2
    exit 1
fi

javac -d "$SALIDA" "${ARCHIVOS[@]}"
echo "Compilacion correcta: ${#ARCHIVOS[@]} archivos -> $SALIDA"
