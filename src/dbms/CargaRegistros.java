package dbms;

import dbms.FieldClasses.Field;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

/*
 Cargar registros de prueba desde un archivo externo, leyéndolo en flujo: una fila (CSV) o un objeto
 (JSON) a la vez, nunca el archivo completo. El archivo se lee en UTF-8.

 CSV:  la primera línea trae los nombres de los campos, en cualquier orden y sin importar mayúsculas.
       Separador coma (o punto y coma si la primera línea solo usa ;). Un valor con comas, comillas o
       saltos de línea va entre comillas dobles, y una comilla adentro se escribe "".
           VueloID,NumeroVuelo,Observaciones
           1,HN101,"Llegó tarde, revisar"
 JSON: una lista de objetos (o un objeto detrás de otro), un objeto por registro.
           [ {"VueloID": 1, "NumeroVuelo": "HN101", "Observaciones": null}, ... ]

 Un campo que no viene (o viene vacío / null) se trata igual que en Introducir: vacío si es opcional,
 su valor por defecto si es obligatorio. Cada fila pasa por las mismas validaciones que Introducir
 (tipo, longitud, obligatorio, llave repetida, llaves foráneas). Una fila con error se salta y se anota;
 si el archivo está mal armado (columna que no existe, JSON roto) la carga se detiene ahí.
*/
public class CargaRegistros {

    private static final int MAX_ERRORES = 20;   // cuántas filas con error se muestran

    public int insertados = 0;
    public int rechazados = 0;
    public double ms = 0;
    public String detenido = null;    // por qué se detuvo antes de terminar (null si llegó al final)
    public final ArrayList<String> errores = new ArrayList<>();

    private final File dat;
    private final AvailList av;
    private final ArrayList<Field> campos;
    private final ArrayList<Indice> indices;
    private BufferedReader in;
    private int linea = 1;            // línea del archivo de origen donde va la lectura
    private char separador = ',';

    private CargaRegistros(File dat, AvailList av, ArrayList<Field> campos, ArrayList<Indice> indices) {
        this.dat = dat;
        this.av = av;
        this.campos = campos;
        this.indices = indices;
    }

    // origen: el .csv o .json; dat: el archivo de datos abierto (para validar sus llaves foráneas)
    public static CargaRegistros cargar(File origen, File dat, AvailList av, ArrayList<Field> campos,
            ArrayList<Indice> indices) {
        CargaRegistros c = new CargaRegistros(dat, av, campos, indices);
        long t0 = System.nanoTime();
        Indice pk = null;
        for (Indice ix : indices) {
            if (ix.primaria) {
                pk = ix;
            }
        }
        try (BufferedReader lector = new BufferedReader(new InputStreamReader(new FileInputStream(origen), StandardCharsets.UTF_8))) {
            c.in = lector;
            c.saltarBom();
            // el .dat queda abierto toda la carga y las llaves foráneas se revisan una sola vez
            // (abrir y cerrar el archivo en cada fila era lo que más tardaba)
            av.iniciarLote("rw");
            LlavesForaneas.iniciarLote(dat, pk);
            if (origen.getName().toLowerCase().endsWith(".json")) {
                c.cargarJson();
            } else {
                c.cargarCsv();
            }
        } catch (IllegalArgumentException ex) {
            c.detenido = ex.getMessage();   // el archivo de origen está mal armado
        } catch (IOException ex) {
            c.detenido = "error al leer o escribir: " + ex.getMessage();
        } finally {
            LlavesForaneas.terminarLote();
            try {
                av.terminarLote();
            } catch (IOException ex) {
                if (c.detenido == null) {
                    c.detenido = "no se pudo cerrar el archivo: " + ex.getMessage();
                }
            }
        }
        c.ms = (System.nanoTime() - t0) / 1e6;
        return c;
    }

    public String resumen(String nombreOrigen) {
        String t = "Archivo: " + nombreOrigen + "\n"
                + "Registros insertados: " + insertados + "\n"
                + "Filas rechazadas: " + rechazados + "\n"
                + "Tiempo: " + String.format("%.2f", ms / 1000) + " s\n";
        if (detenido != null) {
            t += "\nLa carga se detuvo: " + detenido + "\n";
        }
        if (!errores.isEmpty()) {
            t += "\nFilas con error" + (rechazados > errores.size() ? " (las primeras " + errores.size() + ")" : "") + ":\n";
            for (String e : errores) {
                t += "  " + e + "\n";
            }
            if (rechazados > errores.size()) {
                t += "  ... y " + (rechazados - errores.size()) + " más.\n";
            }
        }
        return t;
    }

    // ------------------------------------------------------------ una fila

    // igual que Introducir: valida y escribe; si algo no cuadra, la fila se anota y se sigue
    private void insertarFila(String[] textos, String donde) throws IOException {
        try {
            Registro r = new Registro(campos, textos, 0);   // tipos, longitudes y obligatorios
            LlavesForaneas.validarRegistro(dat, campos, r);
            r.insertar(av, indices);                         // llave repetida, avail list e índices
            insertados++;
        } catch (IllegalArgumentException | IllegalStateException ex) {
            error(donde, ex.getMessage());
        }
    }

    private void error(String donde, String motivo) {
        rechazados++;
        if (errores.size() < MAX_ERRORES) {
            errores.add(donde + ": " + motivo);
        }
    }

    private int posicionCampo(String nombre) {
        for (int i = 0; i < campos.size(); i++) {
            if (campos.get(i).getName().equalsIgnoreCase(nombre.trim())) {
                return i;
            }
        }
        return -1;
    }

    private String[] filaVacia() {
        String[] textos = new String[campos.size()];
        Arrays.fill(textos, "");
        return textos;
    }

    // ------------------------------------------------------------ CSV

    private void cargarCsv() throws IOException {
        // el separador se decide con la primera línea
        in.mark(1 << 16);
        String primera = in.readLine();
        in.reset();
        if (primera == null) {
            throw new IllegalArgumentException("el archivo está vacío.");
        }
        if (primera.indexOf(';') >= 0 && primera.indexOf(',') < 0) {
            separador = ';';
        }

        // encabezado: a qué campo va cada columna
        ArrayList<String> encabezado = leerFilaCsv();
        int[] posicion = new int[encabezado.size()];
        ArrayList<String> desconocidas = new ArrayList<>();
        for (int j = 0; j < encabezado.size(); j++) {
            String nombre = encabezado.get(j).trim();
            posicion[j] = posicionCampo(nombre);
            if (posicion[j] < 0) {
                desconocidas.add("\"" + nombre + "\"");
            }
            for (int k = 0; k < j; k++) {
                if (posicion[j] >= 0 && posicion[k] == posicion[j]) {
                    throw new IllegalArgumentException("la columna \"" + nombre + "\" está repetida en el encabezado. No se cargó nada.");
                }
            }
        }
        if (!desconocidas.isEmpty()) {
            throw new IllegalArgumentException("estas columnas del encabezado no son campos del archivo: "
                    + String.join(", ", desconocidas) + ". No se cargó nada.");
        }

        while (true) {
            int lineaFila = linea;
            ArrayList<String> fila = leerFilaCsv();
            if (fila == null) {
                return;
            }
            if (fila.size() == 1 && fila.get(0).trim().isEmpty()) {
                continue;   // línea en blanco
            }
            if (fila.size() != encabezado.size()) {
                error("Línea " + lineaFila, "tiene " + fila.size() + " valores y el encabezado tiene " + encabezado.size() + ".");
                continue;
            }
            String[] textos = filaVacia();
            for (int j = 0; j < fila.size(); j++) {
                textos[posicion[j]] = fila.get(j);
            }
            insertarFila(textos, "Línea " + lineaFila);
        }
    }

    // Lee una fila del CSV (puede ocupar varias líneas si un valor entre comillas tiene saltos de línea).
    // Devuelve null al final del archivo.
    private ArrayList<String> leerFilaCsv() throws IOException {
        ArrayList<String> valores = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        boolean entreComillas = false;
        boolean leyoAlgo = false;
        int c;
        while ((c = leer()) != -1) {
            leyoAlgo = true;
            if (entreComillas) {
                if (c == '"') {
                    if (mirar() == '"') {
                        leer();
                        actual.append('"');      // "" adentro de comillas es una comilla
                    } else {
                        entreComillas = false;
                    }
                } else {
                    actual.append((char) c);
                }
            } else if (c == '"') {
                entreComillas = true;
            } else if (c == separador) {
                valores.add(actual.toString());
                actual.setLength(0);
            } else if (c == '\n') {
                valores.add(actual.toString());
                return valores;
            } else if (c != '\r') {
                actual.append((char) c);
            }
        }
        if (!leyoAlgo) {
            return null;
        }
        valores.add(actual.toString());
        return valores;
    }

    // ------------------------------------------------------------ JSON

    private void cargarJson() throws IOException {
        int c = siguienteNoBlanco();
        boolean lista = c == '[';
        if (!lista && c != '{') {
            throw formato("se esperaba [ o { al inicio del archivo");
        }
        if (lista) {
            c = siguienteNoBlanco();
        }
        int n = 0;
        while (true) {
            if (lista && c == ']') {
                return;
            }
            if (c == -1) {
                if (lista) {
                    throw formato("falta el ] del final");
                }
                return;
            }
            if (c != '{') {
                throw formato("se esperaba { (un objeto por registro)");
            }
            n++;
            String donde = "Objeto " + n + " (línea " + linea + ")";
            String[] textos = filaVacia();
            String problema = leerObjeto(textos);
            if (problema != null) {
                error(donde, problema);
            } else {
                insertarFila(textos, donde);
            }
            c = siguienteNoBlanco();
            if (c == ',') {
                c = siguienteNoBlanco();
            } else if (lista && c != ']') {
                throw formato("se esperaba , o ] después del objeto " + n);
            }
        }
    }

    // lee un objeto (ya se leyó su "{") y pone sus valores en textos.
    // Devuelve el problema si trae un campo que no existe (la fila se rechaza), o null.
    private String leerObjeto(String[] textos) throws IOException {
        String problema = null;
        int c = siguienteNoBlanco();
        if (c == '}') {
            return null;
        }
        while (true) {
            if (c != '"') {
                throw formato("se esperaba el nombre de un campo entre comillas");
            }
            String nombre = leerCadena();
            if (siguienteNoBlanco() != ':') {
                throw formato("falta : después de \"" + nombre + "\"");
            }
            String valor = leerValor();
            int p = posicionCampo(nombre);
            if (p < 0) {
                if (problema == null) {
                    problema = "el campo \"" + nombre + "\" no existe en el archivo.";
                }
            } else {
                textos[p] = valor == null ? "" : valor;
            }
            c = siguienteNoBlanco();
            if (c == '}') {
                return problema;
            }
            if (c != ',') {
                throw formato("se esperaba , o } dentro del objeto");
            }
            c = siguienteNoBlanco();
        }
    }

    // texto, número, true/false o null (devuelve null)
    private String leerValor() throws IOException {
        int c = siguienteNoBlanco();
        if (c == '"') {
            return leerCadena();
        }
        if (c == '{' || c == '[') {
            throw formato("los valores no pueden ser objetos ni listas");
        }
        if (c == -1) {
            throw formato("el archivo terminó antes de tiempo");
        }
        StringBuilder sb = new StringBuilder();
        sb.append((char) c);
        while (true) {
            int p = mirar();
            if (p == -1 || p == ',' || p == '}' || p == ']' || Character.isWhitespace(p)) {
                break;
            }
            sb.append((char) leer());
        }
        String literal = sb.toString();
        if (literal.equals("null")) {
            return null;
        }
        if (literal.equals("true") || literal.equals("false")) {
            return literal;
        }
        if (!literal.matches("-?[0-9]+(\\.[0-9]+)?([eE][-+]?[0-9]+)?")) {
            throw formato("valor no válido: " + literal);
        }
        return literal;
    }

    // texto entre comillas (ya se leyó la comilla de apertura)
    private String leerCadena() throws IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int c = leer();
            if (c == -1) {
                throw formato("faltan las comillas de cierre de un texto");
            }
            if (c == '"') {
                return sb.toString();
            }
            if (c != '\\') {
                sb.append((char) c);
                continue;
            }
            int e = leer();
            switch (e) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    char[] hex = new char[4];
                    for (int k = 0; k < 4; k++) {
                        int h = leer();
                        if (h == -1) {
                            throw formato("\\u incompleto");
                        }
                        hex[k] = (char) h;
                    }
                    try {
                        sb.append((char) Integer.parseInt(new String(hex), 16));
                    } catch (NumberFormatException ex) {
                        throw formato("\\u" + new String(hex) + " no es válido");
                    }
                    break;
                default:
                    throw formato("escape no válido dentro de un texto");
            }
        }
    }

    private IllegalArgumentException formato(String motivo) {
        return new IllegalArgumentException("el JSON está mal armado en la línea " + linea + ": " + motivo + ".");
    }

    // ------------------------------------------------------------ lectura de caracteres

    private int leer() throws IOException {
        int c = in.read();
        if (c == '\n') {
            linea++;
        }
        return c;
    }

    // el siguiente carácter sin sacarlo
    private int mirar() throws IOException {
        in.mark(1);
        int c = in.read();
        in.reset();
        return c;
    }

    private int siguienteNoBlanco() throws IOException {
        int c = leer();
        while (c != -1 && Character.isWhitespace(c)) {
            c = leer();
        }
        return c;
    }

    // Excel y otros programas ponen al inicio del UTF-8 una marca invisible (BOM): se salta
    private void saltarBom() throws IOException {
        if (mirar() == 0xFEFF) {
            in.read();
        }
    }
}
