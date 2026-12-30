package cuadro.web;

import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Historico;
import cuadro.datos.Base;
import cuadro.datos.Registro;
import cuadro.seguridad.Usuarios;
import jakarta.servlet.SessionTrackingMode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;

/** Tomcat con la aplicación dentro. Solo acepta conexiones de este equipo. */
public final class Servidor implements AutoCloseable {
    private static final int MINUTOS_SESION = 30;
    /** El último guardado del día es el que queda. */
    private static final int MINUTOS_HISTORICO = 30;

    private final Tomcat tomcat = new Tomcat();
    private final Base base;
    private final ScheduledExecutorService tareas = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory());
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
            CuadroMando cuadro = new CuadroMando(base);
            Historico historico = new Historico(base, cuadro);
            Usuarios usuarios = new Usuarios(base, reloj);
            Tomcat.addServlet(contexto, "api", new Api(base, usuarios, cuadro, historico, new Registro(base, reloj))).addMapping("/api/*");
            Tomcat.addServlet(contexto, "paginas", new Paginas()).addMapping("/");
            tomcat.start();
            if (tomcat.getConnector().getLocalPort() < 0)
                throw new IOException("No se puede usar el puerto " + puerto + "; quizá la aplicación ya está abierta");
            tareas.scheduleWithFixedDelay(() -> guardarHistorico(historico, LocalDate.now(reloj.withZone(ZoneId.systemDefault()))),
                    1, MINUTOS_HISTORICO, TimeUnit.MINUTES);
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
        tareas.close();
        try {
            tomcat.stop();
            tomcat.destroy();
        } catch (LifecycleException e) {
            System.err.println("Al cerrar el servidor: " + e.getMessage());
        } finally {
            base.close();
        }
    }

    /** Un fallo se anota y no impide los guardados siguientes. */
    private void guardarHistorico(Historico historico, LocalDate hoy) {
        try {
            historico.guardar(hoy, new Ajustes(base).diasHistorico());
        } catch (RuntimeException e) {
            System.err.println("Al guardar el histórico: " + e);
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
