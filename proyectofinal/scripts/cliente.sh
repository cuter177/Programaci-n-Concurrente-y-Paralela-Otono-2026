#!/usr/bin/env bash
# Compila y abre el cliente con interfaz de menú.
# Sin argumentos lee IP y puerto de .servidor.conf (escrito por servidor.sh).
# Uso: cliente.sh [host] [puerto]   -> los argumentos sobrescriben el archivo.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROYECTO="$(dirname "$SCRIPT_DIR")"
CONFIG="$SCRIPT_DIR/.servidor.conf"

HOST="127.0.0.1"
PUERTO="5000"
ORIGEN="valores por defecto"

if [ -f "$CONFIG" ]; then
    # shellcheck source=/dev/null
    . "$CONFIG"
    HOST="${IP:-$HOST}"
    PUERTO="${PUERTO:-5000}"
    ORIGEN="config"
fi

if [ "$#" -ge 1 ]; then
    HOST="$1"
    ORIGEN="argumentos"
fi
if [ "$#" -ge 2 ]; then
    PUERTO="$2"
    ORIGEN="argumentos"
fi

"$SCRIPT_DIR/compilar.sh"

echo "Conectando con $HOST:$PUERTO (origen: $ORIGEN) ..."
exec java -cp "$PROYECTO/servidor/out" ClienteConsola "$HOST" "$PUERTO"
