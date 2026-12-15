package dbms;

import dbms.Arbol.BTree;
import dbms.Arbol.Key;
import dbms.FieldClasses.Field;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

/** Un índice: un campo + su árbol B en memoria + su archivo de índice. */
public class Indice {

    // Orden de TODOS los árboles B (tiene que ser par y >= 4: 4, 6, 8...).
    // Para cambiarlo basta con cambiar este número: al abrir un archivo, si el orden guardado
    // en su .arbol es distinto, el índice se reconstruye con el orden nuevo.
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
