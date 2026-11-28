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
public class BNode {
    
    private final ArrayList<Integer> keys = new ArrayList<Integer>();
    private final ArrayList<BNode> children = new ArrayList<BNode>();
    private boolean is_leaf;
    private int t;
    
    // muchos de los métodos en la referencia requieren (nodo, posición). pos sirve para guardar esa posición.
    private int search_pos = 0;
    
    // cantidad de llaves = keys.size();
    // cantidad de hijos = children.size();
    
    public BNode(int t, boolean is_leaf) {
        this.t = t;
        this.is_leaf = is_leaf;
    }
    
    // maxLlaves
    int max_keys() {
        return t - 1;
    }
    
    // minLlaves
    int min_keys() {
        return t/2 - 1;
    }
    
    int getKeyInPos() {
        return keys.get(search_pos);
    }
    
    private void searchInNode(int k) { //coloca pos en k, si lo encuentra
        search_pos = 0;
        while (search_pos < keys.size() && k > keys.get(search_pos)) {
            search_pos++;
        }
    }
    
    BNode search(int k) {
        searchInNode(k);
        if (search_pos < keys.size() && keys.get(search_pos) == k) {
            return this;
        }
        if (is_leaf) {
            return null;
        }
        else {
            return children.get(search_pos).search(k);
        }
    }
    
    private void split(int child_pos) {
        
        BNode child = children.get(child_pos);
        BNode successor = new BNode(t, false);
        
        int median = max_keys() / 2;
        
        // agregar llaves al sucesor
        for (int i = 0; i < min_keys(); i++) {
            Integer successor_key = child.keys.remove(median + i + 1);
            successor.keys.add(successor_key);
        }
        
        if (!is_leaf) {
            
            // agregar hijos al sucesor
            for (int i = 0; i <= min_keys(); i++) {
                BNode successor_child = child.children.remove(median + i + 1);
                successor.children.add(successor_child);
            }
            
        }
        
        // agrega el nodo nuevo
        children.add(child_pos + 1, successor);
        // promocion de llave
        Integer promoted_key = child.keys.remove(median);
        keys.add(child_pos, promoted_key);
        
    }
    
}
