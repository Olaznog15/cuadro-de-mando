package cuadro.flowable;

import cuadro.procesos.Motor;
import cuadro.util.ErrorUso;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.impl.cfg.StandaloneProcessEngineConfiguration;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.image.impl.DefaultProcessDiagramGenerator;

/**
 * Procesos con Flowable, que guarda por dónde va cada uno en su propia base de datos.
 *
 * <p>Arranca la primera vez que hace falta, porque tarda unos segundos.
 */
public final class MotorFlowable implements Motor {
    /** Los dos procesos de bamboobsc, sin cambios. */
    private static final List<String> INICIALES = List.of("PDCAProjectProcess", "DFProjectPublishProcess");
    private static final double ESCALA = 2;

    private final Path archivo;
    private ProcessEngine motor;
    private boolean cerrado;

    /** @param archivo sin extensión; Flowable añade la suya */
    public MotorFlowable(Path archivo) {
        this.archivo = archivo;
    }

    @Override
    public List<Proceso> procesos() {
        return motor().getRepositoryService().createProcessDefinitionQuery().latestVersion().orderByProcessDefinitionKey().desc().list()
                .stream().map(d -> new Proceso(d.getKey(), d.getName(), d.getVersion(), motor().getRepositoryService().getBpmnModel(d.getId())
                        .getMainProcess().findFlowElementsOfType(UserTask.class).stream().map(UserTask::getName).distinct().toList())).toList();
    }

    @Override
    public void instalar(byte[] bpmn) {
        LectorBpmn.comprobar(bpmn);
        try {
            instalar(motor(), bpmn);
        } catch (FlowableException e) {
            throw new ErrorUso("El proceso tiene errores: " + e.getMessage());
        }
    }

    @Override
    public byte[] archivo(String proceso) {
        ProcessDefinition d = definicion(proceso);
        return leer(motor().getRepositoryService().getResourceAsStream(d.getDeploymentId(), d.getResourceName()));
    }

    @Override
    public byte[] diagrama(String proceso, String elemento) {
        ProcessInstance marcha = elemento == null ? null : marcha(proceso, elemento);
        var modelo = motor().getRepositoryService().getBpmnModel(marcha == null ? definicion(proceso).getId() : marcha.getProcessDefinitionId());
        List<String> actuales = marcha == null ? List.of() : motor().getRuntimeService().getActiveActivityIds(marcha.getId());
        return leer(new DefaultProcessDiagramGenerator().generateDiagram(modelo, "png", actuales, List.of(), "SansSerif", "SansSerif", "SansSerif",
                null, ESCALA, true));
    }

    @Override
    public void copiar(Path destino) {
        if (motor == null && !Files.exists(Path.of(archivo + ".mv.db"))) return;
        try (Connection c = motor().getProcessEngineConfiguration().getDataSource().getConnection(); PreparedStatement s = c.prepareStatement("BACKUP TO ?")) {
            s.setString(1, destino.toAbsolutePath().toString());
            s.execute();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void iniciar(String proceso, String elemento, Map<String, Object> variables) {
        motor().getRuntimeService().startProcessInstanceByKey(proceso, elemento, variables);
    }

    @Override
    public List<Paso> pendientes() {
        return motor().getRuntimeService().createProcessInstanceQuery().list().stream()
                .flatMap(p -> motor().getTaskService().createTaskQuery().processInstanceId(p.getId()).orderByTaskCreateTime().asc().list().stream()
                        .map(t -> new Paso(t.getId(), p.getProcessDefinitionKey(), p.getBusinessKey(), t.getName()))).toList();
    }

    @Override
    public void completar(String paso, Map<String, Object> variables) {
        motor().getTaskService().complete(paso, variables);
    }

    @Override
    public void anular(String proceso, String elemento) {
        ProcessInstance marcha = marcha(proceso, elemento);
        if (marcha != null) motor().getRuntimeService().deleteProcessInstance(marcha.getId(), "Anulado");
    }

    @Override
    public synchronized void close() {
        cerrado = true;
        if (motor != null) motor.close();
        motor = null;
    }

    private synchronized ProcessEngine motor() {
        if (cerrado) throw new IllegalStateException("La aplicación se está cerrando");
        if (motor != null) return motor;
        var configuracion = new StandaloneProcessEngineConfiguration();
        configuracion.setJdbcDriver("org.h2.Driver").setJdbcUrl("jdbc:h2:file:" + archivo.toAbsolutePath()).setJdbcUsername("sa").setJdbcPassword("");
        configuracion.setDatabaseSchemaUpdate("true").setAsyncExecutorActivate(false).setHistoryLevel(HistoryLevel.NONE);
        configuracion.setDisableIdmEngine(true).setDisableEventRegistry(true);
        ProcessEngine nuevo = configuracion.buildProcessEngine();
        for (String proceso : INICIALES) {
            if (nuevo.getRepositoryService().createProcessDefinitionQuery().processDefinitionKey(proceso).count() == 0)
                instalar(nuevo, leer(MotorFlowable.class.getResourceAsStream("/procesos/" + proceso + ".bpmn")));
        }
        motor = nuevo;
        return motor;
    }

    private static void instalar(ProcessEngine motor, byte[] bpmn) {
        motor.getRepositoryService().createDeployment().addInputStream("proceso.bpmn", new ByteArrayInputStream(bpmn)).deploy();
    }

    private ProcessDefinition definicion(String proceso) {
        ProcessDefinition d = motor().getRepositoryService().createProcessDefinitionQuery().processDefinitionKey(proceso).latestVersion().singleResult();
        if (d == null) throw new ErrorUso("No existe ese proceso");
        return d;
    }

    private ProcessInstance marcha(String proceso, String elemento) {
        return motor().getRuntimeService().createProcessInstanceQuery().processDefinitionKey(proceso).processInstanceBusinessKey(elemento).singleResult();
    }

    private static byte[] leer(InputStream entrada) {
        try (entrada) {
            return entrada.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
