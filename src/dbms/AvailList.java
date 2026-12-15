package dbms;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;

public class AvailList {

    /*
    Cómo esta armado el archivo de datos.. y tmb esto es lo que hay que tener en la cabeza

    [ encabezado + metadata ][ bloque ][ bloque ][ bloque ] ...

    el blque es un registro activo o un hueco. arrancan igual los dos
        tamaño (4 bytes) | estado (1 byte) | ...
    y los dos terminan igual
        ... | tamaño otra vez (4 bytes)   <- esto es el "boundary tag"

    Con ese tamaño repetido al final puedo saber qué hay ANTES de un bloque
    sin recorrer todo el archivo entonves, miro los 4 bytes anteriores, ahí está el
    tamaño del bloque de atrás, resto y llego a donde empieza.

    el hueco además guarda, justo después del estado, dos punteros
        tamaño | estado=0 | anterior (4) | siguiente (4) | ...basura... | tamaño
    Así los huecos forman una lista doblemente enlazada dentro del mismo archivo.
    La cabeza de esa lista vive en el encabezado, en el byte 15.
    */

    // dónde están las cosas en el encabezado (antes va: firma 4 + versión 2 + tamaño del encabezado 8)
    private static final int POS_TAM_ENCABEZADO = 6;
    private static final int POS_POLITICA = 14;
    private static final int POS_CABEZA = 15;

    // las tres políticas, el número es el que se guarda en el byte de política del encabezado
    public static final int PRIMER_AJUSTE = 0;
    public static final int MEJOR_AJUSTE = 1;
    public static final int PEOR_AJUSTE = 2;

    // un hueco necesita: tamaño(4) + estado(1) + anterior(4) + siguiente(4) + tamaño final(4) = 17
    // si algo mide menos que eso no puede ser hueco porque no le caben sus propios punteros
    public static final int TAM_MIN_HUECO = 17;

    private static final byte LIBRE = 0;
    private static final byte ACTIVO = 1;
    private static final int NULO = -1;

    private final File archivo;

    public AvailList(File archivo) {
        this.archivo = archivo;
    }

    // un hueco "visto desde afuera": dónde empieza y cuánto mide (con todo y sus bytes de control)
    public static class Hueco {
        public final int offset;
        public final int size;

        public Hueco(int offset, int tamanio) {
            this.offset = offset;
            this.size = tamanio;
        }
    }



    // cuántos bytes ocupa en disco un registro cuyo contenido (solo los campos) mide "bytesCampos"
    // los 9 son: tamaño + estado + tamaño final. Y nunca menos de 17 para que el día que
    // lo borren pueda convertirse en hueco sin problema.
    public static int tamanioBloque(int bytesCampos) {
        return Math.max(9 + bytesCampos, TAM_MIN_HUECO);
    }

    // Guarda un registro y devuelve el offset donde quedó.
    // "cuerpo" son solo los campos ya convertidos a bytes, sin el tamaño ni el estado
    public int guardarRegistro(byte[] cuerpo) throws IOException {
        int necesario = tamanioBloque(cuerpo.length);

        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            Hueco hueco = reservarEn(raf, necesario);

            int offset;
            int tamReal;
            if (hueco != null) {
                // había un hueco donde cabe
                offset = hueco.offset;
                tamReal = hueco.size;
            } else {
                // no hay hueco que sirva, entonces escribo al final del archivo
                offset = (int) raf.length();
                tamReal = necesario;
            }

            escribirBloqueActivo(raf, offset, tamReal, cuerpo);
            sumarContadores(raf, 1, 0);   // un registro activo más
            return offset;
        }
    }

    // Borra un registro, lo convierte en hueco, lo junta con los huecos que tenga pegados
    // y lo mete a la lista. "offset" es donde empieza el registro (el que guardan los índices).
    public void liberar(int offset) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            validarActivo(raf, offset);
            liberarEn(raf, offset, leerInt(raf, offset));
            sumarContadores(raf, -1, 1);   // un activo menos y un eliminado más
        }
    }

    //Modificar: escribe el nuevo contenido del registro que está en "offset" y devuelve dónde quedó.
    //- si cabe en su bloque actual, se escribe en el mismo lugar. Si sobra al menos un hueco mínimo,
    // el bloque se achica y lo que sobra pasa a la avail list; si no, queda como relleno.
    // - si no cabe, se escribe en un hueco (on la política seleccionada o al final, y el espacio viejo pasa a la avail list.
    // Los contadores no cambian: el registro sigue siendo uno solo y activo.
    public int reescribirRegistro(int offset, byte[] cuerpo) throws IOException {
        int necesario = tamanioBloque(cuerpo.length);

        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            validarActivo(raf, offset);
            int tamActual = leerInt(raf, offset);

            if (necesario <= tamActual) {
                // cabe en el mismo lugar
                int sobrante = tamActual - necesario;
                if (sobrante >= TAM_MIN_HUECO) {
                    // el registro se queda con el principio y lo que sobra al final se vuelve hueco
                    escribirBloqueActivo(raf, offset, necesario, cuerpo);
                    liberarEn(raf, offset + necesario, sobrante);//liberarEn lo junta con el bloque de después si también es hueco)
                } else {
                    // sobra muy poquito se queda adentro del registro como relleno
                    escribirBloqueActivo(raf, offset, tamActual, cuerpo);
                }
                return offset;
            }

            // no cabe entonce lo muevo igual que guardarRegistro ya sea en hueco de la lista o final del archivo
            Hueco hueco = reservarEn(raf, necesario);
            int nuevoOffset;
            int tamReal;
            if (hueco != null) {
                nuevoOffset = hueco.offset;
                tamReal = hueco.size;
            } else {
                nuevoOffset = (int) raf.length();
                tamReal = necesario;
            }
            escribirBloqueActivo(raf, nuevoOffset, tamReal, cuerpo);

            // primero se escribe el nuevo y después libero el viejo, así si  falla al escribir
            // el registro original sigue intacto
            liberarEn(raf, offset, tamActual);
            return nuevoOffset;
        }
    }

    // Busca un hueco con la política configurada, lo saca de la lista y lo parte si sobra mucho.
    // Devuelve null si ningún hueco sirve. El que llame debe escribir el bloque enseguida
    // (por eso lo normal es usar guardarRegistro y no este directo).
    public Hueco reservar(int necesario) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            return reservarEn(raf, necesario);
        }
    }

    // todos los huecos en el orden de la lista (para la vista de la avail list)
    public ArrayList<Hueco> listarHuecos() throws IOException {
        ArrayList<Hueco> huecos = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            int maxPasos = maxPasos(raf);
            int pasos = 0;
            int actual = leerInt(raf, POS_CABEZA);
            while (actual != NULO) {
                if (++pasos > maxPasos) {
                    throw new IOException("La avail list está dañada: tiene un ciclo");
                }
                huecos.add(new Hueco(actual, leerInt(raf, actual)));
                actual = leerInt(raf, actual + 9);
            }
        }
        return huecos;
    }

    // suma del tamaño de todos los huecos (el "bytes libres" de las métricas)
    public long bytesLibres() throws IOException {
        long total = 0;
        for (Hueco h : listarHuecos()) {
            total += h.size;
        }
        return total;
    }

    // indicadores de espacio del archivo (para la vista "Espacio del archivo")
    public static class Espacio {
        public long tamanioTotal;      // bytes de todo el archivo
        public long encabezado;        // encabezado + metadatos (donde empiezan los registros)
        public int activos;            // registros activos encontrados al recorrer el archivo
        public long bytesActivos;      // lo que ocupan en disco (con tamaño, estado, relleno y tamaño final)
        public int huecos;             // huecos en la avail list
        public long bytesLibres;       // suma de los huecos de la avail list
        public long huecoMayor;

        // lo que hay después del encabezado: registros activos + huecos
        public long areaRegistros() {
            return tamanioTotal - encabezado;
        }

        // porcentaje del área de registros que está en huecos
        public double fragmentacion() {
            long area = areaRegistros();
            return area <= 0 ? 0 : 100.0 * bytesLibres / area;
        }
    }

    // recorre todos los bloques una vez (con el archivo abierto una sola vez) y suma la avail list
    public Espacio medirEspacio() throws IOException {
        Espacio e = new Espacio();
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            e.tamanioTotal = raf.length();
            e.encabezado = inicioRegistros(raf);
            long pos = e.encabezado;
            while (pos < e.tamanioTotal) {
                int tam = leerInt(raf, pos);
                if (tam < TAM_MIN_HUECO || pos + tam > e.tamanioTotal) {
                    throw new IOException("El archivo está dañado: bloque inválido en " + pos);
                }
                if (leerByte(raf, pos + 4) == ACTIVO) {
                    e.activos++;
                    e.bytesActivos += tam;
                }
                pos += tam;
            }
        }
        for (Hueco h : listarHuecos()) {
            e.huecos++;
            e.bytesLibres += h.size;
            e.huecoMayor = Math.max(e.huecoMayor, h.size);
        }
        return e;
    }

    public int getPolitica() throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            return leerByte(raf, POS_POLITICA);
        }
    }

    public void setPolitica(int politica) throws IOException {
        if (politica < PRIMER_AJUSTE || politica > PEOR_AJUSTE) {
            throw new IllegalArgumentException("Política inválida: " + politica);
        }
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            raf.seek(POS_POLITICA);
            raf.writeByte(politica);
        }
    }
    
    public int getCantidadRegistros() throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            FileChannel fc = raf.getChannel();
            ByteBuffer bb = ByteBuffer.allocate(4);
            fc.read(bb, 19);
            return bb.position(0).getInt();
        }
    }
    
    public int getCantidadEliminados() throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "rw")) {
            FileChannel fc = raf.getChannel();
            ByteBuffer bb = ByteBuffer.allocate(4);
            fc.read(bb, 23);
            return bb.position(0).getInt();
        }
    }

    // ================= lectura de bloques (para Registro) =================

    // offset donde empieza el primer bloque (justo después del encabezado/metadata)
    public long inicioRegistros() throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            return inicioRegistros(raf);
        }
    }

    public long longitudArchivo() {
        return archivo.length();
    }

    // tamaño total del bloque (activo o hueco) que empieza en offset; sirve para saltar al siguiente bloque
    public int tamanioBloqueEn(int offset) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            int tam = leerInt(raf, offset);
            if (tam < TAM_MIN_HUECO || (long) offset + tam > raf.length()) {
                throw new IOException("El archivo está dañado: bloque inválido en " + offset);
            }
            return tam;
        }
    }

    public boolean esActivo(int offset) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            return leerByte(raf, offset + 4) == ACTIVO;
        }
    }

    // Devuelve los bytes de los campos del registro (sin tamaño, estado ni boundary tag).
    // Puede traer ceros de relleno al final; los campos se parsean en orden y el relleno se ignora.
    public byte[] leerCuerpo(int offset) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            if (offset < inicioRegistros(raf) || offset + 9L > raf.length()) {
                throw new IllegalArgumentException("El offset " + offset + " no está dentro de los registros del archivo");
            }
            int tam = leerInt(raf, offset);
            if (tam < TAM_MIN_HUECO || (long) offset + tam > raf.length()) {
                throw new IOException("El archivo está dañado: bloque inválido en " + offset);
            }
            if (leerByte(raf, offset + 4) != ACTIVO) {
                throw new IllegalArgumentException("El registro en " + offset + " está eliminado");
            }
            byte[] cuerpo = new byte[tam - 9];
            raf.seek(offset + 5);
            raf.readFully(cuerpo);
            return cuerpo;
        }
    }

    private Hueco reservarEn(RandomAccessFile raf, int necesario) throws IOException {
        Hueco elegido = elegirHueco(raf, necesario);
        if (elegido == null) {
            return null;
        }

        // lo saco de la lista porque ya no va a ser hueco (o va a ser uno más chico, nuevo)
        quitarDeLista(raf, elegido.offset);

        int sobrante = elegido.size - necesario;
        if (sobrante >= TAM_MIN_HUECO) {
            // sobra suficiente, el registro se queda con el principio y lo que queda
            // al final sigue siendo un hueco, pero nuevo y más chiquito
            int offsetSobrante = elegido.offset + necesario;
            escribirHueco(raf, offsetSobrante, sobrante);
            insertarAlInicio(raf, offsetSobrante);
            return new Hueco(elegido.offset, necesario);
        }

        // sobra muy poquito (menos de 17): no alcanza para un hueco, así que ese sobrante
        // se queda adentro del registro como relleno y el registro ocupa todo el hueco
        return new Hueco(elegido.offset, elegido.size);
    }

    // Recorro la lista y me quedo con el hueco que pida la política.
    private Hueco elegirHueco(RandomAccessFile raf, int necesario) throws IOException {
        int politica = leerByte(raf, POS_POLITICA);
        int maxPasos = maxPasos(raf);
        int pasos = 0;

        Hueco elegido = null;
        int actual = leerInt(raf, POS_CABEZA);

        while (actual != NULO) {
            if (++pasos > maxPasos) {
                throw new IOException("La avail list está dañada: tiene un ciclo");
            }

            int tam = leerInt(raf, actual);

            if (tam >= necesario) {
                if (politica == PEOR_AJUSTE) {
                    // peor ajuste: me quedo con el más grande de todos
                    if (elegido == null || tam > elegido.size) {
                        elegido = new Hueco(actual, tam);
                    }
                } else if (politica == MEJOR_AJUSTE) {
                    // mejor ajuste: el más chico donde todavía cabe
                    if (elegido == null || tam < elegido.size) {
                        elegido = new Hueco(actual, tam);
                    }
                } else {
                    // primer ajuste: el primero que cabe y listo, no sigo buscando
                    return new Hueco(actual, tam);
                }
            }

            actual = leerInt(raf, actual + 9);
        }

        return elegido;
    }

    // este  metodo se asegura  de que en offset empiece de verdad un registro activo
    private void validarActivo(RandomAccessFile raf, int offset) throws IOException {
        if (offset < inicioRegistros(raf) || offset >= raf.length()) {
            throw new IllegalArgumentException("El offset " + offset + " no está dentro de los registros del archivo");
        }
        if (leerByte(raf, offset + 4) != ACTIVO) {
            throw new IllegalArgumentException("El registro en " + offset + " ya estaba eliminado");
        }
    }

    // Convierte en hueco el espacio [inicio, inicio + tam), lo junta con los huecos que tenga
    // pegadostanto antes y después y lo mete a la lista.
    private void liberarEn(RandomAccessFile raf, int inicio, int tam) throws IOException {
        long inicioRegistros = inicioRegistros(raf);

        // 1. miro el bloque que viene justo despues de este
        long fin = (long) inicio + tam;
        if (fin < raf.length() && leerByte(raf, fin + 4) == LIBRE) {
            // es un hueco: lo saco de la lista y me lo "como" sumando su tamaño
            int tamSiguiente = leerInt(raf, fin);
            quitarDeLista(raf, (int) fin);
            tam += tamSiguiente;
        }

        // 2) miro el bloque que está justo ANTES (acá sirve el tamaño repetido al final)
        if (inicio > inicioRegistros) {
            int tamAnterior = leerInt(raf, inicio - 4);
            int inicioAnterior = inicio - tamAnterior;
            if (tamAnterior < TAM_MIN_HUECO || inicioAnterior < inicioRegistros) {
                //validaciones de tamanios
                throw new IOException("El archivo está dañado: el bloque anterior a " + inicio + " no tiene un tamaño válido");
            }
            if (leerByte(raf, inicioAnterior + 4) == LIBRE) {
                quitarDeLista(raf, inicioAnterior);
                inicio = inicioAnterior;
                tam += tamAnterior;
            }
        }

        // ya tengo el hueco final (puede ser más grande que el original si se fusionó)
        escribirHueco(raf, inicio, tam);
        insertarAlInicio(raf, inicio);
    }

    // suma o resta, con negativos a los contadores de registros activos y eliminados del encabezado
    private void sumarContadores(RandomAccessFile raf, int activos, int eliminados) throws IOException {
        FileChannel fc = raf.getChannel();
        ByteBuffer bb = ByteBuffer.allocate(8);
        fc.read(bb, 19);
        int active_recs = bb.position(0).getInt() + activos;
        int deleted_recs = bb.getInt() + eliminados;
        bb.rewind();
        bb.putInt(active_recs);
        bb.putInt(deleted_recs);
        fc.write(bb.flip(), 19);
    }

    // Saca un hueco de la lista arreglando los punteros de sus vecinos.
    // Por eso la lista es doble: con "anterior" no hace falta recorrerla desde el inicio.
    private void quitarDeLista(RandomAccessFile raf, int offset) throws IOException {
        int anterior = leerInt(raf, offset + 5);
        int siguiente = leerInt(raf, offset + 9);

        if (anterior == NULO) {
            // era el primero de la lista, entonces la cabeza pasa a ser su siguiente
            escribirInt(raf, POS_CABEZA, siguiente);
        } else {
            escribirInt(raf, anterior + 9, siguiente);
        }

        if (siguiente != NULO) {
            escribirInt(raf, siguiente + 5, anterior);
        }
    }

    // Meto un hueco al principio de la lista asi no se recorre nada.
    private void insertarAlInicio(RandomAccessFile raf, int offset) throws IOException {
        int cabezaVieja = leerInt(raf, POS_CABEZA);

        escribirInt(raf, offset + 5, NULO);
        escribirInt(raf, offset + 9, cabezaVieja);

        if (cabezaVieja != NULO) {
            escribirInt(raf, cabezaVieja + 5, offset);
        }

        escribirInt(raf, POS_CABEZA, offset);
    }

    // Escribe la estructura de un hueco: tamaño, estado libre, punteros vacíos y tamaño final.
    // Los punteros reales los pone insertarAlInicio.
    private void escribirHueco(RandomAccessFile raf, int offset, int tam) throws IOException {
        escribirInt(raf, offset, tam);
        raf.seek(offset + 4);
        raf.writeByte(LIBRE);
        escribirInt(raf, offset + 5, NULO);
        escribirInt(raf, offset + 9, NULO);
        escribirInt(raf, offset + tam - 4, tam);
        
    }

    // Arma el bloque completo en memoria y lo escribe de una vez
    // El arreglo nuevo viene lleno de ceros, así que si el bloque es más grande que el registro, el relleno ya queda en cero sin hacer nada.
    private void escribirBloqueActivo(RandomAccessFile raf, int offset, int tamBloque, byte[] cuerpo) throws IOException {
        if (9 + cuerpo.length > tamBloque) {
            throw new IllegalArgumentException("El registro no cabe en el bloque");
        }
        ByteBuffer bloque = ByteBuffer.allocate(tamBloque);
        bloque.putInt(tamBloque);
        bloque.put(ACTIVO);
        bloque.put(cuerpo);
        bloque.putInt(tamBloque - 4, tamBloque);

        raf.seek(offset);
        raf.write(bloque.array());
 
    }

    // los registros empiezan donde termina el encabezado, y ese dato se guardó en el byte 6
    // se guardó como "tamaño total menos 6", por eso se sum6 6 acá
    private long inicioRegistros(RandomAccessFile raf) throws IOException {
        raf.seek(POS_TAM_ENCABEZADO);
        return raf.readLong() + POS_TAM_ENCABEZADO;
    }

    // si la lista está bien nunca puede tener más huecos que bloques mínimos caben en el archivo,
    // así que si paso de ese número es porque se armó un ciclo (archivo dañado) y corto
    private int maxPasos(RandomAccessFile raf) throws IOException {
        return (int) (raf.length() / TAM_MIN_HUECO) + 1;
    }

    private int leerInt(RandomAccessFile raf, long posicion) throws IOException {
        raf.seek(posicion);
        return raf.readInt();
    }

    private byte leerByte(RandomAccessFile raf, long posicion) throws IOException {
        raf.seek(posicion);
        return raf.readByte();
    }

    private void escribirInt(RandomAccessFile raf, long posicion, int valor) throws IOException {
        raf.seek(posicion);
        raf.writeInt(valor);
    }
    
}