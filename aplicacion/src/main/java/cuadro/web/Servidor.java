package cuadro.web;

import cuadro.archivos.Transferencias;
import cuadro.archivos.remoto.ConectorRemoto;
import cuadro.avisos.Agenda;
import cuadro.avisos.Correo;
import cuadro.avisos.Tareas;
import cuadro.codigo.ProcesoAparte;
import cuadro.consultas.Consultas;
import cuadro.cuadromando.Ajustes;
import cuadro.cuadromando.Ajustes.Ajuste;
import cuadro.cuadromando.CuadroMando;
import cuadro.cuadromando.Disenos;
import cuadro.cuadromando.Espacios;
import cuadro.cuadromando.Fichas;
import cuadro.cuadromando.Historico;
import cuadro.datos.Base;
import cuadro.datos.Copias;
import cuadro.datos.Registro;
import cuadro.flowable.MotorFlowable;
import cuadro.procesos.Aprobaciones;
import cuadro.procesos.Motor;
import cuadro.programas.Interprete;
import cuadro.programas.Programas;
import cuadro.seguridad.Llaves;
import cuadro.seguridad.Usuarios;
import cuadro.smtp.CarteroSmtp;
import jakarta.servlet.SessionTrackingMode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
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
    private static final int SEGUNDOS_TAREAS = 60;
    private static final Duration LIMITE_FORMULAS = Duration.ofSeconds(10);
    private static final Duration LIMITE_DOCUMENTOS = Duration.ofMinutes(1);
    private static final Duration LIMITE_TAREAS = Duration.ofMinutes(10);

    private final Tomcat tomcat = new Tomcat();
    private final Base base;
    private final Motor motor;
    private final Consultas consultas;
    /** Cada uno en su proceso, para que lo que tarda no haga esperar a lo demás. */
    private final Interprete formulas;
    private final Interprete documentos;
    private final Interprete tareasConCodigo;
    private final ScheduledExecutorService segundoPlano = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory());
    private boolean cerrado;

    /** @param puerto 0 para que el sistema elija uno libre */
    public Servidor(Path datos, int puerto, Clock reloj) throws IOException, LifecycleException {
        Copias.recuperar(datos, reloj);
        base = new Base(datos.resolve("cuadro.db"));
        motor = new MotorFlowable(datos.resolve("procesos"));
        consultas = new Consultas(base, datos.resolve("controladores"));
        Path lenguajes = datos.resolve("lenguajes");
        formulas = new ProcesoAparte(datos.resolve("cuadro.db"), lenguajes, LIMITE_FORMULAS);
        documentos = new ProcesoAparte(datos.resolve("cuadro.db"), lenguajes, LIMITE_DOCUMENTOS);
        tareasConCodigo = new ProcesoAparte(datos.resolve("cuadro.db"), lenguajes, LIMITE_TAREAS);
        Clock local = reloj.withZone(ZoneId.systemDefault());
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
            Programas programas = new Programas(base, formulas);
            CuadroMando cuadro = new CuadroMando(base, programas);
            Historico historico = new Historico(base, cuadro);
            Usuarios usuarios = new Usuarios(base, reloj);
            Registro registro = new Registro(base, reloj);
            Llaves llaves = new Llaves(base, usuarios, reloj);
            Correo correo = new Correo(base, new CarteroSmtp(), local);
            Ajustes ajustes = new Ajustes(base);
            Copias copias = new Copias(base, motor::copiar, datos, () -> ajustes.leer().get(Ajuste.CARPETA_COPIAS), local);
            Transferencias transferencias = new Transferencias(base, new ConectorRemoto(), tareasConCodigo, datos.resolve("archivos"), local);
            Tareas tareas = new Tareas(base, historico, ajustes, correo, tareasConCodigo, transferencias, copias::hacer, local, ajustes::textos);
            Agenda agenda = new Agenda(base, correo);
            Api api = new Api(base, usuarios, llaves, consultas, new Fichas(base, programas), cuadro, historico, registro, List.of(
                    new ApiProgramas(programas, registro).rutas(),
                    new ApiDisenos(new Disenos(base, consultas, documentos), registro).rutas(),
                    new ApiConexiones(usuarios, llaves, transferencias, registro).rutas(),
                    new ApiCopias(copias, registro).rutas(),
                    new ApiMejora(base, new Aprobaciones(base, motor, local), motor, usuarios, cuadro, registro).rutas(),
                    new ApiAvisos(agenda, tareas, correo, ajustes, usuarios, registro, local).rutas(),
                    new ApiConsultas(consultas, new Espacios(base), registro).rutas()));
            Tomcat.addServlet(contexto, "api", api).addMapping("/api/*");
            Tomcat.addServlet(contexto, "soap", new Soap(api)).addMapping("/soap");
            Tomcat.addServlet(contexto, "paginas", new Paginas()).addMapping("/");
            tomcat.start();
            if (tomcat.getConnector().getLocalPort() < 0)
                throw new IOException("No se puede usar el puerto " + puerto + "; quizá la aplicación ya está abierta");
            segundoPlano.scheduleWithFixedDelay(() -> {
                intentar(tareas::hacerPendientes);
                intentar(() -> agenda.avisar(LocalDateTime.now(local)));
                intentar(correo::enviarPendientes);
            }, SEGUNDOS_TAREAS / 2, SEGUNDOS_TAREAS, TimeUnit.SECONDS);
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
        segundoPlano.close();
        try {
            tomcat.stop();
            tomcat.destroy();
        } catch (LifecycleException e) {
            System.err.println("Al cerrar el servidor: " + e.getMessage());
        } finally {
            formulas.close();
            documentos.close();
            tareasConCodigo.close();
            consultas.close();
            motor.close();
            base.close();
        }
    }

    /** Un fallo se anota y no impide los trabajos siguientes. */
    private static void intentar(Runnable trabajo) {
        try {
            trabajo.run();
        } catch (RuntimeException e) {
            System.err.println("En segundo plano: " + e);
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
