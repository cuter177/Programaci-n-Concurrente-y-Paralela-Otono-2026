# Guía de estudio — Clínica de vacunas concurrente

Material de apoyo para el proyecto final de **Programación Concurrente y Paralela**.
El [README](README.md) es el manual de uso (cómo compilar, cómo arrancar, protocolo);
esta guía explica **por qué está hecho así** y **qué hilos hacen qué**.

> El objetivo del curso no es redes. TCP aparece aquí solo como el canal por el que
> los hilos del cliente y del servidor se intercambian líneas de texto.

---

## 0. Cómo usar esta guía

Lectura recomendada, en este orden:

| Paso | Archivo | Pregunta que responde |
|---|---|---|
| 1 | `servidor/src/Utilidades.java`, `Vacuna.java` | ¿Qué datos se validan y por qué `Vacuna` es inmutable? |
| 2 | `servidor/src/Paciente.java` | ¿Dónde está la sincronización fina? |
| 3 | `servidor/src/Clinica.java` | ¿Dónde están el cerrojo, los atómicos y el pool? |
| 4 | `servidor/src/Repositorio.java` | ¿Cómo se escribe sin romper el archivo ni bloquear? |
| 5 | `servidor/src/ServidorTCP.java`, `Protocolo.java`, `ConexionTCP.java` | ¿Cómo se convierte una línea en una llamada al modelo? |
| 6 | `servidor/src/ClienteConsola.java`, `ClienteTCP.java` | ¿Cómo se usa todo eso desde la interfaz? |
| 7 | `servidor/src/pruebas/Prueba*.java` | ¿Cómo se demuestra que la concurrencia funciona? |

Después lee las secciones 5 (mecanismos), 7 (preguntas) y 8 (ejercicios), que son
el material de repaso.

---

## 1. Mapa del código

```
                      PROYECTO (Java, paquete por defecto)
   ┌────────────────────────────────────────────────────────────────────┐
   │ INTERFAZ / CLIENTE                                                 │
   │   ClienteConsola.java   menú de texto, una sola conexión           │
   │   ClienteTCP.java       una orden por proceso o modo interactivo   │
   │   ConexionTCP.java      Socket + PrintWriter + BufferedReader      │
   ├────────────────────────────────────────────────────────────────────┤
   │ PROTOCOLO                                                          │
   │   Protocolo.java        separar/codificar, ok/err/lista            │
   ├────────────────────────────────────────────────────────────────────┤
   │ SERVIDOR                                                           │
   │   ServidorTCP.java      ServerSocket, hilo por cliente, despachar  │
   ├────────────────────────────────────────────────────────────────────┤
   │ MODELO                                                             │
   │   Clinica.java          RWLock, atómicos, pool de 5 hilos          │
   │   Paciente.java         synchronized por objeto                    │
   │   Vacuna.java           inmutable                                   │
   │   Repositorio.java      escritura atómica en pacientes.txt          │
   │   Utilidades.java       fechas, nombres, comparación                │
   ├────────────────────────────────────────────────────────────────────┤
   │ PRUEBAS (src/pruebas)                                              │
   │   PruebaModelo / PruebaClinica / PruebaConsultas / PruebaServidor    │
   └────────────────────────────────────────────────────────────────────┘
```

| Archivo | Responsabilidad | Mecanismo concurrente que contiene |
|---|---|---|
| `Vacuna.java` | Nombre + fecha, sin mutadores | Inmutabilidad |
| `Utilidades.java` | Fechas estrictas, normalización, `mismoNombre` | Ninguno (funciones puras) |
| `Paciente.java` | Ficha y listas de vacunas de una persona | `synchronized` por método |
| `Clinica.java` | Las 15 operaciones y las consultas | `ReentrantReadWriteLock`, `AtomicInteger`, `AtomicReference`, `ExecutorService` |
| `Repositorio.java` | Cargar y guardar `pacientes.txt` | `synchronized`, `ATOMIC_MOVE` |
| `Protocolo.java` | Codificación de una línea de texto | Ninguno; "canal" entre hilos |
| `ServidorTCP.java` | Aceptar conexiones y despachar órdenes | `Thread` por cliente, daemon |
| `ConexionTCP.java` | Un socket reutilizable | E/S bloqueante |
| `ClienteConsola.java` | Menú de usuario | Un hilo (el `main`) |
| `Prueba*.java` | Verificación | `CountDownLatch`, `AtomicReference`, `Thread[]` |

---

## 2. Qué hace el programa, en pocas palabras

Mantiene en memoria una **clínica de vacunas** con pacientes (id, nombre,
nacimiento) y dos listas por paciente: **vacunas recibidas** y **vacunas
próximas**. Ofrece altas, bajas, modificaciones, consultas y conteos; cada cambio
se persiste en `servidor/pacientes.txt`.

Reglas de negocio que conviene recordar porque están validadas en dos sitios
(cliente y servidor):

- El nombre no puede estar vacío ni contener `|` (es el separador del protocolo).
- Una vacuna **recibida** se fecha entre el nacimiento del paciente y la fecha
  actual del servidor (ambos límites incluidos).
- Una vacuna **próxima** se fecha en la actual o en el futuro.
- La fecha actual es la del servidor, no la del cliente; se puede cambiar con la
  orden `SET_FECHA` para probar recordatorios.

---

## 3. Cómo se conectan cliente y servidor

```
   ┌────────────────┐        una línea por orden        ┌──────────────────┐
   │ ClienteConsola │  ── "VACUNA_RECIBIDA|3|gripe|..." ──▶│  ServerSocket     │
   │  (hilo main)   │  ◀── "OK|1"  o  "ERR|mensaje"  ────│  accept()         │
   └───────┬────────┘                                    └────────┬─────────┘
           │ ConexionTCP                                          │ new Thread(...)
           │ Socket TCP + readLine()                              ▼
           │                                            ┌──────────────────┐
           │                                            │ Atendedor (daemon)│
           │                                            │ readLine()       │
           │                                            │ despachar()      │
           │                                            └────────┬─────────┘
           │                                                     ▼
           │                                            ┌──────────────────┐
           │                                            │ Clinica          │
           │                                            │  ├ Paciente      │
           │                                            │  └ Repositorio   │
           │                                            └────────┬─────────┘
           │                                                     ▼
           │                                            pacientes.txt
```

Puntos clave, vistos desde concurrencia:

1. `ServidorTCP` crea un `ServerSocket(puerto)` (escucha en **todas** las
   interfaces; la detección de IP la hacen los scripts, no Java).
2. `accept()` **bloquea** hasta que llega un cliente. Al aceptar, se crea un hilo
   `cliente-tcp` nuevo y el bucle vuelve a `accept()`. Por eso un cliente lento
   no impide atender a los demás.
3. `Atendedor.run()` hace `readLine()` en bucle: también bloquea esperando una
   línea. Esa es la razón profunda de necesitar un hilo por conexión.
4. Cada línea se convierte en una llamada a `Clinica` mediante
   `ServidorTCP.despachar()`. `Protocolo.separar()` descodifica los campos y
   `Protocolo.codificar()` prepara la respuesta.
5. La respuesta se escribe con `PrintWriter(..., true)` (autoflush) y el cliente
   la lee con `BufferedReader.readLine()`. Cliente y servidor usan **los mismos**
   métodos de `Protocolo`, así que el formato vive en un solo archivo.
6. `ConexionTCP` mantiene el socket abierto durante toda la sesión del menú:
   muchas órdenes, una sola conexión. `SALIR` cierra esa conexión, no el servidor.

> No hay productor-consumidor ni colas de mensajes: es un esquema
> petición-respuesta síncrono por conexión, con un hilo esperando en cada extremo.

---

## 4. Mapa de hilos

| Hilo | Se crea en | Nombre | ¿Daemon? | Ciclo de vida | Función |
|---|---|---|---|---|---|
| `main` del servidor | JVM al ejecutar `ServidorTCP.main` | `main` | No | Todo el proceso | `accept()` en bucle; crea atendedores |
| `cliente-tcp` (uno por conexión) | `ServidorTCP.servir()` | `cliente-tcp` | **Sí** | Desde que se acepta hasta `SALIR` o EOF | Leer líneas y despachar órdenes |
| `consulta-5` (5 hilos) | `Clinica` al construir el pool | `consulta-5` | **Sí** | Desde que se crea `Clinica` hasta `cerrar()` | Ejecutar los trozos de las consultas |
| hilos de prueba | `PruebaClinica`, `PruebaConsultas`, `PruebaServidor` | `cliente-alta-i`, etc. | No | Durante la prueba | Disparar operaciones a la vez con `CountDownLatch` |
| `main` del cliente | JVM al ejecutar `ClienteConsola` | `main` | No | Toda la sesión | Leer la consola y enviar órdenes |

**Regla práctica:** los hilos daemon no impiden que la JVM termine. Se usan para
que un cliente colgado no deje el proceso "vivo" para siempre. Como contrapartida,
el código cierra explícitamente el socket (`ServidorTCP.cerrar()`) y el pool
(`Clinica.cerrar()` → `pool.shutdown()`).

---

## 5. Los seis mecanismos de concurrencia

### 5.1 Un hilo por conexión

`ServidorTCP.java`, método `servir()`:

```java
while (true) {
    Socket cliente = socketServidor.accept();
    Thread hilo = new Thread(new Atendedor(cliente, clinica), "cliente-tcp");
    hilo.setDaemon(true);   // un cliente colgado no impide apagar el servidor
    hilo.start();
}
```

Todos los atendedores comparten **la misma instancia** de `Clinica` (el argumento
`clinica` del constructor de `Atendedor`). No hay una copia del modelo por
cliente: si la hubiera, dos clientes no verían los mismos datos.

### 5.2 `ReentrantReadWriteLock` en `Clinica`

```java
private final ReentrantReadWriteLock cerrojo = new ReentrantReadWriteLock();
private final Lock leer = cerrojo.readLock();
private final Lock escribir = cerrojo.writeLock();
```

- **Cerrojo de lectura**: muchas consultas pueden entrar a la vez.
- **Cerrojo de escritura**: altas y bajas excluyen a todo el mundo.

Ejemplo en `totalPacientes()`:

```java
leer.lock();
try {
    return pacientes.size();
} finally {
    leer.unlock();
}
```

¿Por qué no un `synchronized` gigante en toda `Clinica`? Porque entonces una
consulta de solo lectura bloquearía a las demás consultas y a los clientes que
solo leen. El cerrojo se toma **solo para proteger la estructura** (`ArrayList`
de pacientes, tamaño, índices); nunca se mantiene durante E/S.

### 5.3 `synchronized` fino por paciente

`Paciente.java` no tiene un cerrojo global: cada método que toca sus listas es
`synchronized`, es decir, usa el monitor de **ese objeto**:

```java
public synchronized void agregarVacunaRecibida(Vacuna vacuna) {
    recibidas.add(Objects.requireNonNull(vacuna));
}

public synchronized List<Vacuna> getVacunasRecibidas() {
    return new ArrayList<>(recibidas);   // copia defensiva
}
```

Consecuencias:

- Dos clientes que vacunan **al mismo paciente** se serializan en su monitor; no
  se pierde ninguna dosis.
- Dos clientes que vacunan **pacientes distintos** no se bloquean entre sí: hay
  tantos monitores como pacientes.
- Las listas se devuelven **copiadas** para que nadie pueda modificar el estado
  interno sin pasar por un método `synchronized`. Es una copia superficial, pero
  `Vacuna` es inmutable, así que es suficiente.

### 5.4 Atómicos para contadores y estado

```java
private final AtomicInteger siguienteId = new AtomicInteger(1);
private final AtomicReference<LocalDate> fechaActual = new AtomicReference<>();
```

`siguienteId.getAndIncrement()` es **una sola operación atómica**: 20 hilos que
dan de alta no pueden recibir el mismo id. Hacer `siguienteId++` dentro de un
`if` cualquiera sería una condición de carrera (leer, sumar, escribir en tres
pasos). `fechaActual` es una referencia atómica porque la leen casi todas las
consultas y la escribe `SET_FECHA`; con un `volatile` bastaría para la visibilidad,
pero `AtomicReference` hace explícita la intención y permite actualizaciones
futuras tipo `compareAndSet`.

### 5.5 `ExecutorService` + `enCincoPartes()`: COBEGIN / COEND

`Clinica.java`:

```java
private static final int NUM_PARTES = 5;
private final ExecutorService pool = Executors.newFixedThreadPool(NUM_PARTES, tarea -> {
    Thread hilo = new Thread(tarea, "consulta-" + NUM_PARTES);
    hilo.setDaemon(true);
    return hilo;
});
```

```java
private <T> List<T> enCincoPartes(List<Paciente> fuente, Parte<T> tarea) {
    int n = fuente.size();
    List<Future<T>> futuros = new ArrayList<>(NUM_PARTES);
    for (int i = 0; i < NUM_PARTES; ++i) {
        int inicio = n * i / NUM_PARTES;
        int fin = n * (i + 1) / NUM_PARTES;
        futuros.add(pool.submit(() -> tarea.ejecutar(inicio, fin)));
    }
    List<T> resultados = new ArrayList<>(NUM_PARTES);
    for (Future<T> futuro : futuros) {
        resultados.add(futuro.get());   // espera (COEND)
    }
    return resultados;
}
```

- `instantanea()` toma la `readLock`, copia la lista y suelta el cerrojo. Los
  hilos del pool recorren **rangos disjuntos** de esa copia.
- Cada tarea escribe solo en su lista local. Como no hay escritura compartida ni
  dependencia entre trozos, se cumplen las **condiciones de Bernstein**: son
  independientes y se pueden ejecutar en paralelo.
- `submit()` es el **COBEGIN**; el bucle de `future.get()` es el **COEND**. Los
  resultados vuelven en orden de trozo y se juntan una sola vez.
- Se aplica a: nombres alfabéticos, paginación, rango de edades, próximos 7 días,
  conteos, vacunados del mes, búsquedas por nombre/fecha y lista de vacunas
  disponibles.
- La búsqueda por id **no** se divide: la lista está ordenada por id y la
  búsqueda binaria es `O(log n)`; repartirla no compensaría el coste de crear
  tareas.
- ¿Por qué 5? Es el número de la práctica y un valor razonable de granularidad:
  suficiente paralelismo sin pagar demasiado overhead. Es una constante; el
  ejercicio 1 propone cambiarla y medir.

### 5.6 Persistencia sin bloquear: snapshot + `ATOMIC_MOVE`

`Clinica.guardar()`:

```java
private synchronized void guardar() {
    List<String> lineas;
    leer.lock();
    try {
        lineas = new ArrayList<>(pacientes.size());
        for (Paciente p : pacientes) {
            lineas.add(p.lineaArchivo());   // synchronized dentro de Paciente
        }
    } finally {
        leer.unlock();
    }
    try {
        repositorio.guardar(lineas);        // E/S FUERA del cerrojo
    } catch (IOException e) {
        throw new UncheckedIOException("No se pudo guardar pacientes.txt", e);
    }
}
```

`Repositorio.guardar()`:

```java
public synchronized void guardar(List<String> lineas) throws IOException {
    Path temporal = ruta.resolveSibling(ruta.getFileName() + ".tmp");
    Files.write(temporal, lineas, StandardCharsets.UTF_8);
    Files.move(temporal, ruta, StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE);
}
```

Tres detalles:

1. La **instantánea** se toma bajo `readLock`, pero el archivo se escribe después
   de soltarlo: escribir en disco es lento y no debe bloquear las consultas.
2. `guardar()` es `synchronized` para que dos altas concurrentes no escriban al
   mismo tiempo ni en orden equivocado (la versión más reciente debe ganar).
3. Se escribe un `.tmp` y se renombra con `ATOMIC_MOVE`: si el proceso muere a
   mitad, el archivo original sigue íntegro.

---

## 6. ¿Qué corre realmente en paralelo?

| Escenario | Qué pasa |
|---|---|
| 20 altas concurrentes por TCP | 20 atendedores en paralelo; `getAndIncrement()` da ids únicos; el `writeLock` serializa la inserción en la lista |
| 20 vacunas al **mismo** paciente | Los 20 atendedores se serializan en el monitor de ese `Paciente`; se contabilizan las 20 dosis |
| 20 vacunas a **pacientes distintos** | No hay contención: 20 monitores distintos, trabajo paralelo real |
| Una consulta grande | 5 hilos del pool recorren 5 trozos distintos; se juntan al final |
| 5 consultas simultáneas | Cada una lanza 5 tareas al mismo pool de 5 hilos; se interleavan, pero cada tarea tiene su resultado local |
| Guardar el archivo | Un solo `guardar()` a la vez; las consultas siguen corriendo porque la E/S está fuera del cerrojo |
| Cliente colgado | Su hilo `cliente-tcp` sigue bloqueado en `readLine()`, pero es daemon y no impide apagar |
| Cambio de fecha (`SET_FECHA`) | `AtomicReference` publica el nuevo valor; las consultas en curso pueden ver la fecha vieja o la nueva, nunca un valor a medias |

**Concurrencia vs paralelismo:** aquí hay concurrencia (varios hilos progresando
en solapamiento). El paralelismo *real* depende de cuántos núcleos tenga la máquina
y de que los cerrojos no fuercen serialización. El diseño busca **que el trabajo
independiente pueda ejecutarse en paralelo**, no garantizar que lo haga siempre.

---

## 7. Banco de preguntas y respuestas

**1. ¿Qué hace el programa en una frase?**
Mantiene una clínica de vacunas en memoria y por TCP, con consultas divididas en
5 hilos y persistencia atómica en un archivo.

**2. ¿Cliente y servidor comparten memoria?**
No. Solo intercambian líneas de texto por un socket. El modelo vive únicamente en
el proceso del servidor.

**3. ¿Cómo llega una orden al modelo?**
`ClienteConsola` → `ConexionTCP.enviar()` → socket → `Atendedor.readLine()` →
`ServidorTCP.despachar()` → método de `Clinica` → método `synchronized` de
`Paciente`.

**4. ¿Por qué hace falta un hilo por cliente?**
Porque `accept()` y `readLine()` son bloqueantes. Con un solo hilo, el primer
cliente que se quedara callado bloquearía a todos los demás.

**5. ¿Por qué los hilos son daemon?**
Para que una conexión colgada o un pool olvidado no impidan que la JVM termine.
Se complementa cerrando el socket y llamando a `pool.shutdown()` al apagar.

**6. ¿Por qué `ReentrantReadWriteLock` y no `synchronized` en `Clinica`?**
Porque muchas operaciones son de solo lectura y pueden ejecutarse a la vez; la
exclusión solo hace falta para altas y bajas.

**7. ¿Qué protege exactamente el cerrojo?**
La estructura: el `ArrayList` de pacientes, su tamaño y los índices. No protege
las listas de vacunas de cada paciente; esas las protege su propio monitor.

**8. ¿Qué ocurre si dos clientes vacunan al mismo paciente?**
Se serializan en el monitor de ese paciente. Por eso la prueba con 200 vacunas
simultáneas no pierde ninguna.

**9. ¿Y si vacunan pacientes distintos?**
No se bloquean. Esa es la ventaja de la sincronización fina frente a un cerrojo
global.

**10. ¿Por qué `getVacunasRecibidas()` devuelve una copia?**
Para que el código que llama no pueda modificar la lista interna sin respetar
`synchronized`. Como `Vacuna` es inmutable, la copia superficial basta.

**11. ¿Por qué `siguienteId` es `AtomicInteger`?**
Porque `getAndIncrement()` evita la condición de carrera de leer-sumarescribir sin
necesitar el cerrojo de escritura.

**12. ¿Qué se paraleliza en una consulta?**
El recorrido de la lista: 5 rangos disjuntos en 5 hilos, cada uno con su resultado
local. Luego se juntan y se ordena una vez.

**13. ¿Por qué 5 trozos?**
Es una constante de diseño (`NUM_PARTES`) elegida para la práctica. Menos trozos
dan poco paralelismo; más trozos aumentan el coste de tareas y `Future`.

**14. ¿Por qué no se divide la búsqueda por id?**
Porque la lista ya está ordenada por id y la búsqueda binaria es `O(log n)`. El
coste de repartirla sería mayor que el beneficio.

**15. ¿Es paralelismo real?**
Hay hilos y trabajo independiente; el paralelismo efectivo depende de los núcleos
disponibles. Además, los cerrojos serializan las partes que sí comparten datos.

**16. ¿Por qué `guardar()` está fuera de los cerrojos?**
Porque la E/S en disco es lenta. Se toma una instantánea consistente bajo
`readLock`, se suelta el cerrojo y luego se escribe.

**17. ¿Cómo se prueba la concurrencia en este proyecto?**
Con `CountDownLatch` para liberar todos los hilos a la vez, `AtomicReference`
para recoger errores, `Collections.synchronizedSet` para contar ids y aserciones
sobre el resultado final. Todo con archivos temporales y puertos libres.

**18. ¿Qué es un `ERR|...`?**
Una excepción de formato o de validación (`ProtocoloException` o
`IllegalArgumentException`) que `despachar()` convierte en texto para que el
cliente pueda mostrarla sin romper la conexión.

**19. ¿Cómo sabe el cliente qué vacunas existen?**
Con la orden `VACUNAS`, que deriva los nombres de las vacunas ya registradas en
los pacientes. Así el menú ofrece una lista numerada en lugar de obligar a
escribir el nombre exacto.

**20. ¿Quién decide la fecha de "hoy"?**
El servidor (`fechaActual`). El cliente consulta `FECHA` y `FECHA_NACIMIENTO`
para validar antes de enviar, pero el servidor vuelve a validar: es la autoridad.

---

## 8. Ejercicios propuestos

1. **Granularidad de las consultas.** Cambia `NUM_PARTES` en `Clinica.java` a 2 y
   luego a 10. Ejecuta `./scripts/pruebas.sh` y cronometra. ¿Siempre es mejor más
   hilos? Observa el coste de crear tareas y esperar `Future`.
2. **Romper la sincronización fina.** Comenta `synchronized` en
   `Paciente.agregarVacunaRecibida()` y ejecuta `PruebaClinica`. La prueba de 200
   vacunas al mismo paciente debería fallar: es una condición de carrera real.
3. **Cerrojo global.** Sustituye el `ReentrantReadWriteLock` por un único
   `synchronized` en todos los métodos de `Clinica`. El programa seguirá siendo
   correcto, pero las consultas concurrentes ya no podrán solaparse. Compara.
4. **Hilos daemon.** Haz que el pool creado en `Clinica` no sea daemon y comprueba
   qué pasa si se olvida `cerrar()`. Entenderás por qué se puso
   `setDaemon(true)` y por qué `ServidorTCP.cerrar()` llama a `clinica.cerrar()`.
5. **Nueva orden.** Añade `VACUNAS_DE_PACIENTE|id` en `Clinica`, `ServidorTCP`,
   `PruebaServidor` y la tabla del README. Te obliga a recorrer todas las capas y
   a usar la codificación del protocolo.
6. **Escalada de clientes.** Modifica `PruebaServidor` para lanzar 100 clientes en
   vez de 20 con el mismo `CountDownLatch`. Observa cuellos de botella: aceptar
   conexiones, `writeLock` en altas y disco en `guardar()`.
7. **Escapado del protocolo.** Cambia `Protocolo.codificar()` para que no escape
   `|` y ejecuta las pruebas: aparecerán campos partidos y respuestas `ERR`.
8. **Validación de fechas.** Arranca el servidor con `SET_FECHA` en una fecha
   distinta y comprueba cómo cambian las validaciones de recibidas y próximas.

---

## 9. Glosario breve

| Término | Significado en este proyecto |
|---|---|
| Concurrencia | Varios hilos progresando en solapamiento de tiempo |
| Paralelismo | Ejecución simultánea real; depende de los núcleos y de no estar bloqueado |
| Hilo | Unidad de ejecución dentro de la JVM |
| Daemon | Hilo que no impide terminar la JVM |
| Monitor | Cerrojo asociado a cada objeto; lo usa `synchronized` |
| Cerrojo / lock | Mecanismo para excluir o permitir acceso según el tipo de operación |
| `ReentrantReadWriteLock` | Muchos lectores o un escritor, pero no ambos a la vez |
| Atómico | Operación indivisible sin necesidad de cerrojo (`getAndIncrement`) |
| Instantánea (*snapshot*) | Copia del estado en un momento dado para trabajar sin cerrojo |
| Copia defensiva | Devolver una copia para proteger el estado interno |
| COBEGIN / COEND | Lanzar varias tareas y esperar a todas antes de continuar |
| Condiciones de Bernstein | Dos tareas son independientes si no comparten lecturas/escrituras conflictivas |
| Granularidad | Tamaño de lo que protege un cerrojo: aquí, paciente por paciente |
| Inmutabilidad | `Vacuna` no cambia tras construirse; se puede compartir sin cerrojo |
| Condición de carrera | Resultado dependiente del orden en que los hilos acceden a un dato compartido |
| `CountDownLatch` | Barrera que libera a todos los hilos a la vez en las pruebas |

---

## 10. Comprobación rápida

```bash
cd proyectofinal
./scripts/todo.sh                      # compila + 4 baterías de pruebas
./scripts/servidor.sh                  # terminal 1
./scripts/cliente.sh                   # terminal 2
```

Toda la teoría de esta guía se puede verificar en el código con estos comandos de
búsqueda:

```bash
grep -R "synchronized" servidor/src
grep -R "enCincoPartes\|AtomicInteger\|ReentrantReadWriteLock" servidor/src
grep -R "setDaemon\|CountDownLatch" servidor/src
```
