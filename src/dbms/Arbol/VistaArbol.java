package dbms.Arbol;

import dbms.FieldClasses.BoolField;
import dbms.FieldClasses.DateField;
import dbms.FieldClasses.DecimalField;
import dbms.FieldClasses.Field;
import dbms.FieldClasses.IntField;
import dbms.FieldClasses.TextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;

/**
 * Vista del árbol B con un JTree: cada fila es un nodo con su nivel y sus llaves.
 * Al abrir se ven los primeros niveles; los demás nodos se expanden con un clic.
 * El JTree solo pide los hijos de los nodos que se expanden, así que en índices
 * grandes se cargan bajo demanda.
 */
public class VistaArbol extends JPanel {

    /** Un índice que se puede elegir en la vista. */
    public record Fuente(String nombre, BTree arbol, Field campo, boolean unico) {}

    private static final int NIVELES_INICIALES = 3; // raíz + 2 niveles

    private final ArrayList<Fuente> fuentes = new ArrayList<>();
    private final IdentityHashMap<BTree.BNode, Integer> niveles = new IdentityHashMap<>();
    private final JComboBox<String> cbxIndice = new JComboBox<>();
    private final JLabel lblInfo = new JLabel(" ");
    private final JTree arbol = new JTree(new Modelo(null)) {
        @Override
        public String convertValueToText(Object valor, boolean sel, boolean exp, boolean hoja, int fila, boolean foco) {
            return textoNodo(valor);
        }
    };
    private Fuente actual;
    private boolean ajustando = false;

    public VistaArbol() {
        super(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        barra.add(new JLabel("Índice:"));
        barra.add(cbxIndice);
        barra.add(lblInfo);
        cbxIndice.addActionListener(e -> {
            if (!ajustando) {
                mostrar();
            }
        });

        arbol.setShowsRootHandles(true);
        add(barra, BorderLayout.NORTH);
        add(new JScrollPane(arbol), BorderLayout.CENTER);
    }

    /** Muestra estos índices. Llamar después de cada operación que modifique los árboles. */
    public void actualizar(List<Fuente> nuevas) {
        String elegido = actual == null ? null : actual.nombre();
        ajustando = true;
        fuentes.clear();
        fuentes.addAll(nuevas);
        cbxIndice.removeAllItems();
        int sel = 0;
        for (int i = 0; i < fuentes.size(); i++) {
            cbxIndice.addItem(fuentes.get(i).nombre());
            if (fuentes.get(i).nombre().equals(elegido)) {
                sel = i;
            }
        }
        if (!fuentes.isEmpty()) {
            cbxIndice.setSelectedIndex(sel);
        }
        ajustando = false;
        mostrar();
    }

    private void mostrar() {
        int i = cbxIndice.getSelectedIndex();
        Fuente nueva = (i >= 0 && i < fuentes.size()) ? fuentes.get(i) : null;

        // nodos que estaban abiertos: se vuelven a abrir si siguen en el árbol
        Set<Object> abiertos = Collections.newSetFromMap(new IdentityHashMap<>());
        Object raizVieja = arbol.getModel().getRoot();
        if (nueva != null && actual != null && nueva.arbol() == actual.arbol() && raizVieja != null) {
            Enumeration<TreePath> e = arbol.getExpandedDescendants(new TreePath(raizVieja));
            while (e != null && e.hasMoreElements()) {
                abiertos.add(e.nextElement().getLastPathComponent());
            }
        }

        actual = nueva;
        niveles.clear();
        if (actual == null) {
            arbol.setModel(new Modelo(null));
            lblInfo.setText("No hay un archivo abierto.");
            return;
        }

        // nivel de cada nodo, cantidad de nodos y altura
        int nodos = 0;
        int altura = 0;
        ArrayList<BTree.BNode> nivel = new ArrayList<>();
        nivel.add(actual.arbol().root);
        while (!nivel.isEmpty()) {
            ArrayList<BTree.BNode> siguiente = new ArrayList<>();
            for (BTree.BNode n : nivel) {
                niveles.put(n, altura);
                if (n.children != null) {
                    siguiente.addAll(n.children);
                }
            }
            nodos += nivel.size();
            altura++;
            nivel = siguiente;
        }

        BTree.BNode raiz = actual.arbol().root;
        arbol.setModel(new Modelo(raiz));
        expandir(new TreePath(raiz), 0, abiertos);
        int llaves = actual.arbol().getCantidad();
        lblInfo.setText("   Orden " + actual.arbol().getOrden()
                + "  ·  " + llaves + (llaves == 1 ? " llave" : " llaves")
                + "  ·  " + nodos + (nodos == 1 ? " nodo" : " nodos")
                + "  ·  altura " + altura);
    }

    // abre los primeros niveles y los nodos que el usuario tenía abiertos
    private void expandir(TreePath ruta, int nivel, Set<Object> abiertos) {
        BTree.BNode n = (BTree.BNode) ruta.getLastPathComponent();
        if (n.children == null) {
            return;
        }
        if (nivel + 1 < NIVELES_INICIALES || abiertos.contains(n)) {
            arbol.expandPath(ruta);
            for (BTree.BNode h : n.children) {
                expandir(ruta.pathByAddingChild(h), nivel + 1, abiertos);
            }
        }
    }

    private String textoNodo(Object valor) {
        if (!(valor instanceof BTree.BNode n) || actual == null) {
            return valor == null ? "" : String.valueOf(valor);
        }
        if (n.keys.isEmpty()) {
            return "(el índice no tiene llaves)";
        }
        StringBuilder sb = new StringBuilder();
        Integer nivel = niveles.get(n);
        if (nivel != null) {
            sb.append("Nivel ").append(nivel).append(":  ");
        }
        sb.append("[ ");
        for (int i = 0; i < n.keys.size(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            sb.append(textoLlave(n.keys.get(i)));
        }
        return sb.append(" ]").toString();
    }

    // ------------------------------------------------------------------ llaves a texto

    // inverso de Key.valorABytes(); en un índice no único se ignoran los 4 bytes del offset
    private String textoLlave(Key k) {
        byte[] b = k.getBytes();
        int largo = actual.unico() ? b.length : b.length - 4;
        Field campo = actual.campo();
        try {
            ByteBuffer bb = ByteBuffer.wrap(b, 0, largo);
            if (campo instanceof IntField) {
                return String.valueOf(bb.getInt() ^ Integer.MIN_VALUE);
            }
            if (campo instanceof DecimalField) {
                long bits = bb.getLong();
                bits = (bits < 0) ? (bits ^ Long.MIN_VALUE) : ~bits;
                return String.valueOf(Double.longBitsToDouble(bits));
            }
            if (campo instanceof BoolField) {
                return bb.get() != 0 ? "Sí" : "No";
            }
            if (campo instanceof DateField) {
                LocalDate d = LocalDate.of(bb.getShort(), bb.get(), bb.get());
                return String.format("%02d/%02d/%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
            }
            if (campo instanceof TextField) {
                return new String(b, 0, Math.max(largo - 1, 0), StandardCharsets.UTF_8); // sin el terminador 0
            }
        } catch (RuntimeException ex) {
            // llave con un formato inesperado: se muestra en hexadecimal
        }
        StringBuilder sb = new StringBuilder("0x");
        for (byte x : b) {
            sb.append(String.format("%02X", x));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ modelo del JTree

    /**
     * Modelo sobre los nodos del árbol B. Guarda la lista de hijos de cada nodo la primera vez
     * que el JTree la pide, para que la vista quede consistente hasta el próximo actualizar().
     */
    private static final class Modelo implements TreeModel {

        private final BTree.BNode raiz;
        private final IdentityHashMap<BTree.BNode, List<BTree.BNode>> hijos = new IdentityHashMap<>();

        Modelo(BTree.BNode raiz) {
            this.raiz = raiz;
        }

        private List<BTree.BNode> hijosDe(Object padre) {
            BTree.BNode n = (BTree.BNode) padre;
            if (n.children == null) {
                return List.of();
            }
            return hijos.computeIfAbsent(n, x -> new ArrayList<>(x.children));
        }

        @Override
        public Object getRoot() {
            return raiz;
        }

        @Override
        public Object getChild(Object padre, int i) {
            return hijosDe(padre).get(i);
        }

        @Override
        public int getChildCount(Object padre) {
            return hijosDe(padre).size();
        }

        @Override
        public boolean isLeaf(Object nodo) {
            return ((BTree.BNode) nodo).children == null;
        }

        @Override
        public int getIndexOfChild(Object padre, Object hijo) {
            if (padre == null || hijo == null) {
                return -1;
            }
            List<BTree.BNode> l = hijosDe(padre);
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i) == hijo) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void valueForPathChanged(TreePath ruta, Object valor) {
        }

        @Override
        public void addTreeModelListener(TreeModelListener l) {
        }

        @Override
        public void removeTreeModelListener(TreeModelListener l) {
        }
    }
}
