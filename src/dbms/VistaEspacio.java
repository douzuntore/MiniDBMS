package dbms;

import java.awt.BorderLayout;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/**
 * vista de los indicadores de espacio del archivo: tamaño total, registros activos,
 * huecos en la avail list, bytes libres y porcentaje de fragmentación
 */
public class VistaEspacio extends JPanel {

    private static final String[] COLUMNAS = {"Indicador", "Valor"};

    private final JLabel lbl_info = new JLabel(" ");
    private final JTable tabla = new JTable();
    private final JLabel lbl_nota = new JLabel(" ");

    public VistaEspacio() {
        super(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        tabla.setFillsViewportHeight(true);
        tabla.getTableHeader().setReorderingAllowed(false);
        add(lbl_info, BorderLayout.NORTH);
        add(new JScrollPane(tabla), BorderLayout.CENTER);
        add(lbl_nota, BorderLayout.SOUTH);
        actualizar(null, null);
    }

    // vuelve a medir el archivo
    // null = no hay archivo abierto
    public void actualizar(String nombre, AvailList avail) {
        DefaultTableModel modelo = new DefaultTableModel(COLUMNAS, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
        tabla.setModel(modelo);
        lbl_nota.setText(" ");
        if (avail == null) {
            lbl_info.setText("No hay un archivo abierto.");
            return;
        }
        try {
            AvailList.Espacio e = avail.medirEspacio();
            lbl_info.setText("Archivo: " + nombre);
            modelo.addRow(new Object[]{"Tamaño total", bytes(e.tamanioTotal)
                + String.format("  (%.1f KB)", e.tamanioTotal / 1024.0)});
            modelo.addRow(new Object[]{"    Encabezado y metadatos", bytes(e.encabezado)});
            modelo.addRow(new Object[]{"    Área de registros", bytes(e.areaRegistros())});
            modelo.addRow(new Object[]{"Registros activos", String.format("%,d", e.activos)
                + "  (ocupan " + bytes(e.bytesActivos) + ")"});
            modelo.addRow(new Object[]{"Huecos en la avail list", String.format("%,d", e.huecos)});
            modelo.addRow(new Object[]{"Bytes libres", bytes(e.bytesLibres)
                + (e.huecos > 0 ? "  (hueco más grande: " + bytes(e.huecoMayor) + ")" : "")});
            modelo.addRow(new Object[]{"Tamaño mínimo de hueco", bytes(avail.getTamMinHueco())
                + "  (un sobrante más chico queda como relleno)"});
            modelo.addRow(new Object[]{"Fragmentación", String.format("%.2f %%", e.fragmentacion())});
            tabla.getColumnModel().getColumn(0).setPreferredWidth(170);
            tabla.getColumnModel().getColumn(1).setPreferredWidth(260);

            String nota = "Cálculo de fragmentación = bytes libres / área de registros * 100.";
            int enEncabezado = avail.getCantidadRegistros();
            if (enEncabezado != e.activos) {
                nota += "<br>Ojo: el encabezado dice " + enEncabezado + " registros activos y en el archivo hay " + e.activos + ".";
            }
            long libresEncabezado = avail.bytesLibres();   // el contador que se guarda en el encabezado
            if (libresEncabezado != e.bytesLibres) {
                nota += "<br>Ojo: el encabezado dice " + libresEncabezado + " bytes libres y los huecos de la avail list suman " + e.bytesLibres + ".";
            }
            long sinLista = e.areaRegistros() - e.bytesActivos - e.bytesLibres;
            if (sinLista != 0) {
                nota += "<br>Ojo: hay " + sinLista + " bytes libres que no están en la avail list.";
            }
            lbl_nota.setText("<html>" + nota + "</html>");
        } catch (IOException ex) {
            lbl_info.setText("No se pudo medir el archivo: " + ex.getMessage());
        }
    }

    private static String bytes(long n) {
        return String.format("%,d bytes", n);
    }
}
