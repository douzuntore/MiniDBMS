package dbms.Arbol;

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
import java.nio.file.StandardCopyOption;// opción REPLACE_EXISTING para reemplazar el archivo si ya existe
import java.util.ArrayList;

/**
 * Árbol B en memoria con inserción proactiva (split al bajar), búsqueda, rango,
 * eliminación completa, actualización de offset y persistencia en su archivo de índice.
 *
 * IMPORTANTE: el orden debe ser PAR y >= 4 (4, 6, 8). Con split proactivo un orden impar
 * no puede cumplir el mínimo de llaves en el nodo derecho.
 *
 * Formato del archivo de índice (big-endian):
 *   [int MAGIC][int orden][int cantidad de llaves]
 *   luego los nodos en preorden:
 *   nodo = [boolean esHoja][int n] n * ( [int largoLlave][bytes llave][int offset] ) + (si no es hoja) n+1 nodos hijos
 */
public class BTree {

    private static final int MAGIC = 0x4D424954; // "MBIT" firma al inicio del archivo

    private int nodesVisited = 0; //para la métrica de nodos visitados
    private int count = 0; //cantidad de llaves del árbol

    
    class BNode {

        ArrayList<Key> keys = new ArrayList<>();
        ArrayList<BNode> children;
        int t;

        int search_pos = 0;//posición que deja la última búsqueda

        BNode(int t, boolean is_leaf) {
            this.t = t;
            this.children = (is_leaf ? null : new ArrayList<BNode>());
        }

        int max_keys() {
            return t - 1;
        }

        int min_keys() {
            return t / 2 - 1;
        }

        void searchInNode(Key k) { // search_pos = primera llave >= k
            search_pos = 0;
            while (search_pos < keys.size() && k.compareTo(keys.get(search_pos)) > 0) {
                search_pos++;
            }
        }

        BNode search(Key k) {
            nodesVisited++;
            searchInNode(k);
            if (search_pos < keys.size() && keys.get(search_pos).compareTo(k) == 0) {
                return this;
            }
            if (children == null) {
                return null;
            }
            return children.get(search_pos).search(k);
        }

        void insertNotFull(Key k) {
            nodesVisited++;   // la métrica cuenta también los nodos que se recorren al insertar
            searchInNode(k);
            if (children == null) {
                keys.add(search_pos, k);
            } else {
                if (children.get(search_pos).keys.size() == max_keys()) {
                    split(search_pos);
                    if (k.compareTo(keys.get(search_pos)) > 0) {
                        search_pos++;
                    }
                }
                children.get(search_pos).insertNotFull(k);
            }
        }

        void split(int child_pos) {
            BNode child = children.get(child_pos);
            BNode new_child = new BNode(t, child.children == null);

            int median = max_keys() / 2;

            for (int i = min_keys() - 1; i >= 0; i--) {
                Key successor_key = child.keys.remove(median + i + 1);
                new_child.keys.add(0, successor_key);
            }

            if (child.children != null) {
                for (int i = min_keys(); i >= 0; i--) {
                    BNode successor_child = child.children.remove(median + i + 1);
                    new_child.children.add(0, successor_child);
                }
            }

            children.add(child_pos + 1, new_child);
            Key promoted_key = child.keys.remove(median);
            keys.add(child_pos, promoted_key);
        }

        // FIX: el separador con el hermano izquierdo es keys[child_pos - 1] (antes usaba child_pos)
        void lendLeft(int child_pos) {
            BNode child = children.get(child_pos);
            BNode left = children.get(child_pos - 1);

            child.keys.add(0, keys.remove(child_pos - 1));
            keys.add(child_pos - 1, left.keys.remove(left.keys.size() - 1));

            if (child.children != null) {
                child.children.add(0, left.children.remove(left.children.size() - 1));
            }
        }

        void lendRight(int child_pos) {
            BNode child = children.get(child_pos);
            BNode right = children.get(child_pos + 1);

            child.keys.add(keys.remove(child_pos));
            keys.add(child_pos, right.keys.remove(0));

            if (child.children != null) {
                child.children.add(right.children.remove(0));
            }
        }

        // FIX: antes borraba mientras recorría por índice (saltaba llaves) y metía el nodo derecho como hijo
        void merge(int child_pos) {
            BNode child = children.get(child_pos);
            BNode right = children.get(child_pos + 1);

            child.keys.add(keys.remove(child_pos));
            child.keys.addAll(right.keys);
            if (child.children != null) {
                child.children.addAll(right.children);
            }
            children.remove(child_pos + 1);
        }

        // devuelve la posición del hijo donde debe continuar el descenso
        int takeOutOfMin(int child_pos) {
            if (child_pos > 0 && children.get(child_pos - 1).keys.size() > min_keys()) {
                lendLeft(child_pos);
                return child_pos;
            }
            if (child_pos < keys.size() && children.get(child_pos + 1).keys.size() > min_keys()) {
                lendRight(child_pos);
                return child_pos;
            }
            if (child_pos < keys.size()) {
                merge(child_pos);
                return child_pos;
            }
            merge(child_pos - 1);
            return child_pos - 1;
        }

        // FIX: predecesor/sucesor se borran DESCENDIENDO desde el hijo (para que se rebalancee en el camino)
        void delete(Key k) {
            nodesVisited++;   // y los que se recorren al borrar
            searchInNode(k);
            int pos = search_pos;
            if (pos < keys.size() && keys.get(pos).compareTo(k) == 0) {
                if (children == null) {
                    keys.remove(pos);
                } else if (children.get(pos).keys.size() > min_keys()) {
                    BNode n = children.get(pos);
                    while (n.children != null) {
                        n = n.children.get(n.children.size() - 1);
                    }
                    Key predecessor = n.keys.get(n.keys.size() - 1);
                    children.get(pos).delete(predecessor);
                    keys.set(pos, predecessor);
                } else if (children.get(pos + 1).keys.size() > min_keys()) {
                    BNode n = children.get(pos + 1);
                    while (n.children != null) {
                        n = n.children.get(0);
                    }
                    Key successor = n.keys.get(0);
                    children.get(pos + 1).delete(successor);
                    keys.set(pos, successor);
                } else {
                    merge(pos);
                    children.get(pos).delete(k);
                }
            } else {
                if (children == null) {
                    return; // k no existe
                }
                if (children.get(pos).keys.size() <= min_keys()) {
                    pos = takeOutOfMin(pos);
                }
                children.get(pos).delete(k);
            }
        }

        // recorrido en orden visitando solo los nodos que intersectan [lo, hi]
        void range(Key lo, Key hi, ArrayList<Key> out) { // agrega a out las llaves entre lo y hi, en orden
            nodesVisited++;
            int i = 0;
            while (i < keys.size() && keys.get(i).compareTo(lo) < 0) {//salta las llaves menores que lo
                i++;
            }
            for (; i < keys.size(); i++) {//desde la primera llave >= lo
                if (children != null) {
                    children.get(i).range(lo, hi, out);//primero el hijo izquierdo (sus llaves son menores)
                }
                Key k = keys.get(i); //llave actual
                if (k.compareTo(hi) > 0) { //si ya pasó de hi, termina
                    return;
                }
                out.add(k); // está en el rango
            }
            if (children != null) {//si no es hoja
                children.get(keys.size()).range(lo, hi, out);//falta el último hijo (el de las llaves mayores)
            }
        }

        // todas las llaves en orden (recorre el árbol completo)
        void enOrden(ArrayList<Key> out) {
            nodesVisited++;
            for (int i = 0; i < keys.size(); i++) {
                if (children != null) { // primero las llaves del hijo izquierdo
                    children.get(i).enOrden(out);
                }
                out.add(keys.get(i));
            }
            if (children != null) {
                children.get(keys.size()).enOrden(out); //al final el ultimo hijo
            }
        }

        void escribir(DataOutputStream out) throws IOException { //escribe este nodo y sus hijos en el archivo de índice
            out.writeBoolean(children == null);
            out.writeInt(keys.size());//cuantas llaves
            for (Key k : keys) {//cada llave
                out.writeInt(k.key.length);
                out.write(k.key);
                out.writeInt(k.offset);
            }
            if (children != null) {
                for (BNode c : children) {
                    c.escribir(out);
                }
            }
        }
    }
    //fin clase nodo
   

    BNode root;
    int degree;

    public BTree(int degree) {
        if (degree < 4 || degree % 2 != 0) {
            throw new IllegalArgumentException("El orden del árbol debe ser par y mayor o igual a 4");
        }
        this.root = new BNode(degree, true);
        this.degree = degree;
    }

    public int getOrden() {
        return degree;
    }

    public int getCantidad() {
        return count;
    }

    public int getNodosVisitados() {
        return nodesVisited;
    }

    public void resetMetricas() {
        nodesVisited = 0;
    }

    public void vaciar() {
        root = new BNode(degree, true);
        count = 0;
    }

    public BNode search(Key k) {
        return root.search(k);
    }

    // devuelve la llave guardada (con su offset) o null
    public Key buscar(Key k) {
        BNode n = root.search(k);
        return n == null ? null : n.keys.get(n.search_pos);
    }

    // false si ya existía (no inserta)
    public boolean insert(Key k) {
        if (root.search(k) != null) {
            return false;
        }
        if (root.keys.size() == root.max_keys()) {
            BNode new_root = new BNode(degree, false);
            new_root.children.add(root);
            root = new_root;
            root.split(0);
        }
        root.insertNotFull(k);
        count++;
        return true;
    }

    // false si no existía
    public boolean delete(Key k) {
        if (root.search(k) == null) {
            return false;
        }
        root.delete(k);
        if (root.keys.isEmpty() && root.children != null) {
            root = root.children.get(0);
        }
        count--;
        return true;
    }

    // para índices únicos (la llave no cambia, solo dónde está el registro).
    // En índices no únicos el offset forma parte de la llave: ahí es delete + insert.
    public boolean actualizarOffset(Key k, int nuevoOffset) {
        BNode n = root.search(k);//busca el nodo de la llave
        if (n == null) {//no está
            return false;
        }
        n.keys.get(n.search_pos).offset = nuevoOffset; //cambia el offset de la llave
        return true;
    }

    // todas las llaves en [lo, hi], en orden
    public ArrayList<Key> rango(Key lo, Key hi) {
        ArrayList<Key> out = new ArrayList<>();
        if (lo.compareTo(hi) <= 0) {
            root.range(lo, hi, out);
        }
        return out;
    }

    // todas las llaves en orden para verificar el índice contra el archivo de datos
    public ArrayList<Key> todas() {
        ArrayList<Key> out = new ArrayList<>();
        root.enOrden(out);
        return out;
    }

    // para la vista del árbol: nivel -> nodo -> llaves
    public ArrayList<ArrayList<ArrayList<Key>>> nodosPorNivel() {
        ArrayList<ArrayList<ArrayList<Key>>> niveles = new ArrayList<>();//lista de niveles
        ArrayList<BNode> actual = new ArrayList<>(); // nodos del nivel que se esta recorriendo
        actual.add(root);
        while (!actual.isEmpty()) {//mientras haya nodos en el nivel
            ArrayList<ArrayList<Key>> nivel = new ArrayList<>();//llaves de cada nodo en este nivel
            ArrayList<BNode> siguiente = new ArrayList<>();// los nodos del nivel de abajo
            for (BNode n : actual) {//por cada nodo del nivel
                nivel.add(new ArrayList<>(n.keys));//copia las llaves
                if (n.children != null) {
                    siguiente.addAll(n.children);//sus hijos van al siguiente nivel
                }
            }
            niveles.add(nivel);//agrega el nivel terminado
            actual = siguiente;//baja al siguiente nivel
        }
        return niveles;
    }

    // persistencia

    public void guardar(File archivo) throws IOException {//guarda el árbol en su archivo de índice
        File tmp = new File(archivo.getPath() + ".tmp");//se escribe en un temporal
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {//abre tmp
            out.writeInt(MAGIC);
            out.writeInt(degree);
            out.writeInt(count);
            root.escribir(out);
        }
        Files.move(tmp.toPath(), archivo.toPath(), StandardCopyOption.REPLACE_EXISTING);//reemplaza el viejo por el temporal; así, si falla algo, el viejo no se pierde
    }

    public static BTree cargar(File archivo) throws IOException { //lee el árbol desde su archivo de índice
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(archivo)))) {
            if (in.readInt() != MAGIC) {
                throw new IOException("El archivo no es un índice válido");
            }
            int orden = in.readInt();
            int cantidad = in.readInt();
            BTree t;
            try {
                t = new BTree(orden);
            } catch (IllegalArgumentException e) {
                throw new IOException("El índice tiene un orden inválido: " + orden);
            }
            t.root = t.leerNodo(in, 0);
            t.count = cantidad;
            return t;
        } catch (EOFException e) {
            throw new IOException("El archivo de índice está incompleto", e);
        }
    }

    private BNode leerNodo(DataInputStream in, int profundidad) throws IOException {
        if (profundidad > 64) {
            throw new IOException("El archivo de índice está dañado");
        }
        boolean hoja = in.readBoolean();//lee si es hoja
        int n = in.readInt();//cantidad de llaves
        if (n < 0 || n > degree - 1) {
            throw new IOException("El archivo de índice está dañado");
        }
        BNode nodo = new BNode(degree, hoja);
        for (int i = 0; i < n; i++) {//lee cada llave
            int largo = in.readInt();//largo de la llave
            if (largo < 0 || largo > 1_000_000) {//un largo imposible indica que el archivo está dañado
                throw new IOException("El archivo de índice está dañado");
            }
            byte[] b = new byte[largo];//bytes para la llave
            in.readFully(b);//lee todos los bytes
            nodo.keys.add(new Key(b, in.readInt())); //arma la llave con sus bytes y el offset que viene después
        }
        if (!hoja) {
            for (int i = 0; i <= n; i++) {
                nodo.children.add(leerNodo(in, profundidad + 1));//lee cada hijo de forma recursiva
            }
        }
        return nodo;//retorna el nodo leido
    }
}
