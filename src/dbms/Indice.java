package dbms;

import dbms.Arbol.BTree;
import dbms.Arbol.Key;
import dbms.FieldClasses.Field;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

/** Un índice: un campo + su árbol B en memoria + su archivo de índice. */
public class Indice {

    // Orden por defecto de los árboles B (tiene que ser par y >= 4: 4, 6, 8...).
    // Cada índice guarda SU orden en la metadata de su campo (Field.getOrdenIndice); este número es el
    // que recibe un campo nuevo. Para cambiar el orden de un índice que ya existe: Archivo > Orden de un
    // índice (cambia el número en la metadata y reconstruye el árbol leyendo el archivo de datos).
    // Al abrir un archivo, si el orden del .arbol no es el de la metadata, el índice se reconstruye.
    public static final int ORDEN = 6;

    public final String nombre;
    public final int campo;          // posición del campo dentro de la lista de campos
    public final Field field;
    public final boolean unico;
    public final boolean primaria;
    public final int orden;
    public final File archivo;
    public BTree arbol;

    public Indice(String nombre, int campo, Field field, boolean unico, boolean primaria, int orden, File archivo) {
        this.nombre = nombre;
        this.campo = campo;
        this.field = field;
        this.unico = unico;
        this.primaria = primaria;
        this.orden = orden;
        this.archivo = archivo;
        this.arbol = new BTree(orden);
    }

    public Key llave(Object valor, int offset) {
        return Key.crear(valor, field, offset, unico);
    }

    // índice único: la llave con su offset, o null
    public Key buscar(Object valor) {
        return arbol.buscar(llave(valor, 0));
    }

    public ArrayList<Key> buscarRango(Object desde, Object hasta) {
    return arbol.rango(Key.crear(desde, field, 0, unico),
                       Key.crear(hasta, field, Integer.MAX_VALUE, unico));
    }

    // índice no único: todas las entradas con ese valor (un rango sobre el valor)
    public ArrayList<Key> buscarTodos(Object valor) {
        return arbol.rango(Key.crear(valor, field, 0, false),
                Key.crear(valor, field, Integer.MAX_VALUE, false));
    }

    public void vaciar() {
        arbol = new BTree(orden);
    }

    public void guardar() throws IOException {
        arbol.guardar(archivo);
    }

    public void cargar() throws IOException {
        arbol = BTree.cargar(archivo);
    }
}
