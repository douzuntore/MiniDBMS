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
    
    // datos que NO serán escritos en encabezado !!
    private static final byte FIXED_SIZE = 55;
    public static final byte FILE_NAME_OFFSET = 27;
    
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
        
        this.name_size = (byte)(name.getBytes(StandardCharsets.UTF_8).length + Byte.MIN_VALUE);
        
        if (name_size - Byte.MIN_VALUE > 50) {
            throw new IllegalArgumentException("Nombre muy grande");
        }
        
        this.indexable = (byte)(indexable ? 1 : 0);
        
        this.foraneous = 0;
        
        this.opt = (byte)(opt ? 1 : 0);
        
        this.name = name;
        
    }
    
    public Field(String name, boolean opt, boolean indexable, boolean foraneous) throws IllegalArgumentException {
        
        this.name_size = (byte)(name.getBytes(StandardCharsets.UTF_8).length + Byte.MIN_VALUE);
        
        if (name_size - Byte.MIN_VALUE > 50) {
            throw new IllegalArgumentException("Nombre muy grande");
        }
        
        this.indexable = (byte)(indexable ? 1 : 0);
        
        this.foraneous = (byte)(foraneous ? 1 : 0);
        
        this.opt = (byte)(opt ? 1 : 0);
        
        this.name = name;
        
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
    
    public boolean isIndexable() { 
        return indexable == 1; }
    
    public void setIndexable(boolean valor) { 
        this.indexable = (byte)(valor ? 1 : 0); 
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
