package dbms;

import dbms.Arbol.Key;
import dbms.FieldClasses.BoolField;
import dbms.FieldClasses.DateField;
import dbms.FieldClasses.DecimalField;
import dbms.FieldClasses.Field;
import dbms.FieldClasses.IntField;
import dbms.FieldClasses.TextField;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Objects;

/**
 * Un registro de longitud variable. NO tiene nada de interfaz gráfica: la GUI le pasa textos
 * y si algo es inválido lanza IllegalArgumentException con un mensaje listo para mostrar.
 *
 * Formato del cuerpo (lo que va entre "estado" y el boundary tag del bloque), por cada campo, en orden:
 *   1 byte: 0 = vacío, 1 = hay valor  y si hay valor:
 *     Entero: 4 bytes
 *     Decimal: 8 bytes (double)
 *     Booleano: 1 byte (0/1)
 *     Fecha: día (1) + mes (1) + año (short, 2)
 *     Texto : largo en bytes UTF-8 (short sin signo, 2) + bytes
 * El bloque completo lo arma AvailList: [tamaño 4][estado 1][cuerpo][relleno][tamaño 4]
 *
 * Valores en memoria: Integer, Double, Boolean, LocalDate, String, o null (vacío).
 * Los valores vacíos no se indexan.
 */
public class Registro {

       //marcas de registro si es valido o no
    private static final byte VACIO = 0;
    private static final byte PRESENTE = 1;

    private final ArrayList<Field> campos;//son los campos de la metadata
    private final ArrayList<Object> datos = new ArrayList<>();//los valores que tiene el registro
    private int offset = -1; // posicion temporar del registro(se modifica al insertar)

    // ------------------------------------------------------------------ construcción

    // Construye y valida un registro a partir de lo que escribió el usuario un texto por camp. 
    public Registro(ArrayList<Field> campos, String[] textos, int posPrimaria) { 
        if (campos == null || textos == null || campos.size() != textos.length) {//revisa que sea un texto por campo
            throw new IllegalArgumentException("La cantidad de valores no coincide con la cantidad de campos.");
        }
        this.campos = campos;
        for (int i = 0; i < campos.size(); i++) {//convierte cada texto al tipo de su campo
            datos.add(convertir(campos.get(i), textos[i], i == posPrimaria)); // la llave primaria es el campo 0
        }
    }

    private Registro(ArrayList<Field> campos) {//para crear un regisitro sin valores par llenarlo desdeBytes cuand se lee el archivo
        this.campos = campos;
    }

    // ------------------------------------------------------------------ validación y conversión

    /**
     * Texto -> valor. Si el texto está vacío:
     *  - llave primaria: error siempre (nunca se usa valor por defecto);
     *  - campo opcional: queda vacío (null);
     *  - campo obligatorio: usa el valor por defecto si el campo tiene uno,  si no marca error.
     */
    private static Object convertir(Field f, String texto, boolean esPrimaria) { // convierte el texto segun su tipo de camo
        String t = texto == null ? "" : texto.trim();
        if (t.isEmpty()) {
            if (esPrimaria) {
                throw new IllegalArgumentException("La llave primaria \"" + f.getName() + "\" no puede estar vacía.");
            }
            if (f.isOpcional()) {
                return null;
            }
            if (tieneDefecto(f)) {
                return valorPorDefecto(f);
            }
            throw new IllegalArgumentException("El campo \"" + f.getName() + "\" es obligatorio.");
        }
        return parsear(f, t);//si el texto no esta vacio se convierte al tipo segun el campo
    }

    //saber si un campo tiene valor por defecot
    private static boolean tieneDefecto(Field f) {
        return !f.has_dft();
    }

    // Texto no vacío -> valor del tipo del campo sirve también para buscar por llave en la GUI.
    public static Object parsear(Field f, String texto) {
        String t = texto == null ? "" : texto.trim();
        if (t.isEmpty()) {
            throw new IllegalArgumentException("El campo \"" + f.getName() + "\" está vacío.");
        }
        String nombre = f.getName();//daro solo para los mensajes de error
        try {
            if (f instanceof IntField) {
                return Integer.valueOf(t);
            }
            if (f instanceof DecimalField) {
                double d = Double.parseDouble(t.replace(',', '.'));//solo por si el usuario escribe , o .
                if (Double.isNaN(d) || Double.isInfinite(d)) {// valida si si no es una indeterminacion o un numero nfiniteo
                    throw new NumberFormatException();
                }
                return d;
            }
            if (f instanceof BoolField) {
                String b = t.toLowerCase();
                if (b.equals("1") || b.equals("true") || b.equals("si") || b.equals("sí")) {
                    return Boolean.TRUE;
                }
                if (b.equals("0") || b.equals("false") || b.equals("no")) {
                    return Boolean.FALSE;
                }
                throw new IllegalArgumentException("\"" + nombre + "\" debe ser 1/0, true/false o sí/no.");
            }
            if (f instanceof DateField) {
                String[] p = t.split("[/\\-|]");//separa usando / , - , | 
                if (p.length != 3) {//que tenga si o si dia,mes,anio
                    throw new IllegalArgumentException("\"" + nombre + "\" debe tener formato dd/mm/aaaa o aaaa-mm-dd.");
                }
                int d = Integer.parseInt(p[0].trim());//dia
                int m = Integer.parseInt(p[1].trim());//mes
                int y = Integer.parseInt(p[2].trim());//anio
                if (p[0].trim().length() == 4) {
                    // aaaa-mm-dd (como vienen los archivos CSV/JSON y como se exporta)
                    y = Integer.parseInt(p[0].trim());
                    d = Integer.parseInt(p[2].trim());
                }
                if (y < 1900 || y > 9999) {
                    throw new IllegalArgumentException("\"" + nombre + "\": el año debe estar entre 1900 y 9999.");
                }
                return LocalDate.of(y, m, d); // arma la fehca y si no existe lanza una exception
            }
            if (f instanceof TextField) {
                int max = ((TextField) f).getMax_size() - Short.MIN_VALUE; // se guarda con desplazamiento
                int bytes = t.getBytes(StandardCharsets.UTF_8).length;
                if (bytes > max) {
                    throw new IllegalArgumentException("\"" + nombre + "\" mide " + bytes
                            + " bytes y el máximo es " + max + ".");
                }
                return t;
            }
        } catch (NumberFormatException e) {
            if (f instanceof IntField) {
                throw new IllegalArgumentException("\"" + nombre + "\" debe ser un número entero.");
            }
            if (f instanceof DateField) {
                throw new IllegalArgumentException("\"" + nombre + "\" debe tener formato dd/mm/aaaa o aaaa-mm-dd con números.");
            }
            throw new IllegalArgumentException("\"" + nombre + "\" debe ser un número decimal.");
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("\"" + nombre + "\": esa fecha no existe.");
        }
        throw new IllegalArgumentException("Tipo de campo desconocido en \"" + nombre + "\".");
    }

    private static Object valorPorDefecto(Field f) { // devuelve el valor por defecto del camo con el tipo de daro que le corresponde
        if (f instanceof IntField int_f) {
            return int_f.getDft_data();
        }
        if (f instanceof DecimalField dec_f) {
            return dec_f.getDft_data();
        }
        if (f instanceof BoolField bool_f) {
            return bool_f.getDft_data() == 1;
        }
        if (f instanceof TextField txt_f) {
            return txt_f.getDft_data();
        }
        DateField date_f = (DateField) f;
        return LocalDate.of(date_f.getYear() - Short.MIN_VALUE, date_f.getMonth(), date_f.getDay()); //arma la fecha; el año se guarda con desplazamiento y por eso se le resta Short.MIN_VALUE
    }

    // ------------------------------------------------------------------ bytes

    private int tamanioCuerpo() { // calcula los bytes que va a ocupar el cuerpo del registro
        int total = 0;
        for (Object v : datos) {
            total += 1;
            if (v == null) {
                continue;
            }
            if (v instanceof Integer) {
                total += 4;
            } else if (v instanceof Double) {
                total += 8;
            } else if (v instanceof Boolean) {
                total += 1;
            } else if (v instanceof LocalDate) {
                total += 4; // dia(1) , mes(1), anio(2,short)
            } else {
                total += 2 + ((String) v).getBytes(StandardCharsets.UTF_8).length; // 2 del largo + bytes del string
            }
        }
        return total;
    }

    //convierte los datos a bytes(para escribirlo), solo los dartos, el tamnio y demas se encarga la availist
    public byte[] aBytes() {
        ByteBuffer bb = ByteBuffer.allocate(tamanioCuerpo());
        for (Object v : datos) {
            if (v == null) {
                bb.put(VACIO);
                continue;
            }
            bb.put(PRESENTE);
            if (v instanceof Integer) {
                bb.putInt((Integer) v);
            } else if (v instanceof Double) {
                bb.putDouble((Double) v);
            } else if (v instanceof Boolean) {
                bb.put((byte) (((Boolean) v) ? 1 : 0));
            } else if (v instanceof LocalDate) {
                LocalDate d = (LocalDate) v;
                bb.put((byte) d.getDayOfMonth());
                bb.put((byte) d.getMonthValue());
                bb.putShort((short) d.getYear());
            } else {
                byte[] s = ((String) v).getBytes(StandardCharsets.UTF_8);
                bb.putShort((short) s.length);//el tamanio
                bb.put(s);//el string
            }
        }
        return bb.array();
    }

    //crea el registro leyendo los bytes extraidos  del archivo
    public static Registro desdeBytes(ArrayList<Field> campos, byte[] cuerpo) {
        Registro r = new Registro(campos);
        ByteBuffer bb = ByteBuffer.wrap(cuerpo);
        try {
            for (Field f : campos) {
                byte marca = bb.get();
                if (marca == VACIO) {
                    r.datos.add(null);
                    continue;
                }
                if (marca != PRESENTE) {
                    throw new IllegalStateException("marca inválida");
                }
                if (f instanceof IntField) {
                    r.datos.add(bb.getInt());
                } else if (f instanceof DecimalField) {
                    r.datos.add(bb.getDouble());
                } else if (f instanceof BoolField) {
                    r.datos.add(bb.get() == 1);
                } else if (f instanceof DateField) {
                    int d = bb.get();
                    int m = bb.get();
                    int y = bb.getShort();
                    r.datos.add(LocalDate.of(y, m, d));
                } else {
                    int largo = bb.getShort() & 0xFFFF; // 2 bytes del largo y  & 0xFFFF lo lee sin signo (hasta 65535)
                    byte[] s = new byte[largo];
                    bb.get(s);
                    r.datos.add(new String(s, StandardCharsets.UTF_8));//convertirlo a string y agregarlo
                }
            }
        } catch (BufferUnderflowException | DateTimeException | IllegalStateException e) {
            throw new IllegalStateException("El registro está dañado y no se pudo leer.");
        }
        return r;
    }

    // ------------------------------------------------------------------ acceso

    public Object get(int i) {
        return datos.get(i);
    }

    public int getOffset() {
        return offset;
    }

    // Un texto por campo, listo para mostrar en una tabla si es vacío = "". 
    public String[] comoTextos() {
        String[] s = new String[datos.size()];
        for (int i = 0; i < s.length; i++) {
            s[i] = formatear(datos.get(i));
        }
        return s;
    }

    //convierte un valor a texto para mostrarlo
    private static String formatear(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof Boolean) {
            return ((Boolean) v) ? "Sí" : "No";
        }
        if (v instanceof LocalDate) {
            LocalDate d = (LocalDate) v;
            return String.format("%02d/%02d/%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
        }
        return String.valueOf(v);
    }

    // ------------------------------------------------------------------ operaciones

    /**
     * Introducir: valida valor unicos, escribe el bloque (hueco de la avail list o final del archivo)
     * e inserta la llave en TODOS los índices y devuelve el offset donde quedó
     * @throws IllegalArgumentException llave primaria/única repetida o vacía 
     */
    public int insertar(AvailList av, ArrayList<Indice> indices) throws IOException {
        for (Indice ix : indices) {//revisaer cada indice
            Object v = datos.get(ix.campo);
            if (v == null) {
                if (ix.primaria) {
                    throw new IllegalArgumentException("La llave primaria no puede estar vacía.");
                }
                continue;
            }
            if (ix.unico && ix.buscar(v) != null) {//busca si existe en el arbol
                throw new IllegalArgumentException("Ya existe un registro con "
                        + ix.field.getName() + " = " + formatear(v) + "."); // muestra que campo y que valor se repite
            }
        }

        int off = av.guardarRegistro(aBytes());//la availist escirbe el registro en el hueco y devuelve su offset
        try {//si falla al insertar indices deshace los cambios
            for (Indice ix : indices) {//agrega la llave del registro en cada indice
                Object v = datos.get(ix.campo);
                if (v != null) {
                    ix.arbol.insert(ix.llave(v, off));//inserta al arbol la llave
                }
            }
        } catch (RuntimeException e) {
            av.liberar(off); // si falla ingresar un indice elimina el registro escrito
            throw e;
        }
        this.offset = off;
        return off;
    }

    /**
     * Modificar: this trae los valores nuevos ya validados por el constructor y viejo es el
     * registro que está guardado ahora (leído con leer(), así trae su offset).
     *  1. valida que los índices únicos incluyendo la llave primaria no queden repetidos;
     *  2. AvailList lo reescribe en el mismo lugar si alcanza, o lo mueve si no ;
     *  3. actualiza todos los índices:
     *      si el valor cambió: se borra la llave vieja y se inserta la nueva;
     *      si el valor es igual pero el registro se movió: en un índice único solo se actualiza
     *      el offset; en uno no único el offset es parte de la llave, así que se borra y se inserta.
     * Devuelve el offset donde quedó.
   
     */
    public int modificar(AvailList av, ArrayList<Indice> indices, Registro viejo) throws IOException {
        for (Indice ix : indices) {//validar indices
            Object v = datos.get(ix.campo);
            if (v == null) {
                if (ix.primaria) {
                    throw new IllegalArgumentException("La llave primaria no puede estar vacía.");
                }
                continue;
            }
            // si el valor no cambió, la llave que encuentra es la del mismo registro: no es repetida
            if (ix.unico && !Objects.equals(v, viejo.datos.get(ix.campo)) && ix.buscar(v) != null) {
                throw new IllegalArgumentException("Ya existe un registro con "
                        + ix.field.getName() + " = " + formatear(v) + ".");
            }
        }

        int off = av.reescribirRegistro(viejo.offset, aBytes()); // lo escribe en el mismo lugar si alcanza y sino lo mueve a un hueco o al final

        for (Indice ix : indices) {//acctualiza los indices
            Object antes = viejo.datos.get(ix.campo);
            Object ahora = datos.get(ix.campo);
            boolean mismoValor = Objects.equals(antes, ahora);
            if (mismoValor && off == viejo.offset) {
                continue;// para este índice no cambió nada
            }
            if (mismoValor && ix.unico && ahora != null) { // mismo valor pero el registro se movio
                ix.arbol.actualizarOffset(ix.llave(ahora, off), off);//solo cambia el offset guardado en la llave
                continue;
            }
            if (antes != null) {//si habia un valor antes
                ix.arbol.delete(ix.llave(antes, viejo.offset));//se borra la llave vieja 
            }
            if (ahora != null) {//si hay un valor ahora
                ix.arbol.insert(ix.llave(ahora, off));//se inserta la llalve nueva
            }
        }
        this.offset = off;
        return off; // devuelve el offset si no se movio
    }

    // Lee el registro activo que empieza en offset. 
    public static Registro leer(AvailList av, ArrayList<Field> campos, int offset) throws IOException {
        Registro r = desdeBytes(campos, av.leerCuerpo(offset));
        r.offset = offset;
        return r;//devuelve el registro
    }

    /**
     * Borrar: quita sus llaves de todos los índices y envía su espacio a la avail list
     * (que lo fusiona con los huecos vecinos). Devuelve el registro borrado.
     * (Aquí va luego la validación de integridad referencial: no borrar si alguien lo referencia.)
     */
    public static Registro eliminar(AvailList av, ArrayList<Field> campos, ArrayList<Indice> indices, int offset) throws IOException {
        Registro r = leer(av, campos, offset); // valida que sea un registro activo
        for (Indice ix : indices) {//recorre cada indice
            Object v = r.datos.get(ix.campo);
            if (v != null) {
                ix.arbol.delete(ix.llave(v, offset));
            }
        }
        av.liberar(offset);//marca el bloqeu como hueco
        return r;//devuelve el rrn 
    }

    // ------------------------------------------------------------------ recorrido secuencial (listar / buscar sin índice)

    public static int primerActivo(AvailList av) throws IOException {//devuelve el offset del primer registro activo
        return avanzar(av, av.inicioRegistros());
    }

    public static int siguienteActivo(AvailList av, int offset) throws IOException {//devuelce el offset del siguiente archivo
        return avanzar(av, (long) offset + av.tamanioBloqueEn(offset));
    }

        //salra los huecos hasta encontrrar un registro activo
    private static int avanzar(AvailList av, long pos) throws IOException {
        long fin = av.longitudArchivo();
        while (pos < fin) {
            if (av.esActivo((int) pos)) {
                return (int) pos;
            }
            pos += av.tamanioBloqueEn((int) pos);
        }
        return -1; // no hay más
    }

    // ------------------------------------------------------------------ buscar (con y sin índice)
    
    // Las dos devuelven los offsets de los registros encontrados (la tabla los lee una página a la vez).
    //   búsqueda exacta: valor, con desde y hasta en null
    //   búsqueda por rango: desde y hasta (entran los dos extremos), con valor en null
    // La GUI hace las dos cuando el campo tiene índice, para comparar sus métricas.

    // Con el índice: baja por el árbol B y lee cada registro que encontró
    public static ArrayList<Integer> buscarConIndice(AvailList av, ArrayList<Field> campos, Indice ix,
            Object valor, Object desde, Object hasta) throws IOException {
        ix.arbol.resetMetricas();// después se pregunta ix.arbol.getNodosVisitados() one el contador en 0 de nodos visitados
        ArrayList<Key> llaves = new ArrayList<>();//las llaves que encuentre
        if (desde != null) {
            llaves = ix.buscarRango(desde, hasta);//baja al inicio del rango y recorre en orden hasta eel final
        } else if (ix.unico) {
            Key k = ix.buscar(valor);//busqueda excata
            if (k != null) {
                llaves.add(k);
            }
        } else { //busqueda exacra en un indece no unico
            llaves = ix.buscarTodos(valor);
        }

        ArrayList<Integer> offsets = new ArrayList<>();//offset de los registros encontrados
        av.iniciarLote("r");   // el .dat queda abierto mientras se leen los registros
        try {
            for (Key k : llaves) {
                leer(av, campos, k.getOffset());   // se lee cada registro encontrado (no se guarda)
                offsets.add(k.getOffset());
            }
        } finally { // cierra el archivo auqnue haya error
            av.terminarLote();
        }
        return offsets;
    }

    // Sin índice: recorre el archivo completo leyendo TODOS los registros activos. 
    public static ArrayList<Integer> buscarSecuencial(AvailList av, ArrayList<Field> campos, int ci,
            Object valor, Object desde, Object hasta) throws IOException {
        Field campo = campos.get(ci);
        // el rango se compara igual que en el árbol (con los bytes de la llave), así las dos
        // búsquedas ordenan los valores de la misma forma
        Key kDesde = null;
        Key kHasta = null;
        if (desde != null) {
            kDesde = new Key(Key.valorABytes(desde, campo));//convierte el inicio(linea de abajo final) a los bytes que se comparan
            kHasta = new Key(Key.valorABytes(hasta, campo));
        }

        ArrayList<Integer> offsets = new ArrayList<>();
        av.iniciarLote("r");   // el .dat queda abierto mientras se recorre
        try {
            for (int off = primerActivo(av); off != -1; off = siguienteActivo(av, off)) {//recorre todos los registros
                Object v = leer(av, campos, off).get(ci);
                boolean coincide;
                if (kDesde == null) {//busqueda exacta
                    coincide = Objects.equals(v, valor);
                } else if (v == null) {//busqueda por rando y el campo esta vacio
                    coincide = false;// un campo vacío no entra en ningún rango
                } else {//busqueda por rando y tiene un valor
                    Key k = new Key(Key.valorABytes(v, campo));
                    coincide = k.compareTo(kDesde) >= 0 && k.compareTo(kHasta) <= 0;
                }
                if (coincide) {
                    offsets.add(off);//guarda el offset
                }
            }
        } finally {
            av.terminarLote();
        }
        return offsets;
    }

    // Opción "Reconstruir índices" vacía los árboles y los rellena leyendo el archivo de datos. 
    public static void reconstruirIndices(AvailList av, ArrayList<Field> campos,
            ArrayList<Indice> indices) throws IOException {
        for (Indice ix : indices) {
            ix.vaciar();
        }
        av.iniciarLote("r");// se lee todo el archivo queda abierto hasta terminar
        try {
            int off = primerActivo(av);
            while (off != -1) {
                Registro r = leer(av, campos, off);
                for (Indice ix : indices) {
                    Object v = r.datos.get(ix.campo);//valor del cmpo de ese indice
                    if (v != null) {//si no esta vacio
                        ix.arbol.insert(ix.llave(v, off));//inserta la llave con el offset actual
                    }
                }
                off = siguienteActivo(av, off);//pasa al sigueinte archivo
            }
        } finally {
            av.terminarLote();//cierra el archivo
        }
    }

    /**
     * Verificar integridad hace que cada llave de cada índice tiene que apuntar a un registro ACTIVO que tenga
     * ese mismo valor, y cada registro activo con valor en el campo tiene que tener su llave (se cuentan).
     * Devuelve los problemas encontrados como maximo 20; vacía = los índices están bien.
     * leidos[0] termina con cuántos registros se leyeron del disco.
     */
    public static ArrayList<String> verificarIndices(AvailList av, ArrayList<Field> campos,
            ArrayList<Indice> indices, int[] leidos) throws IOException {//leido dwvuelve cuantos registros se leyeron
        ArrayList<String> problemas = new ArrayList<>();
        int[] conValor = new int[indices.size()];//por cada indice cauntos registros activos tiene
        av.iniciarLote("r");   // se lee todo el archivo: queda abierto hasta terminar
        try {
            // 1. un recorrido: cuántos registros activos tienen valor en el campo de cada índice
            for (int off = primerActivo(av); off != -1; off = siguienteActivo(av, off)) {
                Registro r = leer(av, campos, off);
                leidos[0]++;
                for (int i = 0; i < indices.size(); i++) {
                    if (r.datos.get(indices.get(i).campo) != null) {
                        conValor[i]++;//ese indic ebe tener una llave para el registo 
                    }
                }
            }
            // 2. cada llave de cada índice el registro de su offset tiene que estar activo y tener ese valor
            for (int i = 0; i < indices.size(); i++) {//por cad indice
                Indice ix = indices.get(i);
                ArrayList<Key> llaves = ix.arbol.todas();//todas las llaves
                if (llaves.size() != conValor[i]) { //si la cantidad de llave sno coinside con la de registros con valor
                    agregarProblema(problemas, "Índice " + ix.nombre + ": tiene " + llaves.size() + " llaves y hay "
                            + conValor[i] + " registros activos con valor en ese campo.");
                }
                for (Key k : llaves) {
                    int off = k.getOffset();//offset al que apunta
                    try {
                        if (!av.esActivo(off)) {//validacion qu sea una registro existente
                            agregarProblema(problemas, "Índice " + ix.nombre + ": una llave apunta al offset " + off
                                    + ", que no es un registro activo.");
                            continue;
                        }
                        Object v = leer(av, campos, off).get(ix.campo);//lee registro y toma el valor
                        leidos[0]++;
                        if (v == null || ix.llave(v, off).compareTo(k) != 0) {//el registor no teien valor o su llave no es igual a del indice
                            agregarProblema(problemas, "Índice " + ix.nombre + ": una llave apunta al offset " + off
                                    + ", pero ese registro tiene " + ix.field.getName() + " = " + formatear(v) + ".");
                        }
                    } catch (IOException | RuntimeException e) { 
                        agregarProblema(problemas, "Índice " + ix.nombre + ": una llave apunta al offset " + off
                                + ", que no es el inicio de un registro.");
                    }
                }
            }
        } finally {
            av.terminarLote();//cierra el archiv
        }
        return problemas;
    }

        //solo agrega un problema segun el texto que s eande
    private static void agregarProblema(ArrayList<String> problemas, String problema) {
        if (problemas.size() < 20) {
            problemas.add(problema);
        } else if (problemas.size() == 20) {
            problemas.add("... y más");
        }
    }

    /**
     * Arma un índice nuevo leyendo el archivo de datos registro por registro (para crear un índice
     * en un archivo que ya tiene registros). Si el índice es único y hay valores repetidos, devuelve
     * cuáles son (máximo 20) y el índice queda incompleto: el que llama no lo debe usar.
     * Si devuelve la lista vacía, el índice quedó completo.
     */
    public static ArrayList<String> construirIndice(AvailList av, ArrayList<Field> campos, Indice ix) throws IOException {
        ArrayList<String> repetidos = new ArrayList<>();
        ix.vaciar();
        av.iniciarLote("r");   // se lee todo el archivo: queda abierto hasta terminar
        try {
            int off = primerActivo(av);
            while (off != -1) {
                Registro r = leer(av, campos, off);
                Object v = r.datos.get(ix.campo);
                // insert devuelve false si la llave ya estaba (solo pasa en un índice único)
                if (v != null && !ix.arbol.insert(ix.llave(v, off))) {//si tiene un valor inserta su llave, si es fall agrega a repetidos
                    if (repetidos.size() == 20) {
                        repetidos.add("... y más");
                        break;
                    }
                    repetidos.add(campos.get(0).getName() + " = " + formatear(r.datos.get(0))
                            + "  repite  " + ix.field.getName() + " = " + formatear(v));
                }
                off = siguienteActivo(av, off);
            }
        } finally {
            av.terminarLote();//cerrar archivo
        }
        return repetidos;
    }
}
