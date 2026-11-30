import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Interfaz de puro texto para el cliente TCP: menús numerados que construyen
 * las órdenes del protocolo sin que el usuario tenga que memorizarlas.
 * Mantiene UNA sola conexión abierta durante toda la sesión.
 *
 * La presentación imita los menús de los sistemas de gestión de terminal:
 * cabecera con el nombre del sistema, la clínica, el servidor y la fecha,
 * opciones con descripción y mensajes que explican qué hacer cuando una
 * consulta no devuelve datos.
 */
public class ClienteConsola implements AutoCloseable {

    private static final String HOST = "127.0.0.1";
    private static final int PUERTO = 5000;
    private static final String BORDE = "=".repeat(66);
    private static final String SEPARADOR = "-".repeat(66);
    private static final int TAM_PAGINA = 5;   // debe coincidir con Clinica

    private final BufferedReader consola = new BufferedReader(
            new InputStreamReader(System.in, StandardCharsets.UTF_8));
    private final ConexionTCP conexion;
    private final String host;
    private final int puerto;

    private ClienteConsola(String host, int puerto) throws IOException {
        this.conexion = new ConexionTCP(host, puerto);
        this.host = host;
        this.puerto = puerto;
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : HOST;
        int puerto = args.length > 1 ? Protocolo.entero(args[1]) : PUERTO;
        try (ClienteConsola cliente = new ClienteConsola(host, puerto)) {
            cliente.menuPrincipal();
        } catch (EOFException e) {
            System.out.println("\nHasta luego.");
        } catch (IOException e) {
            System.out.println("Error de red: " + e.getMessage());
        }
    }

    @Override
    public void close() {
        conexion.close();
    }

    // ---------- Menús ----------

    private void menuPrincipal() throws IOException {
        while (true) {
            cabecera("MENU PRINCIPAL");
            opcion("1", "PACIENTES", "Altas, bajas, fichas y conteos");
            opcion("2", "VACUNAS", "Registrar, eliminar y modificar vacunas");
            opcion("3", "CONSULTAS", "Listados, rangos y estadisticas");
            opcion("4", "BUSQUEDAS", "Indices por id, nombre y fecha");
            opcion("5", "SERVIDOR", "Fecha del sistema y conexion");
            opcion("0", "SALIR", "Cerrar la sesion");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-5]: ")) {
                case "1" -> menuPacientes();
                case "2" -> menuVacunas();
                case "3" -> menuConsultas();
                case "4" -> menuBusquedas();
                case "5" -> menuServidor();
                case "0" -> {
                    System.out.println("  Fin de la sesion. Hasta luego.");
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    private void menuPacientes() throws IOException {
        while (true) {
            cabecera("PACIENTES");
            opcion("1", "Alta", "Registrar un paciente nuevo");
            opcion("2", "Baja", "Eliminar un paciente por id");
            opcion("3", "Cambiar nombre", "Renombrar un paciente por id");
            opcion("4", "Cambiar nacimiento", "Corregir la fecha de nacimiento");
            opcion("5", "Informacion", "Ver la ficha completa de un paciente");
            opcion("6", "Vacunas recibidas", "Contar las vacunas ya aplicadas");
            opcion("7", "Vacunas proximas", "Contar las vacunas pendientes");
            opcion("8", "Total", "Numero de pacientes registrados");
            opcion("0", "Volver", "Regresar al menu principal");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-8]: ")) {
                case "1" -> {
                    String nombre = leerNombre("  Nombre del paciente: ");
                    LocalDate nacimiento = leerFecha("  Fecha de nacimiento (dd/MM/aaaa): ");
                    String id = pedir("ALTA", nombre, Utilidades.formatearFecha(nacimiento));
                    if (id != null) {
                        System.out.println("  Paciente dado de alta con id " + id + ".");
                    }
                }
                case "2" -> accion("BAJA", String.valueOf(leerIdPaciente()));
                case "3" -> accion("NOMBRE", String.valueOf(leerIdPaciente()),
                        leerNombre("  Nuevo nombre: "));
                case "4" -> accion("NACIMIENTO", String.valueOf(leerIdPaciente()),
                        Utilidades.formatearFecha(leerFecha("  Nueva fecha (dd/MM/aaaa): ")));
                case "5" -> {
                    String texto = pedir("INFO", String.valueOf(leerIdPaciente()));
                    if (texto != null) {
                        System.out.println(texto.equals("0")
                                ? "  No existe ningun paciente con ese id."
                                : "  " + texto);
                    }
                }
                case "6" -> {
                    String n = pedir("CANT_RECIBIDAS", String.valueOf(leerIdPaciente()));
                    if (n != null) {
                        System.out.println(n.equals("-1")
                                ? "  No existe ningun paciente con ese id."
                                : "  Vacunas recibidas: " + n);
                    }
                }
                case "7" -> {
                    String n = pedir("CANT_PROXIMAS", String.valueOf(leerIdPaciente()));
                    if (n != null) {
                        System.out.println(n.equals("-1")
                                ? "  No existe ningun paciente con ese id."
                                : "  Vacunas proximas: " + n);
                    }
                }
                case "8" -> {
                    String n = pedir("TOTAL");
                    if (n != null) {
                        System.out.println("  Total de pacientes registrados: " + n);
                    }
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    private void menuVacunas() throws IOException {
        while (true) {
            cabecera("VACUNAS");
            opcion("1", "Registrar recibida", "Anotar una vacuna ya aplicada");
            opcion("2", "Agregar proxima", "Programar una vacuna pendiente (fecha futura)");
            opcion("3", "Eliminar recibida", "Quitar una vacuna de la ficha de un paciente");
            opcion("4", "Modificar recibida", "Cambiar el nombre y la fecha de una vacuna");
            opcion("0", "Volver", "Regresar al menu principal");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-4]: ")) {
                case "1" -> {
                    String id = String.valueOf(leerIdPaciente());
                    String vacuna = elegirVacuna();
                    if (vacuna != null) {
                        LocalDate fecha = leerFechaAplicacion(id);
                        if (fecha != null) {
                            accion("VACUNA_RECIBIDA", id, vacuna, Utilidades.formatearFecha(fecha));
                        }
                    }
                }
                case "2" -> {
                    String id = String.valueOf(leerIdPaciente());
                    String vacuna = elegirVacuna();
                    if (vacuna != null) {
                        accion("VACUNA_PROXIMA", id, vacuna,
                                Utilidades.formatearFecha(
                                        leerFechaFutura("  Fecha prevista (dd/MM/aaaa): ")));
                    }
                }
                case "3" -> {
                    String paciente = leerNombre("  Nombre del paciente: ");
                    String vacuna = elegirVacuna();
                    if (vacuna != null) {
                        accion("ELIMINAR_VACUNA", paciente, vacuna);
                    }
                }
                case "4" -> {
                    String paciente = leerNombre("  Nombre del paciente: ");
                    String vieja = elegirVacuna();
                    if (vieja != null) {
                        accion("MODIFICAR_VACUNA", paciente, vieja,
                                leerNombre("  Nombre nuevo de la vacuna: "),
                                Utilidades.formatearFecha(leerFecha("  Fecha nueva (dd/MM/aaaa): ")));
                    }
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    private void menuConsultas() throws IOException {
        while (true) {
            cabecera("CONSULTAS");
            opcion("1", "Nombres", "Todos los pacientes en orden alfabetico");
            opcion("2", "Mostrar paginado", "Fichas completas de 5 en 5");
            opcion("3", "Rango de edades", "Pacientes entre dos edades");
            opcion("4", "Proximos 7 dias", "Pacientes con esa vacuna en los proximos 7 dias");
            opcion("5", "Aplicadas semana", "Total de vacunas aplicadas esta semana");
            opcion("6", "Siguiente mes", "Vacunas programadas para el mes proximo");
            opcion("7", "Vacunados del mes", "Pacientes con vacunas aplicadas este mes");
            opcion("0", "Volver", "Regresar al menu principal");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-7]: ")) {
                case "1" -> mostrarLista("No hay pacientes registrados. Use PACIENTES > 1) Alta.",
                        "NOMBRES");
                case "2" -> menuMostrar();
                case "3" -> {
                    int min = leerEntero("  Edad minima: ");
                    int max = leerEntero("  Edad maxima: ");
                    if (min > max) {
                        System.out.println("  La edad minima no puede ser mayor que la maxima.");
                    } else {
                        mostrarLista("No hay pacientes entre " + min + " y " + max + " anios.",
                                "RANGO_EDAD", String.valueOf(min), String.valueOf(max));
                    }
                }
                case "4" -> {
                    String vacuna = elegirVacuna();
                    if (vacuna != null) {
                        mostrarLista("Ningun paciente recibe " + vacuna
                                + " en los proximos 7 dias.", "PROXIMAS_7", vacuna);
                    }
                }
                case "5" -> {
                    String n = pedir("CONTAR_APLICADAS");
                    if (n != null) {
                        System.out.println("  Vacunas aplicadas esta semana: " + n);
                    }
                }
                case "6" -> {
                    String vacuna = elegirVacuna();
                    if (vacuna != null) {
                        String n = pedir("CONTAR_MES", vacuna);
                        if (n != null) {
                            System.out.println("  Dosis de " + vacuna + " el proximo mes: " + n);
                        }
                    }
                }
                case "7" -> mostrarLista("No hay pacientes vacunados este mes.", "VACUNADOS_MES");
                case "0" -> {
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    /** Listado paginado con control de páginas y opción explícita de volver. */
    private void menuMostrar() throws IOException {
        String total = pedir("TOTAL");
        if (total == null) {
            return;
        }
        int cantidad = Integer.parseInt(total);
        if (cantidad == 0) {
            System.out.println("  No hay pacientes registrados. Use PACIENTES > 1) Alta.");
            return;
        }
        int paginas = (cantidad + TAM_PAGINA - 1) / TAM_PAGINA;
        for (int pagina = 0; pagina < paginas; ++pagina) {
            String[] p = Protocolo.separar(conexion.enviar("MOSTRAR", String.valueOf(pagina)));
            if (p[0].equals("ERR")) {
                System.out.println("  Error: " + (p.length > 1 ? p[1] : ""));
                return;
            }
            int n = Integer.parseInt(p[1]);
            System.out.println("  --- Fichas: pagina " + (pagina + 1) + " de " + paginas + " ---");
            for (int i = 0; i < n; ++i) {
                System.out.println("  " + (i + 1) + ". " + p[i + 2]);
            }
            if (pagina == paginas - 1) {
                System.out.println("  Fin del listado.");
                return;
            }
            String entrada = leer("  's' para ver la siguiente pagina, otra tecla para volver: ");
            if (!entrada.equalsIgnoreCase("s")) {
                return;
            }
        }
    }

    private void menuBusquedas() throws IOException {
        while (true) {
            cabecera("BUSQUEDAS");
            opcion("1", "Indice por id", "Posicion del paciente en la lista ordenada");
            opcion("2", "Indice por nombre", "Posicion de un paciente por su nombre");
            opcion("3", "Indice por fecha", "Posicion de un paciente por su nacimiento");
            opcion("4", "Id en indice", "Id del paciente que ocupa una posicion");
            opcion("0", "Volver", "Regresar al menu principal");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-4]: ")) {
                case "1" -> indice("INDICE_ID", String.valueOf(leerIdPaciente()));
                case "2" -> indice("INDICE_NOMBRE", leerNombre("  Nombre: "));
                case "3" -> indice("INDICE_NACIMIENTO",
                        Utilidades.formatearFecha(leerFecha("  Fecha (dd/MM/aaaa): ")));
                case "4" -> {
                    String id = pedir("ID_EN_INDICE", String.valueOf(leerEntero("  Indice: ")));
                    if (id != null) {
                        System.out.println(id.equals("-1")
                                ? "  No existe paciente en ese indice."
                                : "  Id del paciente: " + id);
                    }
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    private void menuServidor() throws IOException {
        while (true) {
            cabecera("SERVIDOR");
            opcion("1", "Ver fecha", "Fecha actual que usa la clinica");
            opcion("2", "Cambiar fecha", "Ajustar la fecha para probar recordatorios");
            opcion("3", "Ver conexion", "Datos del servidor y de la sesion");
            opcion("0", "Volver", "Regresar al menu principal");
            System.out.println(SEPARADOR);
            switch (leer("Seleccione una opcion [0-3]: ")) {
                case "1" -> {
                    String fecha = pedir("FECHA");
                    if (fecha != null) {
                        System.out.println("  Fecha actual del servidor: " + fecha);
                    }
                }
                case "2" -> accion("SET_FECHA",
                        Utilidades.formatearFecha(leerFecha("  Nueva fecha (dd/MM/aaaa): ")));
                case "3" -> {
                    System.out.println("  Servidor: " + host + ":" + puerto);
                    System.out.println("  Conexion: activa, una sola sesion para todas las ordenes.");
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("  ** Opcion no valida. Intente de nuevo.");
            }
        }
    }

    // ---------- Auxiliares ----------

    /** Cabecera estilo terminal: sistema, clínica, servidor y fecha de la sesión. */
    private void cabecera(String modulo) {
        System.out.println();
        System.out.println(BORDE);
        System.out.println("  SISTEMA DE GESTION DE CLINICAS  -  CLINICA DE VACUNAS  v1.0");
        System.out.println("  Modulo activo: " + modulo);
        System.out.println("  Servidor: " + host + ":" + puerto + "   |   Fecha: " + fechaServidor());
        System.out.println(BORDE);
    }

    private static void opcion(String clave, String titulo, String descripcion) {
        System.out.printf("  %-3s %-24s %s%n", clave + ".", titulo, descripcion);
    }

    private String fechaServidor() {
        try {
            String fecha = pedir("FECHA");
            return fecha == null || fecha.isEmpty() ? "desconocida" : fecha;
        } catch (IOException | RuntimeException e) {
            return "desconocida";
        }
    }

    /**
     * Muestra las vacunas registradas en la clínica y permite elegir por número.
     * Escribir 0 o un texto permite introducir el nombre a mano, como antes.
     */
    private String elegirVacuna() throws IOException {
        while (true) {
            String[] p = Protocolo.separar(conexion.enviar("VACUNAS"));
            if (p[0].equals("ERR")) {
                System.out.println("  Error: " + (p.length > 1 ? p[1] : ""));
                return null;
            }
            int n = Integer.parseInt(p[1]);
            if (n > 0) {
                System.out.println("  --- Vacunas registradas en la clinica ---");
                for (int i = 0; i < n; ++i) {
                    System.out.printf("  %2d) %s%n", i + 1, p[i + 2]);
                }
                System.out.println("   0) Escribir el nombre a mano");
            } else {
                System.out.println("  No hay vacunas registradas todavia.");
                System.out.println("  Registre una en VACUNAS o escriba el nombre a mano.");
            }
            String entrada = leer("  Numero de vacuna o nombre: ");
            int elegida;
            try {
                elegida = Protocolo.entero(entrada);
            } catch (Protocolo.ProtocoloException e) {
                if (!Utilidades.esNombreValido(entrada)) {
                    System.out.println("  El nombre no puede estar vacio ni contener '|'.");
                    continue;
                }
                return entrada;
            }
            if (elegida == 0) {
                return leerNombre("  Nombre de la vacuna: ");
            }
            if (n == 0) {
                System.out.println("  No hay numeros disponibles. Escriba el nombre.");
                continue;
            }
            if (elegida >= 1 && elegida <= n) {
                return p[elegida + 1];
            }
            System.out.println("  Numero fuera de rango. Elija entre 1 y " + n + ", o 0.");
        }
    }

    private void indice(String orden, String argumento) throws IOException {
        String i = pedir(orden, argumento);
        if (i != null) {
            int indice = Integer.parseInt(i);
            System.out.println(indice < 0
                    ? "  No existe ningun paciente con esos datos."
                    : "  Indice en la lista: " + indice);
        }
    }

    /** Ejecuta una orden booleana y lo dice en lenguaje natural. */
    private void accion(String... campos) throws IOException {
        String valor = pedir(campos);
        if (valor != null) {
            System.out.println(valor.equals("1") ? "  Operacion realizada correctamente."
                    : valor.equals("0")
                            ? "  No se realizo: no se encontro el paciente o la vacuna."
                            : "  " + valor);
        }
    }

    /** Devuelve el primer campo de la respuesta, o null si fue ERR (ya impreso). */
    private String pedir(String... campos) throws IOException {
        String[] p = Protocolo.separar(conexion.enviar(campos));
        if (p[0].equals("ERR")) {
            System.out.println("  Error: " + (p.length > 1 ? p[1] : ""));
            return null;
        }
        return p.length > 1 ? p[1] : "";
    }

    /** Imprime una respuesta de lista: contador primero y elementos después. */
    private void mostrarLista(String mensajeVacio, String... campos) throws IOException {
        String[] p = Protocolo.separar(conexion.enviar(campos));
        if (p[0].equals("ERR")) {
            System.out.println("  Error: " + (p.length > 1 ? p[1] : ""));
            return;
        }
        int n = Integer.parseInt(p[1]);
        if (n == 0) {
            System.out.println("  " + mensajeVacio);
            return;
        }
        for (int i = 0; i < n; ++i) {
            System.out.println("  " + (i + 1) + ". " + p[i + 2]);
        }
    }

    private String leer(String mensaje) throws IOException {
        System.out.print(mensaje);
        System.out.flush();
        String linea = consola.readLine();
        if (linea == null) {
            throw new EOFException();
        }
        return Utilidades.normalizar(linea);
    }

    /**
     * Pide un id mostrando el rango real de pacientes registrados. El límite
     * superior es el mayor id existente (no TOTAL, porque las bajas dejan huecos).
     */
    private int leerIdPaciente() throws IOException {
        String total = pedir("TOTAL");
        if (total == null) {
            return leerEntero("  Id del paciente: ");
        }
        int cantidad = Integer.parseInt(total);
        if (cantidad == 0) {
            System.out.println("  No hay pacientes registrados. Use PACIENTES > 1) Alta.");
            return -1;
        }
        String ultimo = pedir("ID_EN_INDICE", String.valueOf(cantidad - 1));
        String rango = "(1-" + (ultimo == null || ultimo.equals("-1") ? cantidad : ultimo) + ")";
        return leerEntero("  Id del paciente " + rango + ": ");
    }

    private int leerEntero(String mensaje) throws IOException {
        while (true) {
            try {
                return Protocolo.entero(leer(mensaje));
            } catch (Protocolo.ProtocoloException e) {
                System.out.println("  Escriba un numero entero.");
            }
        }
    }

    private LocalDate leerFecha(String mensaje) throws IOException {
        while (true) {
            try {
                return Utilidades.parsearFecha(leer(mensaje));
            } catch (IllegalArgumentException e) {
                System.out.println("  Fecha invalida. Use dd/MM/aaaa.");
            }
        }
    }

    /** Lee la fecha de una vacuna recibida entre el nacimiento del paciente y hoy. */
    private LocalDate leerFechaAplicacion(String id) throws IOException {
        String nacimientoTexto = pedir("FECHA_NACIMIENTO", id);
        if (nacimientoTexto == null) {
            return null;
        }
        if (nacimientoTexto.equals("0")) {
            System.out.println("  No existe ningun paciente con ese id.");
            return null;
        }
        LocalDate nacimiento = Utilidades.parsearFecha(nacimientoTexto);
        LocalDate hoy = null;
        try {
            hoy = Utilidades.parsearFecha(fechaServidor());
        } catch (IllegalArgumentException ignorado) {
            // Sin fecha conocida solo se valida el nacimiento; el servidor valida el resto.
        }
        while (true) {
            LocalDate fecha = leerFecha("  Fecha de aplicacion (dd/MM/aaaa): ");
            if (fecha.isBefore(nacimiento)) {
                System.out.println("  No puede ser anterior al nacimiento ("
                        + Utilidades.formatearFecha(nacimiento) + "). Intente de nuevo.");
                continue;
            }
            if (hoy != null && fecha.isAfter(hoy)) {
                System.out.println("  No puede ser posterior a la fecha actual ("
                        + Utilidades.formatearFecha(hoy) + "). Intente de nuevo.");
                continue;
            }
            return fecha;
        }
    }

    /** Lee una fecha y rechaza la que sea anterior a la del servidor. */
    private LocalDate leerFechaFutura(String mensaje) throws IOException {
        while (true) {
            LocalDate fecha = leerFecha(mensaje);
            LocalDate hoy;
            try {
                hoy = Utilidades.parsearFecha(fechaServidor());
            } catch (IllegalArgumentException e) {
                return fecha;   // sin fecha conocida, la valida el servidor
            }
            if (!fecha.isBefore(hoy)) {
                return fecha;
            }
            System.out.println("  La fecha no puede ser anterior a la actual ("
                    + Utilidades.formatearFecha(hoy) + "). Intente de nuevo.");
        }
    }

    private String leerNombre(String mensaje) throws IOException {
        while (true) {
            String texto = leer(mensaje);
            if (Utilidades.esNombreValido(texto)) {
                return texto;
            }
            System.out.println("  El nombre no puede estar vacio ni contener '|'.");
        }
    }
}
