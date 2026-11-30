#!/usr/bin/env bash
# Compila y levanta el servidor TCP en TODAS las interfaces.
# Detecta la IP activa y la guarda en .servidor.conf para que cliente.sh la lea.
# Uso: servidor.sh [puerto] [archivo] [dd/MM/aaaa]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROYECTO="$(dirname "$SCRIPT_DIR")"
SERVIDOR="$PROYECTO/servidor"
CONFIG="$SCRIPT_DIR/.servidor.conf"

# IP de la interfaz por la que sale el tráfico. 'ip route get' solo consulta
# la tabla de rutas: no envía ningún paquete a 8.8.8.8.
ip_activa() {
    local ip=""
    if command -v ip >/dev/null 2>&1; then
        # La línea es: "8.8.8.8 via GW dev IF src IP uid U"; queremos el campo tras 'src'.
        ip="$(ip -4 -o route get 8.8.8.8 2>/dev/null \
              | awk '{for (i = 1; i < NF; i++) if ($i == "src") {print $(i + 1); exit}}')"
    fi
    if [[ ! "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] \
       && command -v hostname >/dev/null 2>&1; then
        ip="$(hostname -I 2>/dev/null | awk '{print $1}')"
    fi
    if [[ ! "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] \
       || [[ "$ip" == 127.* || "$ip" == 169.254.* || "$ip" == 0.0.0.0 ]]; then
        ip="127.0.0.1"
    fi
    printf '%s' "$ip"
}

"$SCRIPT_DIR/compilar.sh"

PUERTO="${1:-5000}"
ARCHIVO="${2:-$SERVIDOR/pacientes.txt}"
FECHA="${3:-$(date +%d/%m/%Y)}"
IP="$(ip_activa)"

if [ "$IP" = "127.0.0.1" ]; then
    echo "Aviso: no se detectó IP de red; se usará solo localhost." >&2
fi

# Escritura atómica: el cliente nunca lee un archivo a medio escribir.
TEMP="$(mktemp "$SCRIPT_DIR/.servidor.conf.XXXXXX")"
{
    echo "IP=$IP"
    echo "PUERTO=$PUERTO"
    echo "FECHA=$FECHA"
} > "$TEMP"
mv "$TEMP" "$CONFIG"

echo "IP detectada: $IP (el servidor escucha en todas las interfaces)"
echo "Levantando servidor: puerto=$PUERTO archivo=$ARCHIVO fecha=$FECHA"
exec java -cp "$SERVIDOR/out" ServidorTCP "$PUERTO" "$ARCHIVO" "$FECHA"
