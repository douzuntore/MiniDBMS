package dbms;

import dbms.FieldClasses.BoolField;
import dbms.FieldClasses.DateField;
import dbms.FieldClasses.DecimalField;
import dbms.FieldClasses.Field;
import dbms.FieldClasses.IntField;
import dbms.FieldClasses.TextField;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/*
 Exportar registros a JSON o a XML (con un esquema XSD armado a partir de la metadata).
 Todo en flujo: se lee un registro del disco, se escribe y se sigue; nunca se cargan todos.

 Qué se exporta: offsets == null es el archivo completo (en el orden en que están en disco);
 si no, solo esos registros (por ejemplo, el resultado de una búsqueda).

 JSON: [ {"VueloID": 1, "FechaSalida": "2026-12-14", "Cancelado": false, "Observaciones": null}, ... ]
       (el mismo formato que acepta "Cargar registros de prueba")
 XML:  <Vuelos><registro><VueloID>1</VueloID>...</registro>...</Vuelos>
       un campo vacío no se escribe (en el XSD los opcionales tienen minOccurs="0").
       XML no acepta espacios ni algunos símbolos en los nombres: esos se cambian por _.
*/
public class Exportacion {

    // ------------------------------------------------------------ JSON

    public static int aJson(File destino, AvailList av, ArrayList<Field> campos, ArrayList<Integer> offsets) throws IOException {
        av.iniciarLote("r");   // el .dat queda abierto mientras se exporta (no se abre y cierra por registro)
        try {
            return escribirJson(destino, av, campos, offsets);
        } finally {
            av.terminarLote();
        }
    }

    private static int escribirJson(File destino, AvailList av, ArrayList<Field> campos, ArrayList<Integer> offsets) throws IOException {
        int n = 0;
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(destino), StandardCharsets.UTF_8))) {
            w.write("[");
            int off = primero(av, offsets);
            while (off != -1) {
                Registro r = Registro.leer(av, campos, off);
                w.write(n == 0 ? "\n  {" : ",\n  {");
                for (int i = 0; i < campos.size(); i++) {
                    if (i > 0) {
                        w.write(", ");
                    }
                    w.write(textoJson(campos.get(i).getName()));
                    w.write(": ");
                    w.write(valorJson(r.get(i)));
                }
                w.write("}");
                n++;
                off = siguiente(av, offsets, off, n);
            }
            w.write(n == 0 ? "]\n" : "\n]\n");
        }
        return n;
    }

    private static String valorJson(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Integer || v instanceof Double || v instanceof Boolean) {
            return String.valueOf(v);
        }
        return textoJson(String.valueOf(v));   // texto y fecha (LocalDate se escribe aaaa-mm-dd)
    }

    private static String textoJson(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    // ------------------------------------------------------------ XML + XSD

    // Escribe el XML y su XSD (el XML apunta a su XSD por nombre). Devuelve cuántos registros escribió.
    public static int aXml(File xml, File xsd, String nombreArchivo, AvailList av, ArrayList<Field> campos,
            ArrayList<Integer> offsets) throws IOException {
        av.iniciarLote("r");   // el .dat queda abierto mientras se exporta (no se abre y cierra por registro)
        try {
            return escribirXml(xml, xsd, nombreArchivo, av, campos, offsets);
        } finally {
            av.terminarLote();
        }
    }

    private static int escribirXml(File xml, File xsd, String nombreArchivo, AvailList av, ArrayList<Field> campos,
            ArrayList<Integer> offsets) throws IOException {
        String raiz = nombreXml(nombreArchivo);
        String[] etiquetas = etiquetas(campos);
        escribirXsd(xsd, raiz, etiquetas, campos);

        int n = 0;
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(xml), StandardCharsets.UTF_8))) {
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            w.write("<" + raiz + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:noNamespaceSchemaLocation=\""
                    + textoXml(xsd.getName()) + "\">\n");
            int off = primero(av, offsets);
            while (off != -1) {
                Registro r = Registro.leer(av, campos, off);
                w.write("  <registro>\n");
                for (int i = 0; i < campos.size(); i++) {
                    Object v = r.get(i);
                    if (v != null) {
                        w.write("    <" + etiquetas[i] + ">" + textoXml(String.valueOf(v)) + "</" + etiquetas[i] + ">\n");
                    }
                }
                w.write("  </registro>\n");
                n++;
                off = siguiente(av, offsets, off, n);
            }
            w.write("</" + raiz + ">\n");
        }
        return n;
    }

    // El XSD sale de la metadata: un elemento por campo, con su tipo; los opcionales pueden faltar.
    // La llave primaria (el primer campo) además no se puede repetir (xs:key).
    private static void escribirXsd(File xsd, String raiz, String[] etiquetas, ArrayList<Field> campos) throws IOException {
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(xsd), StandardCharsets.UTF_8))) {
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            w.write("<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\">\n");
            w.write("  <xs:element name=\"" + raiz + "\">\n");
            w.write("    <xs:complexType>\n");
            w.write("      <xs:sequence>\n");
            w.write("        <xs:element name=\"registro\" minOccurs=\"0\" maxOccurs=\"unbounded\">\n");
            w.write("          <xs:complexType>\n");
            w.write("            <xs:sequence>\n");
            for (int i = 0; i < campos.size(); i++) {
                Field f = campos.get(i);
                String minimo = f.isOpcional() ? " minOccurs=\"0\"" : "";
                if (f instanceof TextField) {
                    int max = ((TextField) f).getMax_size() - Short.MIN_VALUE;   // se guarda con desplazamiento
                    w.write("              <xs:element name=\"" + etiquetas[i] + "\"" + minimo + ">\n");
                    w.write("                <xs:simpleType>\n");
                    w.write("                  <xs:restriction base=\"xs:string\"><xs:maxLength value=\"" + max + "\"/></xs:restriction>\n");
                    w.write("                </xs:simpleType>\n");
                    w.write("              </xs:element>\n");
                } else {
                    w.write("              <xs:element name=\"" + etiquetas[i] + "\" type=\"" + tipoXsd(f) + "\"" + minimo + "/>\n");
                }
            }
            w.write("            </xs:sequence>\n");
            w.write("          </xs:complexType>\n");
            w.write("        </xs:element>\n");
            w.write("      </xs:sequence>\n");
            w.write("    </xs:complexType>\n");
            if (!campos.isEmpty()) {
                w.write("    <xs:key name=\"llavePrimaria\">\n");
                w.write("      <xs:selector xpath=\"registro\"/>\n");
                w.write("      <xs:field xpath=\"" + etiquetas[0] + "\"/>\n");
                w.write("    </xs:key>\n");
            }
            w.write("  </xs:element>\n");
            w.write("</xs:schema>\n");
        }
    }

    private static String tipoXsd(Field f) {
        if (f instanceof IntField) {
            return "xs:int";
        }
        if (f instanceof DecimalField) {
            return "xs:double";
        }
        if (f instanceof DateField) {
            return "xs:date";      // aaaa-mm-dd
        }
        if (f instanceof BoolField) {
            return "xs:boolean";
        }
        return "xs:string";
    }

    // Valida el XML contra su XSD (leyéndolo en flujo). Devuelve null si es válido, o el primer error.
    public static String validarXml(File xml, File xsd) throws IOException {
        try {
            SchemaFactory fabrica = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            fabrica.newSchema(xsd).newValidator().validate(new StreamSource(xml));
            return null;
        } catch (SAXParseException ex) {
            return "línea " + ex.getLineNumber() + ": " + ex.getMessage();
        } catch (SAXException ex) {
            return ex.getMessage();
        }
    }

    // nombre de etiqueta válido para XML: letras, números, _, - y . (no puede empezar con número ni con "xml")
    private static String nombreXml(String nombre) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nombre.length(); i++) {
            char c = nombre.charAt(i);
            sb.append(Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' ? c : '_');
        }
        String s = sb.toString();
        if (s.isEmpty() || !(Character.isLetter(s.charAt(0)) || s.charAt(0) == '_') || s.toLowerCase().startsWith("xml")) {
            s = "_" + s;
        }
        return s;
    }

    // la etiqueta de cada campo; si dos nombres quedan iguales al limpiarlos, al segundo se le agrega un número
    private static String[] etiquetas(ArrayList<Field> campos) {
        String[] e = new String[campos.size()];
        for (int i = 0; i < e.length; i++) {
            e[i] = nombreXml(campos.get(i).getName());
            for (int k = 0; k < i; k++) {
                if (e[k].equalsIgnoreCase(e[i])) {
                    e[i] = e[i] + "_" + (i + 1);
                }
            }
        }
        return e;
    }

    private static String textoXml(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default:
                    // XML 1.0 no acepta caracteres de control (salvo tabulador y saltos de línea)
                    sb.append(c < 0x20 && c != '\t' && c != '\n' && c != '\r' ? ' ' : c);
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ recorrido

    private static int primero(AvailList av, ArrayList<Integer> offsets) throws IOException {
        if (offsets == null) {
            return Registro.primerActivo(av);
        }
        return offsets.isEmpty() ? -1 : offsets.get(0);
    }

    // escritos = cuántos registros se escribieron ya
    private static int siguiente(AvailList av, ArrayList<Integer> offsets, int off, int escritos) throws IOException {
        if (offsets == null) {
            return Registro.siguienteActivo(av, off);
        }
        return escritos < offsets.size() ? offsets.get(escritos) : -1;
    }
}
