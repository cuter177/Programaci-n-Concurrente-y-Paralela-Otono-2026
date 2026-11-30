# Proyecto final — Clínica de vacunas distribuida (TCP en Java)

Servidor Java con la clínica de vacunas en memoria y persistencia en `pacientes.txt`.
Clientes en otras computadoras envían peticiones por TCP para ejecutar las operaciones
de la práctica 4. El diseño aplica las correcciones de concurrencia vistas en prácticas
anteriores: cerrojo por paciente, búsqueda por referencia y consultas subdivididas.

## Estado del proyecto

- [x] **Fase 1 — Modelo Java:** `Vacuna`, `Utilidades`, `Paciente` y pruebas.
- [x] **Fase 2 — Clínica y persistencia:** `Clinica`, `Repositorio` y las 14 operaciones.

- [x] **Fase 3 — Subdivisión concurrente de consultas:** 5 trozos por consulta con `ExecutorService`.

- [x] **Fase 4 — Servidor, protocolo y clientes TCP:** `Protocolo`, `ServidorTCP`, `ConexionTCP`, `ClienteTCP` y `ClienteConsola` (menú de texto).
- [x] **Fase 5 — Pruebas multi-cliente:** `PruebaServidor` (20 altas y 20 vacunas concurrentes por red, conexión reutilizable y escape del protocolo).
- [x] **Fase 6 — Documentación final:** este README.

## Estudio del código

Para entender el diseño concurrente (hilos por conexión, cerrojos, atómicos, pool
de consultas) y cómo se conectan cliente y servidor, consulta
[GUIA_DE_ESTUDIO.md](GUIA_DE_ESTUDIO.md). Este README se centra en cómo usar el
proyecto; la guía explica por qué está hecho así y trae preguntas y ejercicios.

## Estructura del proyecto

```
proyectofinal/
├── README.md
├── scripts/              # compilar.sh, pruebas.sh, servidor.sh, cliente.sh, todo.sh
│                         # y .servidor.conf (generado, ignorado por Git)
└── servidor/
    ├── src/              # código fuente
    │   └── pruebas/      # PruebaModelo, PruebaClinica, PruebaConsultas, PruebaServidor
    ├── out/              # .class generados (ignorado por Git)
    └── pacientes.txt     # persistencia
```

Todas las clases están en el paquete por defecto, así que los `.class` van directamente
en `out/` y se ejecutan con `java -cp out NombreClase`.

## Cómo compilar y probar (con scripts)

Desde cualquier directorio, los scripts calculan sus propias rutas:

```bash
./scripts/compilar.sh     # solo compila todo en servidor/out
./scripts/pruebas.sh      # compila y corre las 4 pruebas
./scripts/todo.sh         # atajo: compila y corre todas las pruebas
```

Salida esperada de `./scripts/todo.sh`:
```
--- PruebaModelo ---
Todas las pruebas del modelo pasaron.
--- PruebaClinica ---
Todas las pruebas de la clínica pasaron.
--- PruebaConsultas ---
Todas las pruebas de consultas divididas pasaron.
--- PruebaServidor ---
Servidor escuchando en el puerto ...
Todas las pruebas del servidor TCP pasaron.
Todas las pruebas ejecutadas correctamente.
```

Si prefieres hacerlo a mano:

```bash
cd servidor
javac -d out $(find src -name '*.java')
java -cp out PruebaModelo
java -cp out PruebaClinica
java -cp out PruebaConsultas
java -cp out PruebaServidor
```

Las pruebas cubren: validación de fechas (incluye bisiestos con `ResolverStyle.STRICT`),
nombres, normalización de vacunas, copias defensivas, las 14 operaciones, persistencia
(reabrir el archivo), 80 altas concurrentes, 200 vacunas en el mismo paciente y 40
pacientes distintos vacunados a la vez. `PruebaConsultas` verifica que dividir una consulta
en 5 hilos dé exactamente el mismo resultado que hacerla en uno solo, incluso con 20 hilos
pidiendo la misma consulta simultáneamente. `PruebaServidor` añade las órdenes por red,
el escape de `|` y de saltos de línea, una conexión con varias órdenes seguidas y 20
clientes concurrentes.

## Cómo divide las consultas la fase 3

`Clinica.enCincoPartes()` toma una instantánea de la lista, la parte en 5 rangos y lanza
una tarea por rango en un `ExecutorService` de 5 hilos (`COBEGIN`). Cada tarea lee solo su
trozo y escribe en su propio resultado local, así que son independientes por Bernstein.
Después se juntan los 5 resultados (`COEND`) y se ordena una sola vez. Aplica a:
búsquedas por nombre/fecha, nombres alfabéticos, listado paginado, rango de edades,
próximos 7 días, los dos conteos, vacunados del mes y el listado de vacunas
disponibles. La búsqueda por id no se divide (ya es `O(log n)`).

## Fase 4: protocolo TCP

Petición y respuesta son **una línea cada una**, terminada en `\n`:

```
ORDEN|arg1|arg2...   ->   OK|campo1|campo2...   o   ERR|mensaje
```

- `|` separa campos y las fechas van en `dd/MM/aaaa`.
- Una vacuna son dos campos: `nombre|dd/MM/aaaa`.
- Booleanos: `OK|1` / `OK|0`. `ERR` queda para argumentos inválidos u órdenes desconocidas.
- Listas: `OK|<n>|elem1|elem2|...` (el contador va primero).
- Los textos que contienen `|` o saltos de línea se escapan en `Protocolo.codificar`
  (`\|`, `\n`, `\\`). `Protocolo.separar` los descodifica. Servidor y cliente usan
  **los mismos métodos**, así que el formato vive en un solo archivo.

| Orden | Argumentos | Respuesta |
|---|---|---|
| `ALTA` | `nombre`, `nacimiento` | `OK\|id` |
| `BAJA` | `id` | `OK\|0/1` |
| `NOMBRE` | `id`, `nuevoNombre` | `OK\|0/1` |
| `NACIMIENTO` | `id`, `nuevaFecha` | `OK\|0/1` |
| `VACUNA_RECIBIDA` | `id`, `nombreVacuna`, `fecha` | `OK\|0/1` (fecha entre nacimiento y hoy; si no, `ERR`) |
| `VACUNA_PROXIMA` | `id`, `nombreVacuna`, `fecha` | `OK\|0/1` (la fecha no puede ser anterior a la actual; si lo es, `ERR`) |
| `ELIMINAR_VACUNA` | `nombrePaciente`, `nombreVacuna` | `OK\|0/1` |
| `MODIFICAR_VACUNA` | `nombrePaciente`, `vieja`, `nueva`, `fecha` | `OK\|0/1` (misma regla de fecha) |
| `INFO` | `id` | `OK\|ficha` o `OK\|0` (ficha en varias líneas, con los saltos escapados) |
| `FECHA_NACIMIENTO` | `id` | `OK\|dd/MM/aaaa` o `OK\|0` si no existe |
| `CANT_RECIBIDAS` / `CANT_PROXIMAS` | `id` | `OK\|n` (`-1` si no existe) |
| `NOMBRES` | — | `OK\|n\|nom1\|...` |
| `MOSTRAR` | `pagina` | `OK\|n\|línea1\|...` |
| `RANGO_EDAD` | `min`, `max` | `OK\|n\|línea1\|...` |
| `PROXIMAS_7` | `nombreVacuna` | `OK\|n\|nom1\|...` |
| `CONTAR_APLICADAS` | — | `OK\|n` |
| `CONTAR_MES` | `nombreVacuna` | `OK\|n` |
| `VACUNADOS_MES` | — | `OK\|n\|texto1\|...` |
| `VACUNAS` | — | `OK\|n\|nom1\|...` (nombres distintos de vacunas recibidas y próximas) |
| `INDICE_ID` / `INDICE_NOMBRE` / `INDICE_NACIMIENTO` | `id` / `nombre` / `fecha` | `OK\|índice` |
| `ID_EN_INDICE` | `índice` | `OK\|id` |
| `TOTAL` | — | `OK\|n` |
| `FECHA` / `SET_FECHA` | — / `fecha` | `OK\|dd/MM/aaaa` / `OK\|1` |
| `SALIR` | — | `OK\|adios` (cierra esa conexión) |

## Cómo arrancar servidor y cliente

Servidor, en la máquina que tiene el archivo:

```bash
./scripts/servidor.sh                         # puerto 5000, servidor/pacientes.txt, hoy
./scripts/servidor.sh 5000 /tmp/prueba.txt 13/10/2026
```

El script compila primero y acepta tres argumentos opcionales: puerto (5000), archivo
(`servidor/pacientes.txt`) y fecha inicial (la de hoy). El socket escucha en todas las
interfaces, así que los clientes de otras máquinas solo necesitan alcanzar la IP del
servidor. Equivalente manual: `cd servidor && java -cp out ServidorTCP 5000 pacientes.txt 13/10/2026`.

### IP dinámica y sincronización con el cliente

La IP de una máquina normalmente la asigna el DHCP y cambia al cambiar de red;
además puede tener varias a la vez (WiFi, Ethernet, Docker, VPN). `servidor.sh`
elige la IP de la interfaz por la que sale el tráfico (campo `src` de
`ip -4 -o route get 8.8.8.8`, con fallback a `hostname -I`), la imprime y la guarda en
`scripts/.servidor.conf` junto con el puerto y la fecha. Ese archivo está
ignorado por Git y se escribe de forma atómica en cada arranque.

El servidor **no se enlaza a esa IP concreta**: sigue escuchando en `0.0.0.0`
(todas las interfaces), así que un cambio de red no rompe el socket. Si cambias
de red con el servidor ya arrancado, vuelve a ejecutar `servidor.sh` para
refrescar el archivo.

- En la misma máquina: `./scripts/servidor.sh` y `./scripts/cliente.sh` (este
  último sin argumentos lee la IP y el puerto del archivo).
- Desde otra máquina el archivo es local al servidor, así que hay que pasar la
  IP a mano: `./scripts/cliente.sh <IP> 5000` (los argumentos siempre ganan).
  Comprueba antes `ping <IP>` y abre el puerto en el firewall.

### Conectarse desde otra computadora

1. Descubre la IP del servidor: `hostname -I` o `ip addr` en Linux, `ipconfig` en Windows.
2. Abre el puerto en el firewall: `sudo ufw allow 5000/tcp` en Linux, o una regla de
   entrada en Windows Defender.
3. Copia la carpeta `out` a la otra máquina (el cliente no necesita `pacientes.txt`).
   También puedes compilar allí el `src` con `./scripts/compilar.sh`.
4. Comprueba la red con `ping <IP>` y `nc -vz <IP> 5000`.
5. Ejecuta el cliente con la IP real:

```bash
./scripts/cliente.sh 192.168.1.24 5000            # menú de puro texto
java -cp out ClienteTCP 192.168.1.24 5000 ALTA Ana 01/01/2015
```

Desde internet haría falta redirección de puerto o una VPN; como el protocolo no tiene
autenticación, mejor quedarse en la red local.

### Cliente por comandos

```bash
cd servidor
java -cp out ClienteTCP 127.0.0.1 5000 ALTA Ana 01/01/2015
java -cp out ClienteTCP 127.0.0.1 5000 MOSTRAR 0
java -cp out ClienteTCP 127.0.0.1 5000     # escribe órdenes a mano
```

Para el menú interactivo no hace falta `cd`: `./scripts/cliente.sh [host] [puerto]`.

El cliente une los argumentos con `|`: `ALTA Ana 01/01/2015` se envía como
`ALTA|Ana|01/01/2015`.

La orden `INFO` (menú `Pacientes > 5`) devuelve una ficha legible construida con
los atributos del paciente: id, nombre, nacimiento, edad calculada con la fecha
actual del servidor y el detalle numerado de vacunas recibidas y próximas con sus
fechas. Los listados paginados y los rangos de edad siguen usando la línea
compacta de `Paciente.toString()`.

Los campos que piden un id muestran el rango vigente, por ejemplo
`Id del paciente (1-23):`. El límite se obtiene con `TOTAL` e `ID_EN_INDICE`
(útil porque las bajas dejan huecos en la numeración). Después de cada operación
el programa vuelve al mismo menú en el que estaba; solo `0) Volver` regresa al
menú principal.

### Menú de texto

`ClienteConsola` muestra menús numerados con cabecera estilo terminal (nombre del
sistema, clínica, servidor y fecha), una descripción para cada opción y mensajes que
explican qué hacer cuando una consulta no devuelve datos. Tiene cinco módulos
(Pacientes, Vacunas, Consultas, Búsquedas y Servidor), pide cada campo por separado,
valida fechas y números antes de enviar y mantiene **una sola conexión** durante toda
la sesión. El usuario no necesita conocer el protocolo. `ConexionTCP` es la clase
compartida por ambos clientes.

Al agendar una vacuna próxima, la fecha debe ser igual o posterior a la del
servidor: el menú la valida antes de enviarla y la clínica la rechaza de nuevo
por red si llega una fecha pasada por otra vía. Para las vacunas recibidas, la
fecha debe estar entre el nacimiento del paciente y la fecha actual (ambos
límites incluidos): el menú consulta `FECHA_NACIMIENTO` para validarlo antes de
enviar y la clínica aplica la misma regla al registrar y al modificar.

Siempre que se pide el nombre de una vacuna (registrar, eliminar, modificar o
consultar), el cliente muestra primero las **vacunas disponibles** en la clínica
(orden `VACUNAS`) y deja elegir por número; `0` permite escribir el nombre a mano,
por si se va a registrar una vacuna nueva. Si todavía no hay vacunas, lo dice y
sugiere registrar una. El listado paginado muestra "página N de M" y permite volver,
y el rango de edades avisa si el mínimo es mayor que el máximo.

## Fase 5: pruebas multi-cliente

`PruebaServidor` levanta el servidor dentro del mismo proceso y lanza 20 clientes que
hacen `ALTA` simultáneamente (comprueba 20 ids únicos), otros 20 que agregan vacunas al
mismo paciente (comprueba que no se pierde ninguna) y finalmente reabre el archivo para
verificar la persistencia. También cubre el escape de `|` y de saltos de línea y las
respuestas `ERR`.

## Resumen de concurrencia

- `ReentrantReadWriteLock` protege **solo la estructura** (altas y bajas).
- Cada `Paciente` tiene sus propios métodos `synchronized`: dos clientes que trabajan
  con pacientes distintos no se bloquean.
- `siguienteId` es `AtomicInteger` y `fechaActual` es `AtomicReference`: contadores y
  estado compartidos sin depender del cerrojo.
- Las consultas se dividen en 5 trozos con un `ExecutorService` de hilos daemon.
- Un hilo daemon por cliente atiende la conexión; un cliente colgado no impide apagar
  el servidor, y `cerrar()` libera el pool al apagarse.
- `Repositorio.guardar()` escribe en un archivo temporal y renombra con `ATOMIC_MOVE`.
