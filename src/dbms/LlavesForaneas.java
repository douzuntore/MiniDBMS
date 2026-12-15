package dbms;

import dbms.FieldClasses.Field;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

public class LlavesForaneas {

    /*

    Una llave foránea dice: "el campo X de ESTE archivo tiene que apuntar a una llave primaria que
    exista en OTRO archivo". Ejemplo: Reservas.VueloID apunta a la llave primaria de Vuelos.

    Hay cuatro cosas que resolver:
      1. Guardar esa declaración (qué campo apunta a qué archivo).
      2. Al introducir o modificar un registro: el valor tiene que existir en el archivo de destino.
      3. Al borrar un registro: nadie lo puede estar usando como llave foránea.
      4. No dejar borrar ni cambiar la llave primaria de la que dependen otros archivos.

    La declaración la guardo en un archivo compañero, "<archivo>.fk", para no tocar el formato del .dat
    (el enunciado dice que la metadata puede vivir en un archivo compañero si el equipo lo documenta).
    Todos los archivos están en la misma carpeta, así que a los demás los busco por su nombre.

    Siempre se valida contra el indice de la llave primaria del archivo de destino, nunca leyendo
    todos sus registros. Cada método sabe explicarse con un mensaje claro cuando algo falla:
      - IllegalArgumentException: el dato está mal (el usuario lo puede corregir).
      - IllegalStateException: no se puede validar (por ejemplo falta el archivo de destino).
    */

    private static final String[] TIPOS = {"Entero", "Texto", "Fecha", "Decimal", "Booleano"};
    private static final int MAGIA = 0x464B3031;   // "FK01" en ASCII, para reconocer mi archivo

    // una declaración: el campo "campo" de este archivo apunta a la llave primaria "campoDestino" de "archivoDestino"
    public static class Referencia {
        public final String campo;
        public final String archivoDestino;   // nombre sin extensión, por ejemplo "Vuelos"
        public final String campoDestino;     // nombre de la llave primaria del destino cuando se definió

        public Referencia(String campo, String archivoDestino, String campoDestino) {
            this.campo = campo;
            this.archivoDestino = archivoDestino;
            this.campoDestino = campoDestino;
        }

        // para mostrar en la interfaz
        public String descripcion() {
            return archivoDestino + "." + campoDestino;
        }
    }

    // el archivo de destino ya abierto: sus campos y el índice de su llave primaria en memoria
    private static class Destino {
        File dat;
        ArrayList<Field> campos;
        Indice pk;
        long datModificado;
        long arbolModificado;
    }

    // Cargar el árbol del destino cuesta, así que lo dejo guardado y solo lo recargo si el archivo cambió.
    // Sirve mucho cuando se cargan miles de registros seguidos.
    private static final HashMap<String, Destino> cache = new HashMap<>();

    public static void limpiarCache() {
        cache.clear();
    }

    // Lote (Cargar registros): mientras dura nadie más toca los archivos, así que el .fk se lee una
    // sola vez y cada destino se revisa una sola vez; después cada fila solo busca su valor en el árbol.
    // loteDat == null: no hay lote.
    private static File loteDat = null;
    private static ArrayList<Referencia> loteReferencias = null;
    private static Indice lotePkPropio = null;   // índice en memoria de la llave primaria del archivo que se carga
    private static final HashMap<String, Destino> loteDestinos = new HashMap<>();

    // pkPropio: por si una llave foránea apunta al mismo archivo; sus filas nuevas solo están en ese índice
    public static void iniciarLote(File dat, Indice pkPropio) throws IOException {
        terminarLote();
        loteReferencias = cargar(dat);
        lotePkPropio = pkPropio;
        loteDat = dat;
    }

    public static void terminarLote() {
        loteDat = null;
        loteReferencias = null;
        lotePkPropio = null;
        loteDestinos.clear();
    }

  
    // 1. guardar y leer las declaraciones
  

    public static ArrayList<Referencia> cargar(File dat) throws IOException {
        return leerFk(archivoFk(dat));
    }

    public static void guardar(File dat, ArrayList<Referencia> lista) throws IOException {
        File fk = archivoFk(dat);

        // si ya no queda ninguna, borro el archivo para no dejar basura
        if (lista.isEmpty()) {
            Files.deleteIfExists(fk.toPath());
            return;
        }

        // escribo primero en un temporal y después lo cambio por el original, así si algo falla
        // a la mitad no pierdo lo que ya estaba guardado
        File temporal = new File(fk.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temporal)))) {
            out.writeInt(MAGIA);
            out.writeInt(lista.size());
            for (Referencia r : lista) {
                out.writeUTF(r.campo);
                out.writeUTF(r.archivoDestino);
                out.writeUTF(r.campoDestino);
            }
        }
        Files.move(temporal.toPath(), fk.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static ArrayList<Referencia> leerFk(File fk) throws IOException {
        ArrayList<Referencia> lista = new ArrayList<>();
        if (!fk.exists()) {
            return lista;      // sin archivo = sin llaves foráneas
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(fk)))) {
            if (in.readInt() != MAGIA) {
                throw new IOException("El archivo " + fk.getName() + " no es de llaves foráneas o está dañado");
            }
            int n = in.readInt();
            if (n < 0 || n > 1000) {
                throw new IOException("El archivo " + fk.getName() + " está dañado");
            }
            for (int i = 0; i < n; i++) {
                lista.add(new Referencia(in.readUTF(), in.readUTF(), in.readUTF()));
            }
        } catch (EOFException ex) {
            throw new IOException("El archivo " + fk.getName() + " está dañado (se cortó antes de tiempo)");
        }
        return lista;
    }

 
    // 2. definir y quitar (esto es lo que usan los botones de la pestaña Campos)


    // Declara que "nombreCampo" apunta a la llave primaria de "archivoDestino".
    // Si algo no cuadra tira IllegalArgumentException con el motivo.
    public static void definir(File dat, ArrayList<Field> campos, String nombreCampo, String archivoDestino) throws IOException {
        int ci = posicion(campos, nombreCampo);
        if (ci < 0) {
            throw new IllegalArgumentException("El campo \"" + nombreCampo + "\" no existe.");
        }

        for (Referencia r : cargar(dat)) {
            if (r.campo.equalsIgnoreCase(nombreCampo)) {
                throw new IllegalArgumentException("El campo \"" + nombreCampo + "\" ya es llave foránea hacia "
                        + r.descripcion() + ". Quitá esa llave foránea primero.");
            }
        }

        // abro el archivo de destino y miro su llave primaria (que siempre es el primer campo)
        File datDestino = archivoDat(dat, archivoDestino);
        if (!datDestino.exists()) {
            throw new IllegalArgumentException("No existe el archivo \"" + archivoDestino + "\" en esta carpeta.");
        }
        ArrayList<Field> camposDestino = camposDe(datDestino);
        if (camposDestino.isEmpty()) {
            throw new IllegalArgumentException("\"" + archivoDestino + "\" todavía no tiene campos ni llave primaria.");
        }
        Field pkDestino = camposDestino.get(0);
        Referencia candidata = new Referencia(nombreCampo, archivoDestino, pkDestino.getName());

        // los dos tienen que ser del mismo tipo, si no nunca podrían coincidir
        int tipoOrigen = campos.get(ci).getFieldType();
        if (tipoOrigen != pkDestino.getFieldType()) {
            throw new IllegalArgumentException("El campo \"" + nombreCampo + "\" es de tipo " + TIPOS[tipoOrigen]
                    + " y la llave primaria de \"" + archivoDestino + "\" (" + pkDestino.getName() + ") es de tipo "
                    + TIPOS[pkDestino.getFieldType()] + ". Tienen que ser del mismo tipo.");
        }

        // si el archivo ya tiene registros, tienen que cumplir la regla desde antes de declararla
        verificarDatosExistentes(dat, campos, ci, candidata);

        ArrayList<Referencia> lista = cargar(dat);
        lista.add(candidata);
        guardar(dat, lista);
        limpiarCache();
    }

    public static void quitar(File dat, String nombreCampo) throws IOException {
        ArrayList<Referencia> lista = cargar(dat);
        boolean quitada = lista.removeIf(r -> r.campo.equalsIgnoreCase(nombreCampo));
        if (!quitada) {
            throw new IllegalArgumentException("El campo \"" + nombreCampo + "\" no es llave foránea.");
        }
        guardar(dat, lista);
    }

    // recorro los registros que ya existen (de a uno, sin cargarlos todos) y busco el primero que no cumpla
    private static void verificarDatosExistentes(File dat, ArrayList<Field> campos, int ci, Referencia ref) throws IOException {
        Destino destino = abrirDestino(dat, ref);
        AvailList av = new AvailList(dat);
        for (int off = Registro.primerActivo(av); off != -1; off = Registro.siguienteActivo(av, off)) {
            Registro r = Registro.leer(av, campos, off);
            Object valor = r.get(ci);
            if (valor != null && destino.pk.buscar(valor) == null) {
                throw new IllegalArgumentException("No se puede crear la llave foránea: el registro con "
                        + campos.get(0).getName() + " = " + r.get(0) + " tiene " + ref.campo + " = " + valor
                        + ", que no existe en \"" + ref.archivoDestino + "\".");
            }
        }
    }

  
    // 3. validar al introducir o modificar un registro
   
    // Se llama justo antes de guardar el registro. Si algún valor apunta a algo que no existe, lo rechaza.
    public static void validarRegistro(File dat, ArrayList<Field> campos, Registro r) throws IOException {
        boolean enLote = loteDat != null && loteDat.equals(dat);
        ArrayList<Referencia> referencias = enLote ? loteReferencias : cargar(dat);
        for (Referencia ref : referencias) {
            int ci = posicion(campos, ref.campo);
            if (ci < 0) {
                throw new IllegalStateException("La llave foránea apunta al campo \"" + ref.campo + "\", que ya no existe.");
            }

            Object valor = r.get(ci);
            if (valor == null) {
                continue;      // campo vacío (era opcional): no hay nada que comprobar
            }

            // apunta al mismo archivo que se está cargando: se busca en su índice en memoria,
            // que ya tiene las filas cargadas antes que esta
            if (enLote && lotePkPropio != null
                    && archivoDat(dat, ref.archivoDestino).getAbsoluteFile().equals(dat.getAbsoluteFile())) {
                if (!lotePkPropio.nombre.equals(ref.campoDestino)) {
                    throw new IllegalStateException("La llave primaria de \"" + ref.archivoDestino + "\" ahora es \""
                            + lotePkPropio.nombre + "\", pero la llave foránea apuntaba a \"" + ref.campoDestino
                            + "\". Hay que volver a definirla.");
                }
                if (lotePkPropio.buscar(valor) == null) {
                    throw new IllegalArgumentException("El valor \"" + valor + "\" del campo \"" + ref.campo
                            + "\" no existe en \"" + ref.archivoDestino + "\" (" + ref.campoDestino
                            + "). Primero tiene que existir ese registro en \"" + ref.archivoDestino + "\".");
                }
                continue;
            }

            Destino destino = enLote ? loteDestinos.get(ref.archivoDestino) : null;
            if (destino == null) {
                destino = abrirDestino(dat, ref);
                if (enLote) {
                    loteDestinos.put(ref.archivoDestino, destino);
                }
            }
            if (destino.pk.buscar(valor) == null) {
                throw new IllegalArgumentException("El valor \"" + valor + "\" del campo \"" + ref.campo
                        + "\" no existe en \"" + ref.archivoDestino + "\" (" + ref.campoDestino
                        + "). Primero tiene que existir ese registro en \"" + ref.archivoDestino + "\".");
            }
        }
    }

    // Abre el archivo de destino y deja listo el índice de su llave primaria.
    private static Destino abrirDestino(File dat, Referencia ref) throws IOException {
        File datDestino = archivoDat(dat, ref.archivoDestino);
        String donde = "La llave foránea \"" + ref.campo + "\" necesita el archivo \"" + ref.archivoDestino + "\"";

        // el enunciado pide rechazar con un mensaje claro si el archivo referenciado no está
        if (!datDestino.exists()) {
            throw new IllegalStateException(donde + ", pero no se encuentra en " + datDestino.getParent()
                    + ". Ponelo en la misma carpeta para poder validar.");
        }
        if (!Functions.isFileValid(datDestino)) {
            throw new IllegalStateException(donde + ", pero no es un archivo válido (dañado o de otra versión).");
        }

        File arbol = archivoArbol(datDestino, 0);
        String clave = datDestino.getAbsolutePath();
        Destino d = cache.get(clave);
        if (d != null && d.datModificado == datDestino.lastModified() && d.arbolModificado == arbol.lastModified()) {
            return d;      // no cambió nada desde la última vez: reutilizo lo que ya tenía en memoria
        }

        d = new Destino();
        d.dat = datDestino;
        d.campos = camposDe(datDestino);
        if (d.campos.isEmpty()) {
            // se volvió a crear el archivo de destino (nace sin campos)
            throw new IllegalStateException("\"" + ref.archivoDestino + "\" ya no tiene llave primaria"
                    + " (la llave foránea apuntaba a \"" + ref.campoDestino + "\"). Hay que volver a definirla.");
        }
        Field pk = d.campos.get(0);
        if (!pk.getName().equals(ref.campoDestino)) {
            throw new IllegalStateException("La llave primaria de \"" + ref.archivoDestino + "\" ahora es \""
                    + pk.getName() + "\", pero la llave foránea apuntaba a \"" + ref.campoDestino
                    + "\". Hay que volver a definirla.");
        }

        // cargo el árbol de la llave primaria; el orden real lo trae el propio archivo del árbol
        AvailList av = new AvailList(datDestino);
        d.pk = new Indice(pk.getName(), 0, pk, true, true, Indice.ORDEN, arbol);
        boolean reconstruir = !arbol.exists();
        if (!reconstruir) {
            try {
                d.pk.cargar();
            } catch (IOException ex) {
                reconstruir = true;
            }
        }
        // si el árbol no existe, está dañado o tiene distinta cantidad de llaves que registros activos,
        // no me puedo fiar: lo armo de nuevo leyendo el archivo de datos (solo en memoria, no lo guardo)
        if (reconstruir || d.pk.arbol.getCantidad() != av.getCantidadRegistros()) {
            d.pk = new Indice(pk.getName(), 0, pk, true, true, Indice.ORDEN, arbol);
            ArrayList<Indice> uno = new ArrayList<>();
            uno.add(d.pk);
            Registro.reconstruirIndices(av, d.campos, uno);
        }

        d.datModificado = datDestino.lastModified();
        d.arbolModificado = arbol.lastModified();
        cache.put(clave, d);
        return d;
    }

 
    // 4. validar al borrar un registro
   

    // Se llama antes de borrar. Si algún registro de otro archivo apunta a este, no deja borrarlo.
    public static void validarBorrado(File dat, ArrayList<Field> campos, Registro r) throws IOException {
        validarSinReferencias(dat, campos, r, "borrar el registro");
    }

    // Se llama antes de modificar un registro cuando cambia su llave primaria si algún registro de
    // otro archivo apunta a la llave vieja, quedaría apuntando a algo que ya no existe.
    // "r" es el registro como está guardado ahora con la llave vieja.
    public static void validarCambioLlave(File dat, ArrayList<Field> campos, Registro r) throws IOException {
        validarSinReferencias(dat, campos, r, "cambiar la llave primaria del registro");
    }

    // la misma revisión para borrar y para cambiar la llave, el string accion solo cambia el mensaje
    private static void validarSinReferencias(File dat, ArrayList<Field> campos, Registro r, String accion) throws IOException {
        Object valorPk = r.get(0);      // lo que otros archivos pueden estar usando es mi llave primaria
        String miNombre = nombreBase(dat);

        // busco, entre todos los .fk de la carpeta, los que apuntan a mi archivo
        for (File fk : archivosFk(dat)) {
            String origen = nombreBase(fk);
            for (Referencia ref : leerFk(fk)) {
                if (!ref.archivoDestino.equalsIgnoreCase(miNombre)) {
                    continue;
                }
                File datOrigen = archivoDat(dat, origen);
                if (!datOrigen.exists()) {
                    continue;     // el archivo que me referenciaba ya no está: no puede tener registros
                }

                int[] uso = contarUsos(dat, datOrigen, ref.campo, valorPk);
                if (uso[0] > 0) {
                    String cuantos = uso[1] == 1 ? "por " + uso[0] + " registro(s)" : "por al menos 1 registro";
                    throw new IllegalArgumentException("No se puede " + accion + " con " + campos.get(0).getName()
                            + " = " + valorPk + ": está referenciado " + cuantos + " de \"" + origen
                            + "\" (campo " + ref.campo + "). Borrá o cambiá esos registros primero.");
                }
            }
        }
    }

    // Devuelve {cuántos, exacto}. Si el campo tiene índice uso el árbol (cuenta exacta);
    // si no, recorro el archivo registro por registro y me detengo apenas encuentro uno.
    private static int[] contarUsos(File datActual, File datOrigen, String nombreCampo, Object valor) throws IOException {
        if (!Functions.isFileValid(datOrigen)) {
            throw new IllegalStateException("No puedo comprobar si \"" + nombreBase(datOrigen)
                    + "\" usa este registro porque no es un archivo válido (dañado o de otra versión).");
        }
        ArrayList<Field> campos = camposDe(datOrigen);
        int ci = posicion(campos, nombreCampo);
        if (ci < 0) {
            return new int[]{0, 1};
        }
        AvailList av = new AvailList(datOrigen);

        // si el archivo que me referencia es el mismo que tengo abierto, su índice en disco puede estar
        // desactualizado (hay cambios sin guardar), así que en ese caso no lo uso
        boolean mismoArchivo = datOrigen.getAbsoluteFile().equals(datActual.getAbsoluteFile());
        Field campo = campos.get(ci);
        File arbol = archivoArbol(datOrigen, ci);

        if (!mismoArchivo && (ci == 0 || campo.isIndexable()) && arbol.exists()) {
            try {
                // el índice puede ser único (llave primaria o campo marcado como único) o no único:
                // tiene que coincidir con cómo se guardaron las llaves en el árbol
                Indice ix = new Indice(campo.getName(), ci, campo, ci == 0 || campo.isUnico(), ci == 0, Indice.ORDEN, arbol);
                ix.cargar();
                if (ix.arbol.getCantidad() == av.getCantidadRegistros()) {
                    int n = ix.unico ? (ix.buscar(valor) != null ? 1 : 0) : ix.buscarTodos(valor).size();
                    return new int[]{n, 1};
                }
            } catch (IOException ex) {
                // el árbol no sirve: sigo con el recorrido normal
            }
        }

        for (int off = Registro.primerActivo(av); off != -1; off = Registro.siguienteActivo(av, off)) {
            if (Objects.equals(Registro.leer(av, campos, off).get(ci), valor)) {
                return new int[]{1, 0};
            }
        }
        return new int[]{0, 1};
    }

 
    // 5. proteger los campos de los que dependen las llaves foráneas
  

    // Archivos que apuntan a la llave primaria de este, escritos como "Reservas.VueloID".
    public static ArrayList<String> quienMeReferencia(File dat) throws IOException {
        ArrayList<String> quienes = new ArrayList<>();
        String miNombre = nombreBase(dat);
        for (File fk : archivosFk(dat)) {
            for (Referencia ref : leerFk(fk)) {
                if (ref.archivoDestino.equalsIgnoreCase(miNombre)) {
                    quienes.add(nombreBase(fk) + "." + ref.campo);
                }
            }
        }
        return quienes;
    }

    // Para el botón de borrar campo. Devuelve el motivo si no se puede, o null si se puede.
    public static String motivoNoBorrarCampo(File dat, String nombreCampo) throws IOException {
        for (Referencia ref : cargar(dat)) {
            if (ref.campo.equalsIgnoreCase(nombreCampo)) {
                return "El campo \"" + nombreCampo + "\" es llave foránea hacia " + ref.descripcion()
                        + ". Quitá la llave foránea antes de borrarlo.";
            }
        }
        return null;
    }

    // Para "Hacer llave primaria" y para cambiar el tipo de la llave primaria: si otros archivos
    // dependen de ella, cambiarla los rompe. Devuelve el motivo, o null si se puede.
    public static String motivoNoCambiarLlave(File dat) throws IOException {
        ArrayList<String> quienes = quienMeReferencia(dat);
        if (quienes.isEmpty()) {
            return null;
        }
        return "La llave primaria de este archivo la usan otras llaves foráneas: " + String.join(", ", quienes)
                + ". Quitá esas llaves foráneas antes de cambiarla.";
    }

    // Si renombran un campo hay que actualizar las declaraciones que lo mencionan, que guardan el nombre.
    public static void renombrarCampo(File dat, String viejo, String nuevo) throws IOException {
        String miNombre = nombreBase(dat);

        // las mías (el campo que apunta a otro archivo)
        ArrayList<Referencia> propias = cargar(dat);
        boolean cambioPropias = false;
        for (int i = 0; i < propias.size(); i++) {
            Referencia r = propias.get(i);
            if (r.campo.equalsIgnoreCase(viejo)) {
                propias.set(i, new Referencia(nuevo, r.archivoDestino, r.campoDestino));
                cambioPropias = true;
            }
        }
        if (cambioPropias) {
            guardar(dat, propias);
        }

        // las de otros archivos que apuntan a este campo (si era mi llave primaria)
        for (File fk : archivosFk(dat)) {
            ArrayList<Referencia> lista = leerFk(fk);
            boolean cambio = false;
            for (int i = 0; i < lista.size(); i++) {
                Referencia r = lista.get(i);
                if (r.archivoDestino.equalsIgnoreCase(miNombre) && r.campoDestino.equalsIgnoreCase(viejo)) {
                    lista.set(i, new Referencia(r.campo, r.archivoDestino, nuevo));
                    cambio = true;
                }
            }
            if (cambio) {
                guardar(new File(fk.getParentFile(), nombreBase(fk) + ".dat"), lista);
            }
        }
        limpiarCache();
    }

  
    // ayudas pequeñas


    private static ArrayList<Field> camposDe(File dat) throws IOException {
        if (!Functions.isFileValid(dat)) {
            throw new IllegalArgumentException("El archivo \"" + nombreBase(dat) + "\" no es válido (dañado o de otra versión).");
        }
        return new ArrayList<>(List.of(Functions.getFieldsFromMetadata(dat)));
    }

    private static int posicion(ArrayList<Field> campos, String nombre) {
        for (int i = 0; i < campos.size(); i++) {
            if (campos.get(i).getName().equalsIgnoreCase(nombre)) {
                return i;
            }
        }
        return -1;
    }

    // "Reservas.dat" o "Reservas.fk" -> "Reservas"
    private static String nombreBase(File f) {
        String n = f.getName();
        int punto = n.indexOf('.');
        return punto < 0 ? n : n.substring(0, punto);
    }

    private static File carpeta(File dat) {
        return dat.getAbsoluteFile().getParentFile();
    }

    private static File archivoFk(File dat) {
        return new File(carpeta(dat), nombreBase(dat) + ".fk");
    }

    private static File archivoDat(File dat, String nombre) {
        return new File(carpeta(dat), nombre + ".dat");
    }

    // el árbol del campo en la posición "pos": Nombre.iN.arbol (igual que usa el resto del programa)
    private static File archivoArbol(File dat, int pos) {
        return new File(carpeta(dat), nombreBase(dat) + ".i" + pos + ".arbol");
    }

    // todos los archivos .fk de la carpeta
    private static File[] archivosFk(File dat) {
        File[] fks = carpeta(dat).listFiles((dir, nombre) -> nombre.endsWith(".fk"));
        return fks == null ? new File[0] : fks;
    }
}