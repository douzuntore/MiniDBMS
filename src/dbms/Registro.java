package dbms;


import dbms.FieldClasses.BoolField;
import dbms.FieldClasses.DateField;
import dbms.FieldClasses.DecimalField;
import dbms.FieldClasses.Field;
import dbms.FieldClasses.IntField;
import dbms.FieldClasses.TextField;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.swing.JOptionPane;

/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

/**
 *
 * @author Jafet
 */
public class Registro {
    ArrayList<Object> datos = new ArrayList<>();
    int size;
    long offset;
    boolean status;
    
    
    public static boolean esValido(String cadena) {
    return cadena == null || cadena.trim().isEmpty();
}

    public Registro( ArrayList<Field> campos) {//datos desde gui
         int total = 4 +1 ; // tama;o de registro 4(int/tamanio)+1(boolean/estado)
        for (int i = 0; i < campos.size(); i++) {
            Field c = campos.get(i);
            if (i==0 && datos.size()!=0) {
                datos.clear();
            }
            if (c instanceof BoolField) {
                String dato = JOptionPane.showInputDialog("Ingrese el valor del boolesn 1(true) o 0(false)");
                esValido(dato);
                while ((dato!="1" && dato!="0")) {
                    dato = JOptionPane.showInputDialog("Valor no permitido, debeser 1(true) o 0(false)");
                }
                boolean bool=false;
                if (dato=="1") {
                    bool=true;
                }
               datos.add(bool);
               total++;
            }else if(c instanceof DateField){
                total+=1+1+2;// 1(byte/dia) + 1(byte/mes) + 2(short/anio) 
                  String dato = JOptionPane.showInputDialog("Ingrese el Dia(1 a 31): ");
                  esValido(dato);
                  int dia=0;
                 do{
                  try{
                        dia= Integer.parseInt(dato);
                  }catch(Exception e){
                      dia=0;
                  }
                  if (dia<1 || dia>12) dato = JOptionPane.showInputDialog("Tiene que ser un numero \n Ingrese el Dia(1 a 31): ");
                  
                 }while(dia<1 || dia>12);
                 
                 
                 
                  String dato2 = JOptionPane.showInputDialog("Ingrese el Dia(1 a 31): ");
                  esValido(dato2);
                  int mes=0;
                 do{
                  try{
                        mes= Integer.parseInt(dato2);
                  }catch(Exception e){
                      mes=0;
                  }
                 if (mes<1 || mes>12) dato2 = JOptionPane.showInputDialog("Tiene que ser un numero \n Ingrese el Mes(1 a 12): ");
                  
                 }while(mes<1 || mes>12);
                 
                 
                 
                  String dato3 = JOptionPane.showInputDialog("Ingrese el anio(minim 1900): ");
                  esValido(dato3);
                  int anio=0;
                 do{
                  try{
                        anio= Integer.parseInt(dato3);
                  }catch(Exception e){
                      anio=0;
                  }
                  if(anio<1900) dato3 = JOptionPane.showInputDialog("Tiene que ser un numero \n Ingrese el Dia: ");
                  
                 }while(anio<1900 );
                String fecha = dia+"|"+mes+"|"+anio;
                datos.add(fecha);
                 
                 
            }else if(c instanceof IntField){
                total+=4;// 4(int/valor)
                 String dato = JOptionPane.showInputDialog("Ingrese el valor(entero, si se escribe un  decimal se va a cortar el decimal): ");
                 esValido(dato);
                  int numero=0;
                  boolean esNumero=false;
                 System.out.println(dato);
                 do{
                  try{
                        numero= Integer.parseInt(dato);
                        System.out.println("-dds-"+numero);
                        esNumero=true;
                  }catch(Exception e){
                      numero=0;
                      System.out.println("error meh");
                  }
                  if(!esNumero)dato = JOptionPane.showInputDialog("Tiene que ser un numero \n Ingrese el valor: ");
                  
                 }while(!esNumero);
                 datos.add(numero);
            }else if(c instanceof DecimalField){
                total+=8;//8(double/valor)
                  String dato = JOptionPane.showInputDialog("Ingrese el valor(decimal), si se escribe un  decimal se va a cortar el decimal): ");
                  esValido(dato);
                  double numero=0;
                  boolean esNumero=false;
                 
                 do{
                  try{
                        numero= Double.parseDouble(dato);
                        esNumero=true;
                  }catch(Exception e){
                      
                  }
                  if(!esNumero)dato = JOptionPane.showInputDialog("Tiene que ser un numero d \n Ingrese el valor: ");
                  
                 }while(!esNumero);
                 datos.add(numero);
                
                
            }else if(c instanceof TextField){
                 
                 total+= 2; //(short/indicador dentro de registro de cuanto mida)
      
                 String dato = JOptionPane.showInputDialog("Ingrese la cadena:") ;
                 esValido(dato);
                  total+= dato.length();//tamanio de cadena
                datos.add(dato);
                
                
            }
        }
          size=total;
          status=true;
    
    }
    
    
    
    
    
    
    long insert( ArrayList<Field> campos, String  direccionArchivo ){
        long availList=-1;
        boolean existe=false;
       if(existe){//buscar llave
           return -1;
       }
        
       
           ByteBuffer file_bb = ByteBuffer.allocate(size);//buffer con el tama;o exacro del registro
           file_bb.putInt(size);//escribe el tamnio del archivo
           file_bb.put((byte)1);//escribe el esatdo del archivo (activo)
           //escribir en el buffer
          for (int i = 0; i < campos.size(); i++) {
            Field c = campos.get(i);
            if (c instanceof BoolField) {
               file_bb.put((byte)datos.get(i));
            }else if(c instanceof DateField){
                String fecha = (String)datos.get(i);
                // el fromato que tiene la fecah en datos es dia|mes|anio;
                String[] separados = fecha.split("|");//separa los datos

                
                int diaInt = Integer.getInteger(separados[0]);//casteo a int
                byte dia= (byte)diaInt;//casteo a byte para ingresarlo
                int mesInt = Integer.getInteger(separados[1]);
                byte mes= (byte)mesInt;
                int anioInt = Integer.getInteger(separados[2]);
                short anio= (byte)anioInt;//casteo a short para ingresarlo
                 file_bb.put(dia);
                  file_bb.put(mes);
                   file_bb.putShort(anio);
                
            }else if(c instanceof IntField){
               
                 file_bb.putInt((int)datos.get(i));
            }else if(c instanceof DecimalField){
                
                file_bb.putDouble((double)datos.get(i));
            }else if(c instanceof TextField){
                 String cadena = (String)datos.get(i);
                 file_bb.putShort((short)cadena.length());
        
                 file_bb.put(cadena.getBytes(StandardCharsets.UTF_8));
            }
            
        }    
          file_bb.flip();
          File file = new File(direccionArchivo);
          
          long offset = -1; //llamar a buscar hueco de availlist
          
          
        //escribir ene el archivo
       
        System.out.println("size:");
        System.out.println(size);
        if (offset==-1) {//no hay hueco 
            try (RandomAccessFile raf = new RandomAccessFile(file,"rw")) {//so
                
                     FileChannel fc = raf.getChannel();
                     offset = fc.size();
                      System.out.println("fin archivo : "+offset);
                     fc.write(file_bb, offset);
                      System.out.println("nuevo fin  archivo : "+fc.size());
                    
             
             
            }
            catch (Exception e) {
                return -1;
            }
        }else{
                
            //en trabajo
            try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {//solo r
                 FileChannel fc = raf.getChannel();
                 
                fc.read(file_bb, offset);
                
                    
                    
             fc.write(file_bb, offset);
             
            }
            catch (Exception e) {
                return -1;
            }
            
        }//
        
    return offset;
    
    }
    
    
    
    
}
