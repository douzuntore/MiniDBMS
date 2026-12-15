package dbms;

import java.awt.BorderLayout;
import java.io.IOException;
import java.util.ArrayList;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/**
 * vista de la avail list: los huecos en el orden de la lista (desde la cabeza)
 * con su posición en el archivo y su tamaño
 */
public class VistaAvail extends JPanel {

    private static final String[] POLITICAS = {"first-fit", "best-fit", "worst-fit"};
    private static final String[] COLUMNAS = {"#", "Posición (offset)", "Tamaño (bytes)", "Siguiente"};

    private final JLabel lbl_info = new JLabel(" ");
    private final JTable tabla = new JTable();

    public VistaAvail() {
        super(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        tabla.setFillsViewportHeight(true);
        tabla.getTableHeader().setReorderingAllowed(false);
        add(lbl_info, BorderLayout.NORTH);
        add(new JScrollPane(tabla), BorderLayout.CENTER);
        actualizar(null);
    }

    // vuelve a leer la avail list del archivo
    // null = no hay archivo abierto
    public void actualizar(AvailList avail) {
        // modelo de tabla
        DefaultTableModel modelo = new DefaultTableModel(COLUMNAS, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
        tabla.setModel(modelo);
        if (avail == null) {
            lbl_info.setText("No hay un archivo abierto.");
            return;
        }
        try {
            ArrayList<AvailList.Hueco> huecos = avail.listarHuecos();
            int p = avail.getPolitica();
            long libres = 0;
            for (int i = 0; i < huecos.size(); i++) {
                AvailList.Hueco hueco = huecos.get(i);
                libres += hueco.size;
                String siguiente = i + 1 < huecos.size() ? String.valueOf(huecos.get(i + 1).offset) : "—";
                modelo.addRow(new Object[]{i + 1, hueco.offset, hueco.size, siguiente});
            }
            lbl_info.setText("Política: " + (p >= 0 && p < POLITICAS.length ? POLITICAS[p] : "?")
                    + "  ·  " + huecos.size() + (huecos.size() == 1 ? " hueco" : " huecos")
                    + "  ·  " + libres + " bytes libres"
                    + "  ·  hueco mínimo: " + avail.getTamMinHueco() + " bytes"
                    + (huecos.isEmpty() ? "  ·  la lista está vacía" : ""));
        } catch (IOException ex) {
            lbl_info.setText("No se pudo leer la avail list: " + ex.getMessage());
        }
    }
}
