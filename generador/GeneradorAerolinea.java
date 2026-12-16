import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Random;

/*
 Generador de datos de prueba del caso "aerolínea regional".

 Es un programa APARTE del Mini DBMS: no usa ninguna clase del paquete dbms y no se incluye en DBMS.jar.
 Solo escribe archivos CSV de texto. Los archivos (Aeropuertos, Vuelos, Pasajeros, Reservas) se definen
 desde la interfaz del DBMS y después se cargan con Registros > Cargar registros de prueba, que lee el
 CSV en flujo. Así la estructura y los datos del caso de prueba nunca quedan escritos en el DBMS.

 Cada fila se escribe en cuanto se genera (no se guardan listas de filas en memoria), por eso sirve
 igual para 10,000 o para 100,000 reservas.

 Uso:
     java GeneradorAerolinea <carpetaSalida> [cantidadReservas] [semilla]
     por defecto: 10000 reservas, semilla 2026 (la misma semilla genera siempre los mismos datos)

 Archivos que genera en la carpeta de salida:
     Aeropuertos.csv          50 aeropuertos
     Vuelos.csv               1,000 vuelos durante 2026
     Pasajeros.csv            5,000 pasajeros
     Reservas.csv             las reservas pedidas (~20 % canceladas, Observaciones de 0 a 300 bytes)
     Reservas_nuevas.csv      reservas nuevas para insertar DESPUÉS del borrado masivo de canceladas
     Reservas_invalidas.csv   filas que el DBMS debe RECHAZAR (llaves foráneas, llave repetida, etc.)
     resumen.txt              valores concretos para las demostraciones (qué buscar, qué borrar)

 Formato CSV (el que entiende CargaRegistros): primera fila con los nombres de los campos, separador coma,
 texto entre comillas si lleva comas o comillas, fechas dd/mm/aaaa, booleanos 1/0, decimales con punto, UTF-8.
*/
public class GeneradorAerolinea {

    // ------------------------------------------------------------------ datos base del caso de prueba

    static final String[][] AEROPUERTOS = {
        {"TGU", "Aeropuerto Internacional Toncontín", "Tegucigalpa", "Honduras", "America/Tegucigalpa"},
        {"SAP", "Aeropuerto Internacional Ramón Villeda Morales", "San Pedro Sula", "Honduras", "America/Tegucigalpa"},
        {"RTB", "Aeropuerto Internacional Juan Manuel Gálvez", "Roatán", "Honduras", "America/Tegucigalpa"},
        {"LCE", "Aeropuerto Internacional Golosón", "La Ceiba", "Honduras", "America/Tegucigalpa"},
        {"SAL", "Aeropuerto Internacional de El Salvador", "San Salvador", "El Salvador", "America/El_Salvador"},
        {"GUA", "Aeropuerto Internacional La Aurora", "Ciudad de Guatemala", "Guatemala", "America/Guatemala"},
        {"MGA", "Aeropuerto Internacional Augusto C. Sandino", "Managua", "Nicaragua", "America/Managua"},
        {"SJO", "Aeropuerto Internacional Juan Santamaría", "San José", "Costa Rica", "America/Costa_Rica"},
        {"LIR", "Aeropuerto Internacional Daniel Oduber Quirós", "Liberia", "Costa Rica", "America/Costa_Rica"},
        {"PTY", "Aeropuerto Internacional de Tocumen", "Ciudad de Panamá", "Panamá", "America/Panama"},
        {"BZE", "Aeropuerto Internacional Philip S. W. Goldson", "Ciudad de Belice", "Belice", "America/Belize"},
        {"MIA", "Aeropuerto Internacional de Miami", "Miami", "Estados Unidos", "America/New_York"},
        {"FLL", "Aeropuerto Internacional de Fort Lauderdale", "Fort Lauderdale", "Estados Unidos", "America/New_York"},
        {"IAH", "Aeropuerto Intercontinental George Bush", "Houston", "Estados Unidos", "America/Chicago"},
        {"ATL", "Aeropuerto Internacional Hartsfield-Jackson", "Atlanta", "Estados Unidos", "America/New_York"},
        {"JFK", "Aeropuerto Internacional John F. Kennedy", "Nueva York", "Estados Unidos", "America/New_York"},
        {"EWR", "Aeropuerto Internacional Libertad de Newark", "Newark", "Estados Unidos", "America/New_York"},
        {"LAX", "Aeropuerto Internacional de Los Ángeles", "Los Ángeles", "Estados Unidos", "America/Los_Angeles"},
        {"ORD", "Aeropuerto Internacional O'Hare", "Chicago", "Estados Unidos", "America/Chicago"},
        {"DFW", "Aeropuerto Internacional de Dallas-Fort Worth", "Dallas", "Estados Unidos", "America/Chicago"},
        {"YYZ", "Aeropuerto Internacional Toronto Pearson", "Toronto", "Canadá", "America/Toronto"},
        {"MEX", "Aeropuerto Internacional Benito Juárez", "Ciudad de México", "México", "America/Mexico_City"},
        {"CUN", "Aeropuerto Internacional de Cancún", "Cancún", "México", "America/Cancun"},
        {"HAV", "Aeropuerto Internacional José Martí", "La Habana", "Cuba", "America/Havana"},
        {"SDQ", "Aeropuerto Internacional Las Américas", "Santo Domingo", "República Dominicana", "America/Santo_Domingo"},
        {"PUJ", "Aeropuerto Internacional de Punta Cana", "Punta Cana", "República Dominicana", "America/Santo_Domingo"},
        {"SJU", "Aeropuerto Internacional Luis Muñoz Marín", "San Juan", "Puerto Rico", "America/Puerto_Rico"},
        {"KIN", "Aeropuerto Internacional Norman Manley", "Kingston", "Jamaica", "America/Jamaica"},
        {"MBJ", "Aeropuerto Internacional Sangster", "Montego Bay", "Jamaica", "America/Jamaica"},
        {"NAS", "Aeropuerto Internacional Lynden Pindling", "Nassau", "Bahamas", "America/Nassau"},
        {"BOG", "Aeropuerto Internacional El Dorado", "Bogotá", "Colombia", "America/Bogota"},
        {"MDE", "Aeropuerto Internacional José María Córdova", "Medellín", "Colombia", "America/Bogota"},
        {"CLO", "Aeropuerto Internacional Alfonso Bonilla Aragón", "Cali", "Colombia", "America/Bogota"},
        {"CCS", "Aeropuerto Internacional Simón Bolívar", "Caracas", "Venezuela", "America/Caracas"},
        {"UIO", "Aeropuerto Internacional Mariscal Sucre", "Quito", "Ecuador", "America/Guayaquil"},
        {"GYE", "Aeropuerto Internacional José Joaquín de Olmedo", "Guayaquil", "Ecuador", "America/Guayaquil"},
        {"LIM", "Aeropuerto Internacional Jorge Chávez", "Lima", "Perú", "America/Lima"},
        {"LPB", "Aeropuerto Internacional El Alto", "La Paz", "Bolivia", "America/La_Paz"},
        {"SCL", "Aeropuerto Internacional Arturo Merino Benítez", "Santiago", "Chile", "America/Santiago"},
        {"EZE", "Aeropuerto Internacional Ministro Pistarini", "Buenos Aires", "Argentina", "America/Argentina/Buenos_Aires"},
        {"ASU", "Aeropuerto Internacional Silvio Pettirossi", "Asunción", "Paraguay", "America/Asuncion"},
        {"GRU", "Aeropuerto Internacional de Guarulhos", "São Paulo", "Brasil", "America/Sao_Paulo"},
        {"MAD", "Aeropuerto Adolfo Suárez Madrid-Barajas", "Madrid", "España", "Europe/Madrid"},
        {"BCN", "Aeropuerto Josep Tarradellas Barcelona-El Prat", "Barcelona", "España", "Europe/Madrid"},
        {"CDG", "Aeropuerto de París-Charles de Gaulle", "París", "Francia", "Europe/Paris"},
        {"AMS", "Aeropuerto de Ámsterdam-Schiphol", "Ámsterdam", "Países Bajos", "Europe/Amsterdam"},
        {"LHR", "Aeropuerto de Londres-Heathrow", "Londres", "Reino Unido", "Europe/London"},
        {"FRA", "Aeropuerto de Fráncfort del Meno", "Fráncfort", "Alemania", "Europe/Berlin"},
        {"MXP", "Aeropuerto de Milán-Malpensa", "Milán", "Italia", "Europe/Rome"},
        {"LIS", "Aeropuerto de Lisboa Humberto Delgado", "Lisboa", "Portugal", "Europe/Lisbon"},
    };

    static final String[] NOMBRES = {"José", "María", "Carlos", "Ana", "Luis", "Sofía", "Juan", "Gabriela", "Miguel", "Daniela", "Pedro", "Karla", "Jorge", "Lucía", "Fernando", "Valeria", "Ricardo", "Andrea", "Marco", "Paola", "Héctor", "Mónica", "Óscar", "Elena", "Rafael", "Camila", "Diego", "Fátima", "Álvaro", "Nancy", "Samuel", "Rosa", "Kevin", "Wendy", "Allan", "Sandra"};
    static final String[] APELLIDOS = {"Pérez", "Martínez", "López", "Hernández", "García", "Rodríguez", "Flores", "Mejía", "Reyes", "Cruz", "Zelaya", "Amador", "Alvarado", "Cálix", "Bonilla", "Euceda", "Mendoza", "Funes", "Padilla", "Banegas", "Lagos", "Rivera", "Castillo", "Núñez", "Paz", "Ordóñez", "Maldonado", "Sierra", "Cerrato", "Valladares"};
    static final String[] NACIONALIDADES = {"Hondureña", "Salvadoreña", "Guatemalteca", "Nicaragüense", "Costarricense", "Panameña", "Mexicana", "Colombiana", "Estadounidense", "Española", "Peruana", "Argentina"};
    static final String[] FRASES = {
        "Pasajero solicita asiento junto a la ventana.", "Requiere asistencia de silla de ruedas en el aeropuerto.",
        "Equipaje adicional de 23 kg pagado en mostrador.", "Viaja con una mascota pequeña en cabina.",
        "Menú vegetariano solicitado con anticipación.", "Cliente frecuente, aplicar beneficio de abordaje prioritario.",
        "Cambio de fecha realizado por el cliente sin penalidad.", "Viaja con un menor de edad acompañado por un familiar.",
        "Reserva realizada desde la aplicación móvil.", "Celebra su cumpleaños durante el vuelo, avisar a la tripulación.",
        "Contacto de emergencia registrado: familiar directo.", "Solicita factura a nombre de la empresa.",
        "Se confirmó el pago por transferencia bancaria.", "Pasajero con conexión; verificar tiempo mínimo de escala.",
        "Requiere traslado desde el hotel hasta el aeropuerto.", "Alergia a los frutos secos, informar a servicio a bordo.",
        // frases con comas, comillas, punto y coma y barras: un texto con el delimitador no debe romper el registro
        "Nota del agente: \"cliente VIP\", revisar; asiento 3A|3B.", "Pidió \"upgrade\" a Ejecutiva, pendiente de aprobar."};
    static final String[] ESTADOS_VUELO = {"Programado", "Abordando", "En vuelo", "Aterrizado", "Cancelado"};

    static final int VUELOS = 1000;
    static final int PASAJEROS = 5000;
    static final int VUELOS_SIN_RESERVAS = 20;   // los últimos vuelos no tienen reservas: se pueden borrar en la demo

    static Random r;
    static int vuelosMarzo = 0;   // cuántos vuelos salen en marzo de 2026 (para probar la búsqueda por rango)

    // ------------------------------------------------------------------ main

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Uso: java GeneradorAerolinea <carpetaSalida> [cantidadReservas] [semilla]");
            System.out.println("     cantidadReservas: 10000 por defecto (100000 para el punto extra)");
            return;
        }
        int reservas = 10000;
        long semilla = 2026;
        try {
            if (args.length >= 2) {
                reservas = Integer.parseInt(args[1]);
            }
            if (args.length >= 3) {
                semilla = Long.parseLong(args[2]);
            }
        } catch (NumberFormatException ex) {
            System.out.println("La cantidad de reservas y la semilla deben ser números enteros.");
            return;
        }
        if (reservas < 1 || reservas > 1000000) {
            System.out.println("La cantidad de reservas debe estar entre 1 y 1,000,000.");
            return;
        }

        File dir = new File(args[0]);
        dir.mkdirs();
        if (!dir.isDirectory()) {
            System.out.println("No se pudo crear la carpeta " + dir.getAbsolutePath());
            return;
        }
        r = new Random(semilla);

        try {
            generarAeropuertos(new File(dir, "Aeropuertos.csv"));
            double[] tarifa = generarVuelos(new File(dir, "Vuelos.csv"));
            generarPasajeros(new File(dir, "Pasajeros.csv"));
            int[] porVuelo = new int[VUELOS + 1];   // cuántas reservas tiene cada vuelo (para el resumen)
            int canceladas = generarReservas(new File(dir, "Reservas.csv"), reservas, tarifa, porVuelo);
            int nuevas = Math.max(100, canceladas);
            generarReservasNuevas(new File(dir, "Reservas_nuevas.csv"), reservas + 1, nuevas, tarifa);
            generarReservasInvalidas(new File(dir, "Reservas_invalidas.csv"), reservas);
            escribirResumen(new File(dir, "resumen.txt"), reservas, canceladas, nuevas, porVuelo, semilla);
        } catch (IOException ex) {
            System.out.println("Error al escribir los archivos: " + ex.getMessage());
            return;
        }
        System.out.println("Datos generados en " + dir.getAbsolutePath());
    }

    // ------------------------------------------------------------------ Aeropuertos

    static void generarAeropuertos(File f) throws IOException {
        PrintWriter w = abrir(f);
        fila(w, new String[]{"AeropuertoID", "Nombre", "Ciudad", "Pais", "ZonaHoraria"});
        for (int i = 0; i < AEROPUERTOS.length; i++) {
            fila(w, AEROPUERTOS[i]);
        }
        cerrar(w, f, AEROPUERTOS.length);
    }

    // ------------------------------------------------------------------ Vuelos

    // devuelve la tarifa de cada vuelo, para que el precio de sus reservas sea coherente
    static double[] generarVuelos(File f) throws IOException {
        double[] tarifa = new double[VUELOS + 1];
        PrintWriter w = abrir(f);
        fila(w, new String[]{"VueloID", "NumeroVuelo", "OrigenID", "DestinoID", "FechaSalida",
            "DuracionMin", "Capacidad", "EstadoVuelo", "TarifaBase"});
        for (int i = 1; i <= VUELOS; i++) {
            String origen = AEROPUERTOS[r.nextInt(AEROPUERTOS.length)][0];
            String destino = AEROPUERTOS[r.nextInt(AEROPUERTOS.length)][0];
            while (destino.equals(origen)) {
                destino = AEROPUERTOS[r.nextInt(AEROPUERTOS.length)][0];
            }
            tarifa[i] = 80 + r.nextInt(82000) / 100.0;
            int mes = 1 + r.nextInt(12);
            if (mes == 3) {
                vuelosMarzo++;
            }
            fila(w, new String[]{"" + i, "CM" + (100 + r.nextInt(8900)), origen, destino,
                fecha(2026, mes, 1 + r.nextInt(28)),
                "" + (45 + r.nextInt(555)), "" + (50 + r.nextInt(251)),
                ESTADOS_VUELO[r.nextInt(ESTADOS_VUELO.length)], decimal(tarifa[i])});
        }
        cerrar(w, f, VUELOS);
        return tarifa;
    }

    // ------------------------------------------------------------------ Pasajeros

    static void generarPasajeros(File f) throws IOException {
        PrintWriter w = abrir(f);
        fila(w, new String[]{"PasajeroID", "NombreCompleto", "Documento", "Nacionalidad",
            "FechaNacimiento", "Correo", "ViajeroFrecuente"});
        for (int i = 1; i <= PASAJEROS; i++) {
            String nombre = NOMBRES[r.nextInt(NOMBRES.length)];
            String apellido1 = APELLIDOS[r.nextInt(APELLIDOS.length)];
            String apellido2 = APELLIDOS[r.nextInt(APELLIDOS.length)];
            // el consecutivo al final hace que el Documento sea único (tiene índice único)
            String documento = String.format("%04d-%04d-%05d", 101 + r.nextInt(1800), 1950 + r.nextInt(56), i);
            String correo = "";
            if (r.nextInt(100) >= 15) {   // 15 % sin correo: campo opcional vacío
                correo = sinTildes(nombre + "." + apellido1 + i) + "@correo.com";
            }
            fila(w, new String[]{"" + i, nombre + " " + apellido1 + " " + apellido2, documento,
                NACIONALIDADES[r.nextInt(NACIONALIDADES.length)],
                fecha(1945 + r.nextInt(62), 1 + r.nextInt(12), 1 + r.nextInt(28)),
                correo, r.nextInt(100) < 25 ? "1" : "0"});
        }
        cerrar(w, f, PASAJEROS);
    }

    // ------------------------------------------------------------------ Reservas

    static final String[] ENCABEZADO_RESERVAS = {"ReservaID", "PasajeroID", "VueloID", "Asiento", "Clase",
        "EstadoReserva", "FechaReserva", "Precio", "Observaciones"};

    // devuelve cuántas quedaron "Cancelada" (las que se borran en el borrado masivo)
    static int generarReservas(File f, int cantidad, double[] tarifa, int[] porVuelo) throws IOException {
        PrintWriter w = abrir(f);
        fila(w, ENCABEZADO_RESERVAS);
        int canceladas = 0;
        for (int i = 1; i <= cantidad; i++) {
            int vuelo = 1 + r.nextInt(VUELOS - VUELOS_SIN_RESERVAS);
            porVuelo[vuelo]++;
            int p = r.nextInt(100);
            String estado;
            if (p < 60) {
                estado = "Confirmada";
            } else if (p < 80) {
                estado = "Abordada";
            } else {
                estado = "Cancelada";
                canceladas++;
            }
            fila(w, reserva(i, vuelo, estado, tarifa, observacion()));
        }
        cerrar(w, f, cantidad);
        return canceladas;
    }

    // Reservas para insertar después de borrar las canceladas: deben ocupar los huecos de la avail list.
    // La mitad trae Observaciones cortas y la otra mitad largas, para que first-fit, best-fit y worst-fit
    // elijan huecos distintos y se note la diferencia en la fragmentación.
    static void generarReservasNuevas(File f, int primerID, int cantidad, double[] tarifa) throws IOException {
        PrintWriter w = abrir(f);
        fila(w, ENCABEZADO_RESERVAS);
        for (int k = 0; k < cantidad; k++) {
            int vuelo = 1 + r.nextInt(VUELOS - VUELOS_SIN_RESERVAS);
            String estado = r.nextInt(100) < 75 ? "Confirmada" : "Abordada";
            String obs = (k % 2 == 0) ? observacionDeLargo(0, 60) : observacionDeLargo(200, 300);
            fila(w, reserva(primerID + k, vuelo, estado, tarifa, obs));
        }
        cerrar(w, f, cantidad);
    }

    // Una fila por cada regla que el DBMS debe hacer cumplir. Ninguna se debe insertar.
    static void generarReservasInvalidas(File f, int reservas) throws IOException {
        String largo = "";
        while (largo.length() <= 300) {
            largo += "Texto demasiado largo. ";
        }
        PrintWriter w = abrir(f);
        fila(w, ENCABEZADO_RESERVAS);
        fila(w, new String[]{"" + (reservas + 900001), "1", "" + (VUELOS + 5000), "1A", "Económica", "Confirmada", "01/02/2026", "150.00", "VueloID que no existe"});
        fila(w, new String[]{"" + (reservas + 900002), "" + (PASAJEROS + 5000), "1", "1A", "Económica", "Confirmada", "01/02/2026", "150.00", "PasajeroID que no existe"});
        fila(w, new String[]{"1", "1", "1", "1A", "Económica", "Confirmada", "01/02/2026", "150.00", "ReservaID repetido (ya existe la 1)"});
        fila(w, new String[]{"" + (reservas + 900003), "1", "1", "12ABC", "Económica", "Confirmada", "01/02/2026", "150.00", "Asiento con más de 4 bytes"});
        fila(w, new String[]{"" + (reservas + 900004), "1", "1", "1A", "Económica", "Confirmada", "31/02/2026", "150.00", "Fecha que no existe"});
        fila(w, new String[]{"" + (reservas + 900005), "1", "1", "1A", "Económica", "Confirmada", "01/02/2026", "ciento cincuenta", "Precio que no es número"});
        fila(w, new String[]{"" + (reservas + 900006), "uno", "1", "1A", "Económica", "Confirmada", "01/02/2026", "150.00", "PasajeroID que no es entero"});
        fila(w, new String[]{"" + (reservas + 900007), "1", "1", "1A", "Económica", "Confirmada", "01/02/2026", "150.00", largo});
        fila(w, new String[]{"", "1", "1", "1A", "Económica", "Confirmada", "01/02/2026", "150.00", "Llave primaria vacía"});
        cerrar(w, f, 9);
    }

    static String[] reserva(int id, int vuelo, String estado, double[] tarifa, String obs) {
        boolean ejecutiva = r.nextInt(100) < 15;
        double precio = tarifa[vuelo] * (ejecutiva ? 2.4 : 1.0) + r.nextInt(2500) / 100.0;
        String asiento = (1 + r.nextInt(35)) + "" + "ABCDEF".charAt(r.nextInt(6));
        return new String[]{"" + id, "" + (1 + r.nextInt(PASAJEROS)), "" + vuelo, asiento,
            ejecutiva ? "Ejecutiva" : "Económica", estado,
            fecha(2025 + r.nextInt(2), 1 + r.nextInt(12), 1 + r.nextInt(28)), decimal(precio), obs};
    }

    // Observaciones muy variables: 35 % vacías y el resto de 1 a 8 frases, nunca más de 300 bytes en UTF-8
    static String observacion() {
        if (r.nextInt(100) < 35) {
            return "";
        }
        return juntarFrases(1 + r.nextInt(8), 300);
    }

    // Observaciones con un largo (en bytes UTF-8) entre minimo y maximo
    static String observacionDeLargo(int minimo, int maximo) {
        if (minimo == 0 && r.nextInt(100) < 50) {
            return "";
        }
        String s = juntarFrases(20, maximo);
        while (bytes(s) < minimo) {   // si quedó corta se rellena con frases cortas que sí caben
            String extra = s.isEmpty() ? "OK." : " OK.";
            if (bytes(s) + bytes(extra) > maximo) {
                break;
            }
            s += extra;
        }
        return s;
    }

    static String juntarFrases(int cuantas, int maxBytes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cuantas; i++) {
            String frase = FRASES[r.nextInt(FRASES.length)];
            if (bytes(sb.toString()) + bytes(frase) + 1 > maxBytes) {
                break;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(frase);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ resumen para la demostración

    static void escribirResumen(File f, int reservas, int canceladas, int nuevas, int[] porVuelo, long semilla) throws IOException {
        int vueloMasReservas = 1;
        for (int v = 1; v <= VUELOS; v++) {
            if (porVuelo[v] > porVuelo[vueloMasReservas]) {
                vueloMasReservas = v;
            }
        }
        PrintWriter w = abrir(f);
        w.print("DATOS GENERADOS (semilla " + semilla + ")\n");
        w.print("  Aeropuertos.csv          " + AEROPUERTOS.length + " registros\n");
        w.print("  Vuelos.csv               " + VUELOS + " registros\n");
        w.print("  Pasajeros.csv            " + PASAJEROS + " registros\n");
        w.print("  Reservas.csv             " + reservas + " registros (" + canceladas + " con EstadoReserva = Cancelada)\n");
        w.print("  Reservas_nuevas.csv      " + nuevas + " registros (ReservaID " + (reservas + 1) + " a " + (reservas + nuevas) + ")\n");
        w.print("  Reservas_invalidas.csv   9 filas que deben ser rechazadas\n\n");
        w.print("VALORES PARA LAS DEMOSTRACIONES\n");
        w.print("  Vuelo con más reservas:           VueloID = " + vueloMasReservas + " (" + porVuelo[vueloMasReservas] + " reservas)\n");
        w.print("  Vuelos SIN reservas (se pueden borrar): VueloID " + (VUELOS - VUELOS_SIN_RESERVAS + 1) + " a " + VUELOS + "\n");
        w.print("  Vuelo CON reservas (su borrado se rechaza): VueloID = " + vueloMasReservas + "\n");
        w.print("  Rango de fechas de vuelos:        FechaSalida entre 01/03/2026 y 31/03/2026 (" + vuelosMarzo + " vuelos)\n");
        w.print("  Borrado masivo:                   EstadoReserva = Cancelada (" + canceladas + " registros)\n");
        cerrar(w, f, -1);
    }

    // ------------------------------------------------------------------ utilidades CSV

    static PrintWriter abrir(File f) throws IOException {
        return new PrintWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8));
    }

    static void cerrar(PrintWriter w, File f, int filas) throws IOException {
        w.close();
        if (w.checkError()) {
            throw new IOException("no se pudo escribir " + f.getName());
        }
        if (filas >= 0) {
            System.out.println(f.getName() + ": " + filas + " filas, " + (f.length() / 1024) + " KB");
        }
    }

    // escribe una fila CSV; los valores con coma, comillas o salto de línea van entre comillas
    static void fila(PrintWriter w, String[] valores) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < valores.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(csv(valores[i]));
        }
        w.print(sb + "\n");
    }

    static String csv(String s) {
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    static String fecha(int anio, int mes, int dia) {
        return String.format("%02d/%02d/%04d", dia, mes, anio);
    }

    static String decimal(double d) {
        return String.format(Locale.US, "%.2f", d);
    }

    static int bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }

    static String sinTildes(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
