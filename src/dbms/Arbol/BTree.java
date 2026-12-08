/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms.Arbol;

import java.util.ArrayList;

/**
 *
 * @author starwalkerholiday
 */
public class BTree {
    
    //<editor-fold defaultstate="collapsed" desc="BNode class">
    class BNode {

        ArrayList<Key> keys = new ArrayList<Key>();
        ArrayList<BNode> children;
        int t;

        // muchos de los métodos en la referencia requieren (nodo, posición). pos sirve para guardar esa posición.
        int search_pos = 0;

        // cantidad de llaves = keys.size();
        // cantidad de hijos = children.size();
        // es hoja? -> children ?= null

        BNode(int t, boolean is_leaf) {
            this.t = t;
            this.children = (is_leaf ? null : new ArrayList<BNode>());
        }

        // maxLlaves
        int max_keys() {
            return t - 1;
        }

        // minLlaves
        int min_keys() {
            return t/2 - 1;
        }

        int getKeyAmnt() {
            return keys.size();
        }

        Key getKeyInPos() {
            return keys.get(search_pos);
        }

        void searchInNode(Key k) { //coloca pos en k, si lo encuentra
            search_pos = 0;
            while (search_pos < keys.size() && k.compareTo(keys.get(search_pos)) > 0) {
                search_pos++;
            }
        }
        
        

        BNode search(Key k) {
            searchInNode(k);
            if (search_pos < keys.size() && keys.get(search_pos).compareTo(k) == 0) {
                return this;
            }
            if (children == null) {
                return null;
            }
            else {
                return children.get(search_pos).search(k);
            }
        }
        
        void searchForInsert(Key k) { //coloca pos en k, si lo encuentra
            search_pos = keys.size() - 1;
            while (search_pos >= 0 && k.compareTo(keys.get(search_pos)) < 0) {
                search_pos--;
            }
        }
        
        void insertNotFull(Key k) {
            
            // buscar posicion de inserción
            searchInNode(k);
            
            if (children == null) {
                
                // inserción en nodo hoja
                keys.add(search_pos, k);
                
            }
            else {
                
                // split
                if (children.get(search_pos).keys.size() == max_keys()) {
                    split(search_pos);
                    if (k.compareTo(keys.get(search_pos)) > 0) {
                        search_pos++;
                    }
                }
                // buscar nodo hoja
                children.get(search_pos).insertNotFull(k);
                
            }
            
        }
        
        void split(int child_pos) {

            BNode child = children.get(child_pos);
            BNode new_child = new BNode(t, child.children == null);

            int median = max_keys() / 2;

            // agregar llaves al sucesor
            for (int i = min_keys() - 1; i >= 0; i--) {
                Key successor_key = child.keys.remove(median + i + 1);
                new_child.keys.add(0, successor_key);
            }

            if (child.children != null) {

                // agregar hijos al sucesor
                for (int i = min_keys(); i >= 0; i--) {
                    BNode successor_child = child.children.remove(median + i + 1);
                    new_child.children.add(0, successor_child);
                }

            }

            // agrega el nodo nuevo
            children.add(child_pos + 1, new_child);
            // promocion de llave
            Key promoted_key = child.keys.remove(median);
            keys.add(child_pos, promoted_key);

        }
        
        void lendLeft(int child_pos) {

            BNode child = children.get(child_pos);
            BNode left_child = children.get(child_pos - 1);
            
            // democión de llave
            child.keys.addFirst(keys.remove(child_pos));
            // prestar
            keys.add(child_pos, left_child.keys.removeLast());
            
            // mover hijo
            if (child.children != null) {
                child.children.addFirst(
                        left_child.children.removeLast()
                );
            }
            
        }
        
        void lendRight(int child_pos) {

            BNode child = children.get(child_pos);
            BNode right_child = children.get(child_pos + 1);
            
            // democión de llave
            child.keys.addLast(keys.remove(child_pos));
            // prestar
            keys.add(child_pos, right_child.keys.removeFirst());
            
            // mover hijo
            if (right_child.children != null) {
                child.children.addLast(
                        right_child.children.removeFirst()
                );
            }
            
        }
        
        void merge(int child_pos) {
            
            BNode child = children.get(child_pos);
            BNode right_child = children.get(child_pos + 1);
            
            // unir llaves
            child.keys.add(
                    keys.remove(child_pos)
            );
            for (int i = 0; i < right_child.keys.size(); i++) {
                child.keys.add(
                        right_child.keys.remove(i)
                );
            }
            
            // colocar hijos
            if (child.children != null) {
                child.children.add(
                        children.remove(child_pos + 1)
                );
                for (int i = 0; i < right_child.children.size(); i++) {
                    child.children.add(
                            right_child.children.remove(i + 1)
                    );
                }
            }
            
            //remover hijo
            children.remove(child_pos + 1);
            
        }
        
        void takeOutOfMin(int child_pos) {
            if (child_pos > 0 && children.get(child_pos - 1).keys.size() > min_keys()) {
                lendLeft(child_pos);
            }
            else if (child_pos < keys.size() && children.get(child_pos + 1).keys.size() > min_keys()) {
                lendRight(child_pos);
            }
            else if (child_pos < keys.size()) {
                merge(child_pos);
            }
            else {
                merge(child_pos - 1);
                search_pos--;
            }
        }
        
        void delete(Key k) {
            searchInNode(k);
            if (search_pos < keys.size() && keys.get(search_pos).compareTo(k) == 0) {
                if (children == null) {
                    keys.remove(search_pos);
                }
                else if (children.get(search_pos).keys.size() > min_keys()) {
                    // reemplazar por predecesor
                    BNode p_child = children.get(search_pos);
                    while (p_child.children != null) {
                        p_child = p_child.children.getLast();
                    }
                    Key predecessor = p_child.keys.getLast();
                    keys.set(search_pos, predecessor);
                    p_child.delete(predecessor);
                }
                else if (children.get(search_pos + 1).keys.size() > min_keys()) {
                    // reemplazar por sucesor
                    BNode s_child = children.get(search_pos + 1);
                    while (s_child.children != null) {
                        s_child = s_child.children.getFirst();
                    }
                    Key successor = s_child.keys.getFirst();
                    keys.set(search_pos, successor);
                    s_child.delete(successor);
                }
                else {
                    merge(search_pos);
                    children.get(search_pos).delete(k);
                }
            }
            else {
                if (children == null) {
                    return; // k no existe
                }
                if (children.get(search_pos).keys.size() == min_keys()) {
                    takeOutOfMin(search_pos);
                }
                children.get(search_pos).delete(k);
            }
        }
        
    }
    //</editor-fold>
    
    BNode root;
    int degree;
    
    public BTree(int degree) {
        this.root = new BNode(degree, true);
        this.degree = degree;
    }
    
    public BNode search(Key k) {
        return root.search(k);
    }
    
    public void insert(Key k) {
        // ya existe?
        if (search(k) != null) {
            return;
        }
        // raíz llena?
        if (root.keys.size() == root.max_keys()) {
            BNode new_root = new BNode(degree, false);
            new_root.children.add(root);
            root = new_root;
            root.split(0);
        }
        //
        root.insertNotFull(k);
    }
    
    public void delete(Key k) {
        root.delete(k);
        if (root.keys.isEmpty() && root.children != null) {
            root = root.children.get(0);
        }
    }
    
}
