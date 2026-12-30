-- Los importes y porcentajes se guardan como texto para no perder decimales.
-- Las fechas son AAAA-MM-DD y los instantes, segundos desde 1970.

CREATE TABLE usuario (
  id INTEGER PRIMARY KEY,
  cuenta TEXT NOT NULL UNIQUE COLLATE NOCASE,
  nombre TEXT NOT NULL,
  clave TEXT NOT NULL,
  activo INTEGER NOT NULL DEFAULT 1 CHECK (activo IN (0, 1)),
  fallos INTEGER NOT NULL DEFAULT 0,
  bloqueado_hasta INTEGER NOT NULL DEFAULT 0,
  sesion INTEGER NOT NULL DEFAULT 1
) STRICT;

CREATE TABLE rol (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE COLLATE NOCASE
) STRICT;

CREATE TABLE rol_permiso (
  rol INTEGER NOT NULL REFERENCES rol ON DELETE CASCADE,
  permiso TEXT NOT NULL,
  PRIMARY KEY (rol, permiso)
) STRICT, WITHOUT ROWID;

CREATE TABLE usuario_rol (
  usuario INTEGER NOT NULL REFERENCES usuario ON DELETE CASCADE,
  rol INTEGER NOT NULL REFERENCES rol,
  PRIMARY KEY (usuario, rol)
) STRICT, WITHOUT ROWID;

CREATE TABLE registro (
  id INTEGER PRIMARY KEY,
  instante INTEGER NOT NULL,
  cuenta TEXT NOT NULL,
  accion TEXT NOT NULL,
  detalle TEXT NOT NULL
) STRICT;

CREATE TABLE departamento (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  superior INTEGER REFERENCES departamento
) STRICT;

CREATE TABLE empleado (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  cargo TEXT NOT NULL DEFAULT '',
  usuario INTEGER UNIQUE REFERENCES usuario ON DELETE SET NULL
) STRICT;

CREATE TABLE empleado_departamento (
  empleado INTEGER NOT NULL REFERENCES empleado ON DELETE CASCADE,
  departamento INTEGER NOT NULL REFERENCES departamento,
  PRIMARY KEY (empleado, departamento)
) STRICT, WITHOUT ROWID;

CREATE TABLE vision (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  contenido TEXT NOT NULL DEFAULT ''
) STRICT;

CREATE TABLE perspectiva (
  id INTEGER PRIMARY KEY,
  vision INTEGER NOT NULL REFERENCES vision,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  peso TEXT NOT NULL,
  objetivo TEXT NOT NULL,
  minimo TEXT NOT NULL
) STRICT;
CREATE INDEX perspectiva_vision ON perspectiva (vision);

CREATE TABLE objetivo (
  id INTEGER PRIMARY KEY,
  perspectiva INTEGER NOT NULL REFERENCES perspectiva,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  peso TEXT NOT NULL,
  objetivo TEXT NOT NULL,
  minimo TEXT NOT NULL
) STRICT;
CREATE INDEX objetivo_perspectiva ON objetivo (perspectiva);

CREATE TABLE formula (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  lenguaje TEXT NOT NULL DEFAULT 'SIMPLE',
  texto TEXT NOT NULL
) STRICT;

CREATE TABLE kpi (
  id INTEGER PRIMARY KEY,
  objetivo_estrategico INTEGER NOT NULL REFERENCES objetivo,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  peso TEXT NOT NULL,
  unidad TEXT NOT NULL DEFAULT '',
  formula INTEGER NOT NULL REFERENCES formula,
  agregacion TEXT NOT NULL,
  maximo TEXT NOT NULL,
  objetivo TEXT NOT NULL,
  minimo TEXT NOT NULL,
  criterio TEXT NOT NULL CHECK (criterio IN ('MAYOR_MEJOR', 'MENOR_MEJOR', 'CERCANO_MEJOR')),
  comparar_con TEXT NOT NULL CHECK (comparar_con IN ('OBJETIVO', 'MINIMO')),
  margen TEXT NOT NULL DEFAULT '0'
) STRICT;
CREATE INDEX kpi_objetivo ON kpi (objetivo_estrategico);

CREATE TABLE kpi_departamento (
  kpi INTEGER NOT NULL REFERENCES kpi ON DELETE CASCADE,
  departamento INTEGER NOT NULL REFERENCES departamento,
  PRIMARY KEY (kpi, departamento)
) STRICT, WITHOUT ROWID;

CREATE TABLE kpi_empleado (
  kpi INTEGER NOT NULL REFERENCES kpi ON DELETE CASCADE,
  empleado INTEGER NOT NULL REFERENCES empleado,
  PRIMARY KEY (kpi, empleado)
) STRICT, WITHOUT ROWID;

-- Una medición es de toda la organización, de un departamento o de un empleado.
CREATE TABLE medicion (
  id INTEGER PRIMARY KEY,
  kpi INTEGER NOT NULL REFERENCES kpi ON DELETE CASCADE,
  frecuencia TEXT NOT NULL,
  fecha TEXT NOT NULL,
  departamento INTEGER REFERENCES departamento,
  empleado INTEGER REFERENCES empleado,
  objetivo TEXT NOT NULL,
  real TEXT NOT NULL,
  CHECK (departamento IS NULL OR empleado IS NULL)
) STRICT;
CREATE UNIQUE INDEX medicion_unica
  ON medicion (kpi, frecuencia, fecha, ifnull(departamento, 0), ifnull(empleado, 0));

CREATE TABLE color (
  desde INTEGER PRIMARY KEY,
  texto TEXT NOT NULL,
  fondo TEXT NOT NULL
) STRICT;

INSERT INTO rol (id, nombre) VALUES (1, 'Administración'), (2, 'Edición'), (3, 'Consulta');
INSERT INTO rol_permiso (rol, permiso) VALUES
  (1, 'ADMINISTRAR'), (1, 'MEDIR'), (1, 'VER'),
  (2, 'MEDIR'), (2, 'VER'),
  (3, 'VER');

-- Cada color vale desde su puntuación hasta la del siguiente. Los fondos son los de bamboobsc;
-- algunos textos se han oscurecido para que se lean bien.
INSERT INTO color (desde, texto, fondo) VALUES
  (-1000000000, '#ffffff', '#c00a0a'),
  (0, '#a30000', '#ffdddd'), (20, '#800000', '#ffdddd'),
  (30, '#0043a7', '#fde68a'), (50, '#00224e', '#fde68a'),
  (60, '#083f52', '#97e2ff'), (80, '#3f5220', '#e8fde2'),
  (101, '#1e2e04', '#e8fde2'), (201, '#1b2c04', '#cbdfac');
