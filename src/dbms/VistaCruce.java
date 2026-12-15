package dbms;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/**
 * Cruce de dos archivos por un campo común; el resultado se ve por páginas y se puede exportar.
 * Los dos archivos y sus campos se eligen en las listas (de la carpeta del archivo abierto); las
 * relaciones de llave foránea sirven para llenarlas de una vez. Si el segundo archivo no tiene
 * índice en su campo, se ofrece crearlo.
 */
public class VistaCruce extends JPanel {

    private static final int POR_PAGINA = 100;

    private final File dat;          // el archivo abierto: los otros se buscan en su carpeta
    private final String abierto;    // su nombre sin .dat
    private final JComboBox<LlavesForaneas.Relacion> cmbRelacion = new JComboBox<>();
    private final JComboBox<String> cmbArchivoA = new JComboBox<>();
    private final JComboBox<String> cmbCampoA = new JComboBox<>();
    private final JComboBox<String> cmbArchivoB = new JComboBox<>();
    private final JComboBox<String> cmbCampoB = new JComboBox<>();
    private final JCheckBox chkTodos = new JCheckBox("Incluir los que no tienen coincidencia");
    private final JButton btnCruzar = new JButton("Cruzar");
    private final JButton btnExportar = new JButton("Exportar...");
    private final JTable tabla = new JTable();
    private final JLabel lblInfo = new JLabel("Elegí los dos archivos y el campo común de cada uno, y presioná Cruzar.");
    private final JButton btnAnterior = new JButton("Anterior");
    private final JButton btnSiguiente = new JButton("Siguiente");
    private final JLabel lblPagina = new JLabel(" ");
    private LlavesForaneas.Cruce cruce;
    private int pagina;
    private String indiceCreado = "";   // aviso para el resumen si se creó el índice del segundo archivo

    public VistaCruce(File dat, ArrayList<LlavesForaneas.Relacion> relaciones) {
        super(new BorderLayout(0, 6));
        this.dat = dat;
        String n = dat.getName();
        this.abierto = n.contains(".") ? n.substring(0, n.indexOf('.')) : n;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        for (String archivo : LlavesForaneas.archivosDeLaCarpeta(dat)) {
            cmbArchivoA.addItem(archivo);
            cmbArchivoB.addItem(archivo);
        }
        seleccionar(cmbArchivoA, abierto);
        llenarCampos(cmbArchivoA, cmbCampoA);
        llenarCampos(cmbArchivoB, cmbCampoB);
        cmbArchivoA.addActionListener(e -> llenarCampos(cmbArchivoA, cmbCampoA));
        cmbArchivoB.addActionListener(e -> llenarCampos(cmbArchivoB, cmbCampoB));

        for (LlavesForaneas.Relacion r : relaciones) {
            cmbRelacion.addItem(r);
        }
        if (relaciones.isEmpty()) {
            cmbRelacion.setEnabled(false);
        } else {
            usarRelacion();
        }
        cmbRelacion.addActionListener(e -> usarRelacion());

        JPanel fila1 = new JPanel(new FlowLayout(FlowLayout.LEFT));
        fila1.add(new JLabel(relaciones.isEmpty() ? "Relación: (este archivo no tiene llaves foráneas)"
                : "Relación de llave foránea (llena las listas):"));
        fila1.add(cmbRelacion);
        JPanel fila2 = new JPanel(new FlowLayout(FlowLayout.LEFT));
        fila2.add(new JLabel("Primer archivo:"));
        fila2.add(cmbArchivoA);
        fila2.add(new JLabel("Campo:"));
        fila2.add(cmbCampoA);
        fila2.add(new JLabel("     Segundo archivo:"));
        fila2.add(cmbArchivoB);
        fila2.add(new JLabel("Campo:"));
        fila2.add(cmbCampoB);
        JPanel fila3 = new JPanel(new FlowLayout(FlowLayout.LEFT));
        fila3.add(chkTodos);
        fila3.add(btnCruzar);
        fila3.add(btnExportar);
        JPanel arriba = new JPanel(new GridLayout(3, 1));
        arriba.add(fila1);
        arriba.add(fila2);
        arriba.add(fila3);

        tabla.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tabla.getTableHeader().setReorderingAllowed(false);

        JPanel paginas = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        paginas.add(btnAnterior);
        paginas.add(lblPagina);
        paginas.add(btnSiguiente);
        JPanel abajo = new JPanel(new BorderLayout());
        abajo.add(lblInfo, BorderLayout.CENTER);
        abajo.add(paginas, BorderLayout.EAST);

        add(arriba, BorderLayout.NORTH);
        add(new JScrollPane(tabla), BorderLayout.CENTER);
        add(abajo, BorderLayout.SOUTH);

        btnCruzar.addActionListener(e -> cruzar());
        btnExportar.addActionListener(e -> exportar());
        btnAnterior.addActionListener(e -> irA(pagina - 1));
        btnSiguiente.addActionListener(e -> irA(pagina + 1));
        btnExportar.setEnabled(false);
        btnAnterior.setEnabled(false);
        btnSiguiente.setEnabled(false);
    }

    // los campos del archivo elegido en "archivo" van a la lista "campo"
    private void llenarCampos(JComboBox<String> archivo, JComboBox<String> campo) {
        campo.removeAllItems();
        String nombre = (String) archivo.getSelectedItem();
        if (nombre == null) {
            return;
        }
        try {
            for (String c : LlavesForaneas.nombresDeCampos(dat, nombre)) {
                campo.addItem(c);
            }
        } catch (IOException | RuntimeException ex) {
            lblInfo.setText("No se pudieron leer los campos de " + nombre + ": " + ex.getMessage());
        }
    }

    // una relación de llave foránea llena las cuatro listas
    private void usarRelacion() {
        LlavesForaneas.Relacion r = (LlavesForaneas.Relacion) cmbRelacion.getSelectedItem();
        if (r == null) {
            return;
        }
        seleccionar(cmbArchivoA, r.archivoA);
        seleccionar(cmbCampoA, r.campoA);
        seleccionar(cmbArchivoB, r.archivoB);
        seleccionar(cmbCampoB, r.campoB);
    }

    // los nombres de archivos y campos no distinguen mayúsculas
    private static void seleccionar(JComboBox<String> cmb, String valor) {
        for (int i = 0; i < cmb.getItemCount(); i++) {
            if (cmb.getItemAt(i).equalsIgnoreCase(valor)) {
                cmb.setSelectedIndex(i);
                return;
            }
        }
    }

    private void cruzar() {
        String a = (String) cmbArchivoA.getSelectedItem();
        String ca = (String) cmbCampoA.getSelectedItem();
        String b = (String) cmbArchivoB.getSelectedItem();
        String cb = (String) cmbCampoB.getSelectedItem();
        if (a == null || ca == null || b == null || cb == null) {
            aviso("Elegí los dos archivos y el campo común de cada uno.");
            return;
        }
        LlavesForaneas.Relacion rel;
        boolean crear = false;
        try {
            rel = LlavesForaneas.relacionElegida(dat, a, ca, b, cb);   // valida que los tipos sean compatibles
            if (!LlavesForaneas.tieneIndice(dat, b, cb)) {
                // cada valor del primer archivo se busca en el índice del segundo: si no tiene, se ofrece crearlo
                if (b.equalsIgnoreCase(abierto)) {
                    // los campos del archivo abierto los maneja la ventana principal (pestaña Campos)
                    if (JOptionPane.showConfirmDialog(this, "\"" + b + "." + cb + "\" no tiene índice y el cruce busca cada valor"
                            + " en el índice del segundo archivo.\n" + b + " es el archivo abierto: su índice se crea en la pestaña"
                            + " Campos (casilla \"Indexable\").\n\n¿Cruzar con un índice temporal? Se arma leyendo " + b
                            + " una vez, registro por registro, y no se guarda.",
                            "Cruce de archivos", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.YES_OPTION) {
                        return;
                    }
                } else {
                    String[] opciones = {"Crear el índice y guardarlo", "Usar uno temporal", "Cancelar"};
                    int r = JOptionPane.showOptionDialog(this, "\"" + b + "." + cb + "\" no tiene índice y el cruce busca cada valor"
                            + " en el índice del segundo archivo.\n¿Crear el índice? Se arma leyendo " + b
                            + " una vez, registro por registro, y queda guardado (índice no único).\n"
                            + "El temporal se arma igual, pero no se guarda.",
                            "Cruce de archivos", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opciones, opciones[0]);
                    if (r == 0) {
                        crear = true;
                    } else if (r != 1) {
                        return;
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            aviso(ex.getMessage());
            return;
        }

        final LlavesForaneas.Relacion relacion = rel;
        final boolean crearIndice = crear;
        final boolean todos = chkTodos.isSelected();
        btnCruzar.setEnabled(false);
        btnExportar.setEnabled(false);
        lblInfo.setText(crearIndice ? "Creando el índice de " + b + "." + cb + " y cruzando..." : "Cruzando...");
        new SwingWorker<LlavesForaneas.Cruce, Void>() {
            @Override
            protected LlavesForaneas.Cruce doInBackground() throws Exception {
                if (crearIndice) {
                    LlavesForaneas.crearIndice(dat, relacion.archivoB, relacion.campoB);
                }
                return LlavesForaneas.cruzar(dat, relacion, todos);
            }

            @Override
            protected void done() {
                btnCruzar.setEnabled(true);
                try {
                    cruce = get();
                    indiceCreado = crearIndice ? "Se creó y guardó el índice de " + relacion.archivoB + "." + relacion.campoB + ". " : "";
                    lblInfo.setText(resumen());
                    btnExportar.setEnabled(true);
                    irA(0);
                } catch (ExecutionException | InterruptedException ex) {
                    cruce = null;
                    tabla.setModel(new DefaultTableModel());
                    lblPagina.setText(" ");
                    btnAnterior.setEnabled(false);
                    btnSiguiente.setEnabled(false);
                    lblInfo.setText(" ");
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    aviso("No se pudo cruzar: " + causa.getMessage());
                }
            }
        }.execute();
    }

    private String resumen() {
        LlavesForaneas.Relacion r = cruce.relacion;
        return String.format("<html>%sRelación %s · %,d filas · %,d registros de %s leídos · %,d búsquedas en el índice de %s.%s%s"
                + " (%,d nodos visitados) · %,d sin coincidencia · %s</html>",
                indiceCreado, r.tipo, cruce.cantidadFilas(), cruce.leidosA, r.archivoA, cruce.busquedas, r.archivoB, r.campoB,
                cruce.indiceTemporal ? " (temporal, no tenía índice)" : "", cruce.nodosVisitados,
                cruce.sinCoincidencia, Functions.tiempo(cruce.nanos / 1e6));
    }

    private void irA(int p) {
        if (cruce == null) {
            return;
        }
        int total = cruce.cantidadFilas();
        int paginas = Math.max(1, (total + POR_PAGINA - 1) / POR_PAGINA);
        pagina = Math.max(0, Math.min(p, paginas - 1));
        DefaultTableModel modelo = new DefaultTableModel(cruce.columnas.toArray(), 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
        try {
            for (String[] fila : cruce.leerFilas(pagina * POR_PAGINA, (pagina + 1) * POR_PAGINA)) {
                modelo.addRow(fila);
            }
        } catch (IOException ex) {
            lblInfo.setText("No se pudieron leer los registros: " + ex.getMessage());
        }
        tabla.setModel(modelo);
        for (int i = 0; i < tabla.getColumnCount(); i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(120);
        }
        int desde = total == 0 ? 0 : pagina * POR_PAGINA + 1;
        lblPagina.setText(String.format("Filas %,d–%,d de %,d", desde, Math.min(total, (pagina + 1) * POR_PAGINA), total));
        btnAnterior.setEnabled(pagina > 0);
        btnSiguiente.setEnabled(pagina < paginas - 1);
    }

    // Exportar el resultado del cruce (todas las filas, no solo la página que se ve) a JSON o a XML con su XSD.
    // Igual que en la ventana principal: se leen los registros de a uno, en flujo.
    private void exportar() {
        if (cruce == null) {
            return;
        }
        Object[] formatos = {"JSON", "XML (con su XSD)", "Cancelar"};
        int f = JOptionPane.showOptionDialog(this, "¿En qué formato exportar las " + cruce.cantidadFilas() + " filas del cruce?",
                "Exportar cruce", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, formatos, formatos[0]);
        if (f != 0 && f != 1) {
            return;
        }
        boolean xml = f == 1;
        String extension = xml ? ".xml" : ".json";

        File carpeta = dat.getAbsoluteFile().getParentFile();
        JFileChooser fc = new JFileChooser(carpeta);
        fc.setDialogTitle("Exportar cruce a " + (xml ? "XML" : "JSON"));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(xml ? "XML (*.xml)" : "JSON (*.json)", extension.substring(1)));
        fc.setSelectedFile(new File(carpeta, "Cruce_" + cruce.relacion.archivoA + "_" + cruce.relacion.archivoB + extension));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File destino = fc.getSelectedFile();
        if (!destino.getName().toLowerCase().endsWith(extension)) {
            destino = new File(destino.getParentFile(), destino.getName() + extension);
        }
        String sinExtension = destino.getName().substring(0, destino.getName().length() - extension.length());
        File xsd = new File(destino.getParentFile(), sinExtension + ".xsd");
        String existentes = "";
        if (destino.exists()) {
            existentes += "\n  " + destino.getName();
        }
        if (xml && xsd.exists()) {
            existentes += "\n  " + xsd.getName();
        }
        if (!existentes.isEmpty() && JOptionPane.showConfirmDialog(this, "Ya existe:" + existentes + "\n¿Reemplazar?",
                "Exportar cruce", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) {
            return;
        }

        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        try {
            long t0 = System.nanoTime();
            int n = xml ? Exportacion.cruceAXml(destino, xsd, cruce) : Exportacion.cruceAJson(destino, cruce);
            double ms = (System.nanoTime() - t0) / 1e6;
            String texto = "Filas exportadas: " + n + "\n"
                    + "Archivo: " + destino.getAbsolutePath() + "\n"
                    + "Tiempo: " + Functions.tiempo(ms);
            if (xml) {
                String error = Exportacion.validarXml(destino, xsd);
                texto += "\n\nEsquema: " + xsd.getAbsolutePath() + "\n"
                        + (error == null ? "Validación contra el XSD: el XML es válido."
                                : "Validación contra el XSD: el XML NO es válido.\n" + error);
            }
            setCursor(java.awt.Cursor.getDefaultCursor());
            JOptionPane.showMessageDialog(this, texto, "Exportar cruce", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException | RuntimeException ex) {
            setCursor(java.awt.Cursor.getDefaultCursor());
            aviso("No se pudo exportar: " + ex.getMessage());
        }
    }

    private void aviso(String mensaje) {
        JOptionPane.showMessageDialog(this, mensaje, "Cruce de archivos", JOptionPane.WARNING_MESSAGE);
    }
}
