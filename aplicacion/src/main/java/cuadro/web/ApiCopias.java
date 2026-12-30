package cuadro.web;

import cuadro.datos.Copias;
import cuadro.datos.Registro;
import cuadro.seguridad.Permiso;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Map;

/** Parte de la API de las copias de seguridad. Llevan todos los datos, así que otro programa no las puede bajar ni recuperar. */
final class ApiCopias {
    private final Copias copias;
    private final Registro registro;

    ApiCopias(Copias copias, Registro registro) {
        this.copias = copias;
        this.registro = registro;
    }

    Map<String, Ruta> rutas() {
        return Map.of(
                "GET /copias", new Ruta(Permiso.ADMINISTRAR, _ -> Map.of("copias", copias.listar(), "carpeta", copias.carpeta().toAbsolutePath().toString(), "preparada", copias.preparada())),
                "POST /copias/hacer", new Ruta(Permiso.ADMINISTRAR, p -> anotar(p, "HACER_COPIA", copias.hacer().nombre())),
                "GET /copias/bajar", Ruta.enPersona(Permiso.ADMINISTRAR, this::bajar),
                "POST /copias/recuperar", Ruta.enPersona(Permiso.ADMINISTRAR, this::recuperar),
                "POST /copias/subir", Ruta.enPersona(Permiso.ADMINISTRAR, this::subir),
                "POST /copias/cancelar", Ruta.enPersona(Permiso.ADMINISTRAR, _ -> {
                    copias.cancelar();
                    return Map.of();
                }));
    }

    private Object bajar(Peticion p) {
        var ruta = copias.ruta(p.datos().texto("nombre"));
        anotar(p, "BAJAR_COPIA", p.datos().texto("nombre"));
        return Archivo.de(ruta);
    }

    private Object recuperar(Peticion p) {
        String nombre = p.datos().texto("nombre");
        try (InputStream copia = Files.newInputStream(copias.ruta(nombre))) {
            copias.preparar(copia);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return anotar(p, "RECUPERAR_COPIA", nombre);
    }

    /** El cuerpo de la petición es el archivo; no tiene límite de tamaño porque lleva todos los datos. */
    private Object subir(Peticion p) {
        try {
            copias.preparar(p.http().getInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return anotar(p, "RECUPERAR_COPIA", "");
    }

    private Object anotar(Peticion p, String accion, String detalle) {
        registro.anotar(p.usuario().cuenta(), accion, detalle);
        return Map.of();
    }
}
