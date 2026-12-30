-- Roles que pueden responder cada paso de un proceso. Quien administra puede responderlos todos.
CREATE TABLE proceso_rol (
  proceso TEXT NOT NULL,
  paso TEXT NOT NULL,
  rol INTEGER NOT NULL REFERENCES rol ON DELETE CASCADE,
  PRIMARY KEY (proceso, paso, rol)
) STRICT, WITHOUT ROWID;
INSERT INTO proceso_rol (proceso, paso, rol) VALUES
  ('PDCAProjectProcess', 'Plan', 2), ('PDCAProjectProcess', 'Do', 2), ('PDCAProjectProcess', 'Check', 2),
  ('PDCAProjectProcess', 'Action', 2), ('DFProjectPublishProcess', 'To apply', 2);

-- «elemento» es el id del proyecto PDCA o de la evaluación, según «tramite».
CREATE TABLE aprobacion (
  id INTEGER PRIMARY KEY,
  tramite TEXT NOT NULL,
  elemento INTEGER NOT NULL,
  paso TEXT NOT NULL,
  aprobado INTEGER NOT NULL CHECK (aprobado IN (0, 1)),
  motivo TEXT NOT NULL,
  cuenta TEXT NOT NULL,
  instante INTEGER NOT NULL
) STRICT;
CREATE INDEX aprobacion_elemento ON aprobacion (tramite, elemento);

-- «desde», «hasta», «frecuencia», «departamento» y «empleado» indican qué mediciones acompañan al informe.
CREATE TABLE pdca (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL,
  inicio TEXT NOT NULL,
  fin TEXT NOT NULL,
  anterior INTEGER REFERENCES pdca,
  frecuencia TEXT NOT NULL,
  desde TEXT NOT NULL,
  hasta TEXT NOT NULL,
  departamento INTEGER REFERENCES departamento,
  empleado INTEGER REFERENCES empleado,
  aprobado INTEGER NOT NULL DEFAULT 0 CHECK (aprobado IN (0, 1))
) STRICT;
CREATE INDEX pdca_anterior ON pdca (anterior);

CREATE TABLE pdca_departamento (
  pdca INTEGER NOT NULL REFERENCES pdca ON DELETE CASCADE,
  departamento INTEGER NOT NULL REFERENCES departamento,
  PRIMARY KEY (pdca, departamento)
) STRICT, WITHOUT ROWID;

CREATE TABLE pdca_empleado (
  pdca INTEGER NOT NULL REFERENCES pdca ON DELETE CASCADE,
  empleado INTEGER NOT NULL REFERENCES empleado,
  PRIMARY KEY (pdca, empleado)
) STRICT, WITHOUT ROWID;

CREATE TABLE pdca_kpi (
  pdca INTEGER NOT NULL REFERENCES pdca ON DELETE CASCADE,
  kpi INTEGER NOT NULL REFERENCES kpi,
  PRIMARY KEY (pdca, kpi)
) STRICT, WITHOUT ROWID;

CREATE TABLE pdca_tarea (
  id INTEGER PRIMARY KEY,
  pdca INTEGER NOT NULL REFERENCES pdca ON DELETE CASCADE,
  fase TEXT NOT NULL CHECK (fase IN ('PLANIFICAR', 'HACER', 'VERIFICAR', 'ACTUAR')),
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL,
  inicio TEXT NOT NULL,
  fin TEXT NOT NULL
) STRICT;
CREATE INDEX pdca_tarea_pdca ON pdca_tarea (pdca);

CREATE TABLE pdca_tarea_empleado (
  tarea INTEGER NOT NULL REFERENCES pdca_tarea ON DELETE CASCADE,
  empleado INTEGER NOT NULL REFERENCES empleado,
  PRIMARY KEY (tarea, empleado)
) STRICT, WITHOUT ROWID;

-- Sin tarea, el archivo es de todo el proyecto.
CREATE TABLE pdca_adjunto (
  id INTEGER PRIMARY KEY,
  pdca INTEGER NOT NULL REFERENCES pdca ON DELETE CASCADE,
  tarea INTEGER REFERENCES pdca_tarea ON DELETE CASCADE,
  nombre TEXT NOT NULL,
  contenido BLOB NOT NULL
) STRICT;
CREATE INDEX pdca_adjunto_pdca ON pdca_adjunto (pdca);

CREATE TABLE evaluacion (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE,
  anio INTEGER NOT NULL,
  descripcion TEXT NOT NULL,
  publicada INTEGER NOT NULL DEFAULT 0 CHECK (publicada IN (0, 1))
) STRICT;

CREATE TABLE evaluacion_pregunta (
  id INTEGER PRIMARY KEY,
  evaluacion INTEGER NOT NULL REFERENCES evaluacion ON DELETE CASCADE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL
) STRICT;
CREATE INDEX evaluacion_pregunta_evaluacion ON evaluacion_pregunta (evaluacion);

CREATE TABLE evaluacion_nivel (
  evaluacion INTEGER NOT NULL REFERENCES evaluacion ON DELETE CASCADE,
  valor INTEGER NOT NULL,
  nombre TEXT NOT NULL,
  PRIMARY KEY (evaluacion, valor)
) STRICT, WITHOUT ROWID;

CREATE TABLE evaluacion_asignacion (
  id INTEGER PRIMARY KEY,
  evaluacion INTEGER NOT NULL REFERENCES evaluacion ON DELETE CASCADE,
  evaluado INTEGER NOT NULL REFERENCES empleado,
  evaluador INTEGER NOT NULL REFERENCES empleado,
  UNIQUE (evaluacion, evaluado, evaluador)
) STRICT;

CREATE TABLE evaluacion_respuesta (
  asignacion INTEGER NOT NULL REFERENCES evaluacion_asignacion ON DELETE CASCADE,
  pregunta INTEGER NOT NULL REFERENCES evaluacion_pregunta ON DELETE CASCADE,
  valor INTEGER NOT NULL,
  comentario TEXT NOT NULL,
  PRIMARY KEY (asignacion, pregunta)
) STRICT, WITHOUT ROWID;

CREATE TABLE servidor_correo (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  activo INTEGER NOT NULL CHECK (activo IN (0, 1)),
  servidor TEXT NOT NULL,
  puerto INTEGER NOT NULL,
  seguridad TEXT NOT NULL CHECK (seguridad IN ('NINGUNA', 'STARTTLS', 'TLS')),
  usuario TEXT NOT NULL,
  clave TEXT NOT NULL,
  remitente TEXT NOT NULL
) STRICT;

-- «siguiente» es el instante a partir del que se puede volver a intentar.
CREATE TABLE correo (
  id INTEGER PRIMARY KEY,
  creado INTEGER NOT NULL,
  para TEXT NOT NULL,
  asunto TEXT NOT NULL,
  html TEXT NOT NULL,
  estado TEXT NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'ENVIADO', 'FALLIDO')),
  intentos INTEGER NOT NULL DEFAULT 0,
  siguiente INTEGER NOT NULL DEFAULT 0,
  error TEXT NOT NULL DEFAULT ''
) STRICT;

-- Sin día, hora o minuto, la tarea se hace en todos. El día 1 es el lunes. «ultima» es la fecha y hora de este equipo.
-- El resto de columnas solo lo usan los avisos de puntuaciones.
CREATE TABLE tarea (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE,
  tipo TEXT NOT NULL,
  activa INTEGER NOT NULL CHECK (activa IN (0, 1)),
  dia INTEGER CHECK (dia BETWEEN 1 AND 7),
  hora INTEGER CHECK (hora BETWEEN 0 AND 23),
  minuto INTEGER CHECK (minuto BETWEEN 0 AND 59),
  avisar TEXT NOT NULL DEFAULT 'NUNCA' CHECK (avisar IN ('NUNCA', 'FALLO', 'EXITO', 'SIEMPRE')),
  contacto TEXT NOT NULL DEFAULT '',
  ultima TEXT,
  para TEXT NOT NULL DEFAULT '',
  frecuencia TEXT NOT NULL DEFAULT 'ANUAL',
  departamento INTEGER REFERENCES departamento,
  empleado INTEGER REFERENCES empleado,
  vision INTEGER REFERENCES vision ON DELETE CASCADE,
  nivel TEXT,
  minimo TEXT,
  maximo TEXT
) STRICT;
INSERT INTO tarea (id, nombre, tipo, activa, minuto) VALUES (1, 'Guardar las puntuaciones del día', 'HISTORICO', 1, 30);

CREATE TABLE tarea_ejecucion (
  id INTEGER PRIMARY KEY,
  tarea INTEGER NOT NULL REFERENCES tarea ON DELETE CASCADE,
  inicio INTEGER NOT NULL,
  fin INTEGER NOT NULL,
  error TEXT NOT NULL DEFAULT ''
) STRICT;
CREATE INDEX tarea_ejecucion_tarea ON tarea_ejecucion (tarea, inicio);

CREATE TABLE nota (
  id INTEGER PRIMARY KEY,
  usuario INTEGER NOT NULL REFERENCES usuario ON DELETE CASCADE,
  fecha TEXT NOT NULL,
  desde TEXT NOT NULL,
  hasta TEXT NOT NULL,
  titulo TEXT NOT NULL,
  texto TEXT NOT NULL,
  para TEXT NOT NULL,
  avisada INTEGER NOT NULL DEFAULT 0 CHECK (avisada IN (0, 1))
) STRICT;
CREATE INDEX nota_usuario ON nota (usuario, fecha);

-- Se enseña entre las dos fechas y, dentro de cada día, entre las dos horas. Sin usuario, es para todas las cuentas.
CREATE TABLE anuncio (
  id INTEGER PRIMARY KEY,
  titulo TEXT NOT NULL,
  texto TEXT NOT NULL,
  usuario INTEGER REFERENCES usuario ON DELETE CASCADE,
  primer_dia TEXT NOT NULL,
  ultimo_dia TEXT NOT NULL,
  desde TEXT NOT NULL,
  hasta TEXT NOT NULL
) STRICT;
