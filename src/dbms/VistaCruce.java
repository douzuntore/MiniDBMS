package dbms;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/** cruce del archivo abierto con otro, por una relación de llave foránea; el resultado se ve por páginas */
public class VistaCruce extends JPanel {

    private static final int POR_PAGINA = 100;

    private final File dat;
    private final JComboBox<LlavesForaneas.Relacion> cmbRelacion = new JComboBox<>();
    private final JCheckBox chkTodos = new JCheckBox("Incluir los que no tienen coincidencia");
    private final JButton btnCruzar = new JButton("Cruzar");
    private final JTable tabla = new JTable();
    private final JLabel lblInfo = new JLabel("Elegí una relación y presioná Cruzar.");
    private final JButton btnAnterior = new JButton("Anterior");
    private final JButton btnSiguiente = new JButton("Siguiente");
    private final JLabel lblPagina = new JLabel(" ");
    private LlavesForaneas.Cruce cruce;
    private int pagina;

    public VistaCruce(File dat, ArrayList<LlavesForaneas.Relacion> relaciones) {
        super(new BorderLayout(0, 6));
        this.dat = dat;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        for (LlavesForaneas.Relacion r : relaciones) {
            cmbRelacion.addItem(r);
        }
        JPanel arriba = new JPanel(new FlowLayout(FlowLayout.LEFT));
        arriba.add(new JLabel("Relación:"));
        arriba.add(cmbRelacion);
        arriba.add(chkTodos);
        arriba.add(btnCruzar);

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
        btnAnterior.addActionListener(e -> irA(pagina - 1));
        btnSiguiente.addActionListener(e -> irA(pagina + 1));
        btnAnterior.setEnabled(false);
        btnSiguiente.setEnabled(false);
    }

    private void cruzar() {
        LlavesForaneas.Relacion rel = (LlavesForaneas.Relacion) cmbRelacion.getSelectedItem();
        boolean todos = chkTodos.isSelected();
        btnCruzar.setEnabled(false);
        lblInfo.setText("Cruzando...");
        new SwingWorker<LlavesForaneas.Cruce, Void>() {
            @Override
            protected LlavesForaneas.Cruce doInBackground() throws Exception {
                return LlavesForaneas.cruzar(dat, rel, todos);
            }

            @Override
            protected void done() {
                btnCruzar.setEnabled(true);
                try {
                    cruce = get();
                    lblInfo.setText(resumen());
                    irA(0);
                } catch (ExecutionException | InterruptedException ex) {
                    cruce = null;
                    tabla.setModel(new DefaultTableModel());
                    lblPagina.setText(" ");
                    btnAnterior.setEnabled(false);
                    btnSiguiente.setEnabled(false);
                    lblInfo.setText(" ");
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(VistaCruce.this, "No se pudo cruzar: " + causa.getMessage(),
                            "Cruce de archivos", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private String resumen() {
        LlavesForaneas.Relacion r = cruce.relacion;
        return String.format("%,d filas · %,d registros de %s leídos · %,d búsquedas en el índice de %s.%s%s (%,d nodos) · %,d sin coincidencia · %.2f s",
                cruce.cantidadFilas(), cruce.leidosA, r.archivoA, cruce.busquedas, r.archivoB, r.campoB,
                cruce.indiceTemporal ? " (temporal, no tenía índice)" : "", cruce.nodosVisitados,
                cruce.sinCoincidencia, cruce.nanos / 1e9);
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
}
