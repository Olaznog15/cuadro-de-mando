package cuadro.web;

import cuadro.util.Textos;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

/** Ventana pequeña que indica que la aplicación está abierta y permite cerrarla. La interfaz está en el navegador. */
final class Ventana {
    private static final Textos TEXTOS = Textos.leer(Locale.getDefault().getLanguage());

    private Ventana() {}

    static boolean hayPantalla() {
        return !GraphicsEnvironment.isHeadless();
    }

    /** @param cerrar se llama al cerrar la ventana */
    static void abrir(URI direccion, Runnable cerrar) {
        SwingUtilities.invokeLater(() -> {
            ponerAspecto();
            JFrame ventana = new JFrame(t("Cuadro de mando"));
            ventana.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
            Runnable salir = () -> {
                ventana.dispose();
                Thread.ofPlatform().start(cerrar);
            };
            ventana.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    salir.run();
                }
            });
            JButton entrar = new JButton(t("Abrir en el navegador"));
            entrar.addActionListener(_ -> navegar(direccion));
            JButton fin = new JButton(t("Cerrar la aplicación"));
            fin.addActionListener(_ -> salir.run());
            JPanel botones = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
            botones.add(entrar);
            botones.add(fin);
            JPanel todo = new JPanel(new BorderLayout(0, 18));
            todo.setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
            todo.add(new JLabel("<html><div style='width:260px;text-align:center'>%s<br><br><b>%s</b></div></html>"
                    .formatted(t("La aplicación está abierta. Puedes minimizar esta ventana; las tareas y los correos salen mientras no la cierres."), direccion), JLabel.CENTER));
            todo.add(botones, BorderLayout.SOUTH);
            ventana.setContentPane(todo);
            ventana.getRootPane().setDefaultButton(entrar);
            ventana.pack();
            ventana.setResizable(false);
            ventana.setLocationRelativeTo(null);
            ventana.setVisible(true);
        });
    }

    static void navegar(URI direccion) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) Desktop.getDesktop().browse(direccion);
            else new ProcessBuilder("xdg-open", direccion.toString()).start(); // algunos escritorios de Linux
        } catch (IOException e) {
            System.err.println("No se ha podido abrir el navegador: " + e.getMessage());
        }
    }

    static void fallo(Exception e) {
        ponerAspecto();
        String motivo = e.getMessage() == null ? e.toString() : e.getMessage();
        JOptionPane.showMessageDialog(null, t("No se ha podido abrir la aplicación.") + "\n" + t(motivo), t("Cuadro de mando"), JOptionPane.ERROR_MESSAGE);
    }

    private static String t(String texto) {
        return TEXTOS.traducir(texto);
    }

    private static void ponerAspecto() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException e) {
            // Se queda con el aspecto de Java.
        }
    }
}
