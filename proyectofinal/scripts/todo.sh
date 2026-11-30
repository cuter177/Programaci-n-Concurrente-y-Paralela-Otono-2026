#!/usr/bin/env bash
# Compila y corre todas las pruebas en un solo paso.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

"$SCRIPT_DIR/pruebas.sh"
echo "Todo listo."
