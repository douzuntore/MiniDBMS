package dbms.Arbol;

import dbms.FieldClasses.BoolField;
import dbms.FieldClasses.DateField;
import dbms.FieldClasses.DecimalField;
import dbms.FieldClasses.Field;
import dbms.FieldClasses.IntField;
import dbms.FieldClasses.TextField;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Llave de un árbol B: bytes ordenables + offset del registro en el archivo de datos.
 *
 * Los bytes se comparan SIN signo (0..255) y en big-endian, por eso los números se
 * codifican en valorABytes() de forma que el orden de los bytes sea el orden del valor.
 *
 * Índice único:     bytes = valor                 -> compara solo el valor
 * Índice no único:  bytes = valor + offset (4 b)  -> cada entrada es única
 */
public class Key implements Comparable<Key> {

    byte[] key;
    int offset;

    public Key(byte[] key) {
        this(key, -1);
    }

    public Key(byte[] key, int offset) {
        this.key = key;
        this.offset = offset;
    }

    public byte[] getBytes() {
        return key;
    }

    public int getOffset() {
        return offset;
    }

    public void setOffset(int offset) {
        this.offset = offset;
    }

    @Override
    public int compareTo(Key o) {
        int n = Math.min(key.length, o.key.length);
        for (int i = 0; i < n; i++) {
            int a = key[i] & 0xFF;// sin signo
            int b = o.key[i] & 0xFF;
            if (a != b) {
                return a < b ? -1 : 1;
            }
        }
        // si un arreglo es prefijo del otro, el más corto es el menor
        return Integer.compare(key.length, o.key.length);
    }

    // ---------------------------------------------------------------- fábrica

    public static Key crear(Object valor, Field campo, int offset, boolean unico) {
        byte[] v = valorABytes(valor, campo);
        if (unico) {
            return new Key(v, offset);
        }
        ByteBuffer bb = ByteBuffer.allocate(v.length + 4);
        bb.put(v);
        bb.putInt(offset);
        return new Key(bb.array(), offset);
    }

    public static byte[] valorABytes(Object valor, Field campo) {
        if (valor == null) {
            throw new IllegalArgumentException("No se puede indexar un valor vacío");
        }
        if (campo instanceof IntField) {
            // voltear el bit de signo hace que negativos < positivos con comparación sin signo
            return ByteBuffer.allocate(4).putInt(((Integer) valor) ^ Integer.MIN_VALUE).array();
        }
        if (campo instanceof DecimalField) {
            long bits = Double.doubleToLongBits((Double) valor);
            bits = (bits < 0) ? ~bits : (bits ^ Long.MIN_VALUE);
            return ByteBuffer.allocate(8).putLong(bits).array();
        }
        if (campo instanceof BoolField) {
            return new byte[]{(byte) (((Boolean) valor) ? 1 : 0)};
        }
        if (campo instanceof DateField) {
            LocalDate d = (LocalDate) valor;
            return ByteBuffer.allocate(4)
                    .putShort((short) d.getYear())
                    .put((byte) d.getMonthValue())
                    .put((byte) d.getDayOfMonth())
                    .array();
        }
        if (campo instanceof TextField) {
            byte[] s = ((String) valor).getBytes(StandardCharsets.UTF_8);
            byte[] r = new byte[s.length + 1];   // terminador 0 para que "AB"+offset no se mezcle con "ABC"
            System.arraycopy(s, 0, r, 0, s.length);
            return r;
        }
        throw new IllegalArgumentException("Tipo de campo no indexable");
    }
}
