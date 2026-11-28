/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms.Arbol;

/**
 *
 * @author starwalkerholiday
 */
public class BTree {
    
    BNode root;
    int degree;
    
    BTree(int degree) {
        this.degree = degree;
        root = new BNode(degree, true);
    }
    
    BNode search(int k) {
        return root.search(k);
    }
    
}
