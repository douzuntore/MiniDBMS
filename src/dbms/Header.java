/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 *
 * @author starwalkerholiday
 */
public class Header {
    
    private static final int FIXED_SIZE = 38;
    public static final byte[] SIGNATURE = {18, 84, -47, 21};
    // versión 15: se agregaron el tamaño mínimo de hueco y los bytes libres (después de los contadores)
    // versión 16: cada campo guarda el orden del árbol de su índice y el nombre de su archivo de índice
    public static final short VERSION = 16;

    private byte av_policy;
    private int av_head = -1;
    private int active_recs = 0;
    private int deleted_recs = 0;
    private int tam_min_hueco = AvailList.TAM_MIN_HUECO_POR_DEFECTO;
    private int free_bytes = 0;
    private short f_name_size;
    private String file_name;
    
    public Header(String file_name, int av_policy) {
        this.file_name = file_name;
        this.f_name_size += (short)(this.file_name.getBytes(StandardCharsets.UTF_8).length + Short.MIN_VALUE);
        this.av_policy = (byte)(av_policy);
    }
    
    public ByteBuffer wrap() {
        
        int header_size = FIXED_SIZE + (f_name_size - Short.MIN_VALUE);
        ByteBuffer bb = ByteBuffer.allocate(header_size);
        
        // escritura de firma
        bb.put(SIGNATURE);
        
        bb.putShort(VERSION);
        
        // longitud del encabezado
        bb.putLong(0);
        
        bb.put(av_policy);
        bb.putInt(av_head);
        
        bb.putInt(active_recs);
        bb.putInt(deleted_recs);

        // tamaño mínimo de hueco (lo usa la avail list) y bytes libres (suma de los huecos de la lista)
        bb.putInt(tam_min_hueco);
        bb.putInt(free_bytes);

        bb.putShort(f_name_size);
        bb.put(file_name.getBytes(StandardCharsets.UTF_8));
        
        bb.put((byte)(-128));
        
        return bb.rewind();
        
    }
    
}
