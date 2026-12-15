/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms.FieldClasses;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 *
 * @author starwalkerholiday
 */
public abstract class Field {
    
    // máximo de bytes (UTF-8) del nombre de un campo: en la metadata el nombre ocupa siempre este espacio
    public static final int MAX_NAME_BYTES = 50;

    // datos que NO serán escritos en encabezado !!
    private static final int FIXED_SIZE = 5 + MAX_NAME_BYTES;
    // firma 4 + versión 2 + tamaño encabezado 8 + política 1 + cabeza avail 4 + activos 4 + eliminados 4
    // + tamaño mínimo de hueco 4 + bytes libres 4 = 35 (ver Header)
    public static final byte FILE_NAME_OFFSET = 35;
    
    // datos escritos en encabezado !!
    protected byte indexable;
    protected byte foraneous;
    protected byte opt;
    protected byte has_dft;
    protected int total_size = 0;
    protected byte name_size;
    protected String name;
    
    public abstract ByteBuffer[] wrapFieldData();
    //cambie de protected a public - soza
    public abstract byte getFieldType();

    public Field(String name, boolean opt, boolean indexable) throws IllegalArgumentException {

        validarLargoNombre(name);
        this.name_size = (byte)(name.getBytes(StandardCharsets.UTF_8).length + Byte.MIN_VALUE);

        this.indexable = (byte)(indexable ? 1 : 0);
        
        this.foraneous = 0;
        
        this.opt = (byte)(opt ? 1 : 0);
        
        this.name = name;
        
    }
    
    public Field(String name, boolean opt, boolean indexable, boolean foraneous) throws IllegalArgumentException {

        validarLargoNombre(name);
        this.name_size = (byte)(name.getBytes(StandardCharsets.UTF_8).length + Byte.MIN_VALUE);

        this.indexable = (byte)(indexable ? 1 : 0);
        
        this.foraneous = (byte)(foraneous ? 1 : 0);
        
        this.opt = (byte)(opt ? 1 : 0);
        
        this.name = name;
        
    }
    
    // se mide el largo real antes de guardarlo en un byte (con más de 255 bytes el byte da la vuelta)
    private static void validarLargoNombre(String name) {
        int bytes = name.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_NAME_BYTES) {
            throw new IllegalArgumentException("El nombre del campo ocupa " + bytes
                    + " bytes y el máximo es " + MAX_NAME_BYTES + ".");
        }
    }

    protected ByteBuffer getGeneralData() {
        
        ByteBuffer bb = ByteBuffer.allocate(FIXED_SIZE);
        bb.put(indexable);
        bb.put(foraneous);
        bb.put(opt);
        bb.put(has_dft);
        bb.put(name_size);
        bb.put(name.getBytes(StandardCharsets.UTF_8));
        total_size += bb.capacity();
        return bb;
        
    }
    public boolean has_dft() { 
        return has_dft == 1; 
    }
    
    public void set_if_dft(boolean valor) { 
        this.has_dft = (byte)(valor ? 1 : 0); 
    }

    public byte isForaneous() {
        return foraneous;
    }

    public void setForaneous(boolean valor) {
        this.foraneous = (byte)(valor ? 1 : 0);
    }
    
    // el byte "indexable" de la metadata dice qué índice tiene el campo:
    //   0 = sin índice, 1 = índice no único, 2 = índice único
    public boolean isIndexable() {
        return indexable != 0; }

    public boolean isUnico() {
        return indexable == 2;
    }

    public void setIndexable(boolean valor) {
        this.indexable = (byte)(valor ? 1 : 0);
    }

    public void setIndice(boolean indexable, boolean unico) {
        this.indexable = (byte)(!indexable ? 0 : (unico ? 2 : 1));
    }
    
    public void setOpcional(boolean valor) { 
        this.opt = (byte)(valor ? 1 : 0); 
    }
    
    public String getName() { 
        return name; 
    }
    
    public boolean isOpcional() { 
        return opt == 1; 
    }
    
}
