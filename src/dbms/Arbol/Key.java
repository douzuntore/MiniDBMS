/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms.Arbol;

/**
 *
 * @author starwalkerholiday
 */
public class Key implements Comparable<Key> {
    
    // llave en bytes
    byte[] key;

    public Key(byte[] key) {
        this.key = key;
    }

    @Override
    public int compareTo(Key o) {
        Key shorter_key = 
                this.key.length <= o.key.length ? this : o;
        
        for (int i = 0; i < shorter_key.key.length; i++) {
            if (this.key[i] < o.key[i]) {
                return -1;
            }
            else if (this.key[i] > o.key[i]) {
                return 1;
            }
        }
        
        if (shorter_key.key.length == this.key.length && this.key.length == o.key.length) {
            return 0;
        }
        else {
            return (shorter_key.key.length == this.key.length ? 1 : -1);
        }
    }
    
}
