/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package dbms;

import dbms.FieldClasses.*;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;

/**
 *
 * @author starwalkerholiday
 */
public class Functions {
    
    static void writeHeader(File file, Header header) throws FileNotFoundException, IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            
            FileChannel fc = raf.getChannel();
            
            int position = 0;
            
            ByteBuffer bb = header.wrap();
            
            fc.write(bb, position);                                 
            
        }
    }
    
    static boolean isFileValid(File file) throws FileNotFoundException, IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {//solo r
            
            FileChannel fc = raf.getChannel();
            
            ByteBuffer file_bb = ByteBuffer.allocate(6);
            fc.read(file_bb);
            
            ByteBuffer bb = ByteBuffer.allocate(6);
            bb.put(Header.SIGNATURE);
            bb.putShort(Header.VERSION);
            file_bb.flip();//regresa a la posicion 0 el buffer
            bb.flip();
            
            if (file_bb.compareTo(bb) != 0) {
                return false;
            }
            
        }
        catch (Exception e) {
            return false;
        }
        return true;
    }
    
    static void writeFieldMetadata(File file, Field[] fields) throws FileNotFoundException, IOException, IllegalArgumentException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            
            // no se pueden tener mas de 256 campos por registro !!
            
            FileChannel fc = raf.getChannel();
            
            // ir sobre el header
            int position = Field.FILE_NAME_OFFSET;
            ByteBuffer bb = ByteBuffer.allocate(Short.BYTES);
            fc.read(bb, position);
            bb.rewind();
            int largo_nombre = bb.getShort() - Short.MIN_VALUE;
            // nombre del archivo (sin .dat): con él se arma el nombre del archivo de índice de cada campo
            ByteBuffer nombre_bb = ByteBuffer.allocate(largo_nombre);
            fc.read(nombre_bb, position + Short.BYTES);
            String nombre_archivo = new String(nombre_bb.array(), StandardCharsets.UTF_8);
            position += largo_nombre + Short.BYTES;
            //

            // escritura de número de campos
            fc.write(
                    ByteBuffer.allocate(1).put((byte)(fields.length + Byte.MIN_VALUE)).rewind(), position
            );
            position++;

            for (int i = 0; i < fields.length; i++) {
                // el archivo de índice del campo en la posición i (el que usa si tiene índice)
                fields[i].setArchivoIndice(nombre_archivo + ".i" + i + ".arbol");
                ByteBuffer[] field_bb = fields[i].wrapFieldData();
                
                // seek & escritura
                fc.position(position);
                fc.write(field_bb);  
                
                // calcular siguiente espacio libre
                for (int j = 0; j < field_bb.length; j++) {
                    position += field_bb[j].capacity();
                }
            }
            
            // escribir tamaño total de encabezado
            position -= 6;
            bb = ByteBuffer.allocate(Long.BYTES);
            bb.putLong(position);
            // despues de firma y versión
            fc.write(bb.rewind(), 6);
            //
            
        }
    }
    
    static Field[] getFieldsFromMetadata(File file) throws FileNotFoundException, IOException, IllegalArgumentException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            
            FileChannel fc = raf.getChannel();
            
            // ir sobre el header
            long position = Field.FILE_NAME_OFFSET;
            ByteBuffer bb = ByteBuffer.allocate(Short.BYTES);
            fc.read(bb, position);
            bb.rewind();
            position += bb.getShort() - Short.MIN_VALUE + Short.BYTES;
            //
            
            bb = ByteBuffer.allocate(Byte.BYTES).position(0);
            fc.read(bb, position);
            bb.rewind();
            position++;
            byte field_amnt = (byte)(bb.get() - Byte.MIN_VALUE);
            Field[] fields = new Field[field_amnt];
            
            for (int i = 0; i < field_amnt; i++) {
                
                // leer longitud de bytes del campo
                bb = ByteBuffer.allocate(Integer.BYTES);
                fc.read(bb, position);
                int bytes_campo = bb.rewind().getInt();
                position += 4;
                //
                
                // leer campo
                bb = ByteBuffer.allocate(bytes_campo);
                fc.read(bb, position);
                bb.position(0);
                // es indexable? (0 = no, 1 = índice no único, 2 = índice único)
                byte tipo_indice = bb.get();
                boolean indexable = tipo_indice != 0;
                // es foraneo?
                boolean foraneous = bb.get() == 01;
                // es obligatorio?
                boolean opt = bb.get() == 01;
                // valor por defecto?
                boolean has_dft = bb.get() == 01;
                // nombre de campo
                byte field_name_size = (byte)(bb.get() - Byte.MIN_VALUE);
                byte[] string_buffer = new byte[field_name_size];
                bb.get(string_buffer);
                String name = new String(string_buffer, StandardCharsets.UTF_8);
                bb.position(bb.position() + (Field.MAX_NAME_BYTES - field_name_size));
                // orden del árbol B de su índice y nombre de su archivo de índice
                byte orden_indice = bb.get();
                int largo_archivo = bb.getShort() - Short.MIN_VALUE;
                byte[] archivo_buffer = new byte[largo_archivo];
                bb.get(archivo_buffer);
                String archivo_indice = new String(archivo_buffer, StandardCharsets.UTF_8);
                // tipo de dato
                byte type = bb.get();
                
                // lectura de datos dependiendo del tipo
                Field new_field = null;
                switch (type) {
                    case 0:
                        int dft_data_0 = bb.getInt();
                        new_field = new IntField(name, opt, indexable, dft_data_0);
                        break;
                    case 1:
                        int max_size = bb.getShort() - Short.MIN_VALUE;
                        int dft_val_size = bb.getShort() - Short.MIN_VALUE;
                        byte[] dft_val_buffer = new byte[dft_val_size];
                        bb.get(dft_val_buffer);
                        String dft_data_1 = new String(dft_val_buffer, StandardCharsets.UTF_8);
                        new_field = new TextField(name, opt, indexable, max_size, dft_data_1);
                        break;
                    case 2:
                        byte day = bb.get();
                        byte month = bb.get();
                        short year = (short)(bb.getShort() - Short.MIN_VALUE);
                        new_field = new DateField(name, opt, indexable, year, month, day);
                        break;
                    case 3:
                        double dft = bb.getDouble();
                        new_field = new DecimalField(name, opt, indexable, dft);
                        break;
                    case 4:
                        byte dft_data_4 = bb.get();
                        new_field = new BoolField(name, opt, indexable, dft_data_4 == 01);
                        break;
                    default:
                        throw new IllegalArgumentException("Tipo de campo desconocido");
                }
                
                new_field.set_if_dft(has_dft);
                new_field.setForaneous(foraneous);
                new_field.setIndice(indexable, tipo_indice == 2);
                new_field.setOrdenIndice(orden_indice);
                new_field.setArchivoIndice(archivo_indice);
                fields[i] = new_field;
                
                //reposicionar
                position += bb.capacity();
            }
            
            return fields;
            
        }
    }
    
    // Tiempo de una operación en milisegundos y en segundos, por ejemplo "560.00 ms (0.560 s)"
    static String tiempo(double ms) {
        return String.format("%.2f ms (%.3f s)", ms, ms / 1000);
    }

}
