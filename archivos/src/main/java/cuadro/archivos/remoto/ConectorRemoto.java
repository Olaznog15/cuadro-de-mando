package cuadro.archivos.remoto;

import cuadro.archivos.Conector;

/** Elige cómo conectarse según el tipo de servidor. */
public final class ConectorRemoto implements Conector {
    static final int LIMITE_MS = 15_000;

    @Override
    public Conexion abrir(Servidor s, String carpeta) throws Exception {
        return s.tipo() == Tipo.SFTP ? new Sftp(s, carpeta) : new Ftp(s, carpeta);
    }
}
