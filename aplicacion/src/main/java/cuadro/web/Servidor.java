package cuadro.web;

import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Fichas;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Usuarios;
import jakarta.servlet.SessionTrackingMode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;

/** Tomcat con la aplicación dentro. Solo acepta conexiones de este equipo. */
public final class Servidor implements AutoCloseable {
    private static final int MINUTOS_SESION = 30;

    private final Tomcat tomcat = new Tomcat();
    private final Base base;
    private boolean cerrado;

    /** @param puerto 0 para que el sistema elija uno libre */
    public Servidor(Path datos, int puerto, Clock reloj) throws IOException, LifecycleException {
        base = new Base(datos.resolve("cuadro.db"));
        try {
            tomcat.setBaseDir(Files.createTempDirectory("cuadro-tomcat").toString());
            tomcat.setPort(puerto);
            tomcat.getConnector().setProperty("address", "127.0.0.1");
            tomcat.getConnector().setXpoweredBy(false);
            Context contexto = tomcat.addContext("", null);
            contexto.setSessionTimeout(MINUTOS_SESION);
            contexto.setUseHttpOnly(true);
            contexto.addServletContainerInitializer((_, c) -> c.setSessionTrackingModes(Set.of(SessionTrackingMode.COOKIE)), null);
            Rfc6265CookieProcessor cookies = new Rfc6265CookieProcessor();
            cookies.setSameSiteCookies("strict");
            contexto.setCookieProcessor(cookies);
            ponerFiltro(contexto, new FiltroSeguridad());
            Usuarios usuarios = new Usuarios(base, reloj);
            Tomcat.addServlet(contexto, "api", new Api(base, usuarios, new CuadroMando(base), new Fichas(base),
                    new Registro(base, reloj))).addMapping("/api/*");
            Tomcat.addServlet(contexto, "paginas", new Paginas()).addMapping("/");
            tomcat.start();
            if (tomcat.getConnector().getLocalPort() < 0)
                throw new IOException("No se puede usar el puerto " + puerto + "; quizá la aplicación ya está abierta");
        } catch (IOException | LifecycleException | RuntimeException e) {
            close();
            throw e;
        }
    }

    public int puerto() {
        return tomcat.getConnector().getLocalPort();
    }

    public void esperar() {
        tomcat.getServer().await();
    }

    @Override
    public synchronized void close() {
        if (cerrado) return;
        cerrado = true;
        try {
            tomcat.stop();
            tomcat.destroy();
        } catch (LifecycleException e) {
            System.err.println("Al cerrar el servidor: " + e.getMessage());
        } finally {
            base.close();
        }
    }

    private static void ponerFiltro(Context contexto, FiltroSeguridad filtro) {
        FilterDef definicion = new FilterDef();
        definicion.setFilterName("seguridad");
        definicion.setFilter(filtro);
        contexto.addFilterDef(definicion);
        FilterMap mapa = new FilterMap();
        mapa.setFilterName("seguridad");
        mapa.addURLPattern("/*");
        contexto.addFilterMap(mapa);
    }
}
