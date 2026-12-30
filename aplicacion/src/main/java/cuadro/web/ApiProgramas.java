package cuadro.web;

import cuadro.calculo.ErrorFormula;
import cuadro.datos.Registro;
import cuadro.programas.Lenguaje;
import cuadro.programas.Programas;
import cuadro.seguridad.Permiso;
import cuadro.util.ErrorUso;
import cuadro.util.Json;
import java.util.LinkedHashMap;
import java.util.Map;

/** Parte de la API que prueba fórmulas y programas sin guardarlos. */
final class ApiProgramas {
    private static final int TEXTO_MAXIMO = 10_000;

    private final Programas programas;
    private final Registro registro;

    ApiProgramas(Programas programas, Registro registro) {
        this.programas = programas;
        this.registro = registro;
    }

    Map<String, Ruta> rutas() {
        return Map.of("POST /programas/probar", new Ruta(Permiso.EDITAR, this::probar));
    }

    private Object probar(Peticion p) {
        Datos d = p.datos();
        Lenguaje lenguaje = d.opcion("lenguaje", Lenguaje.class);
        String texto = d.textoLibre("texto", TEXTO_MAXIMO);
        if (lenguaje != Lenguaje.SIMPLE) {
            if (!p.usuario().permisos().contains(Permiso.ADMINISTRAR)) throw new ErrorUso("Solo quien administra puede escribir código");
            registro.anotar(p.usuario().cuenta(), "PROBAR_CODIGO", texto);
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        try {
            var r = programas.probar(lenguaje, texto, variables(d.textoLibre("variables", TEXTO_MAXIMO)));
            respuesta.put("valor", r.valor());
            respuesta.put("variables", r.variables());
            respuesta.put("salida", r.salida());
        } catch (ErrorFormula e) {
            respuesta.put("error", e.getMessage());
        }
        return respuesta;
    }

    private static Map<String, Object> variables(String json) {
        try {
            return json.isBlank() ? Map.of() : Json.leerObjeto(json);
        } catch (IllegalArgumentException e) {
            throw new ErrorUso(e.getMessage());
        }
    }
}
