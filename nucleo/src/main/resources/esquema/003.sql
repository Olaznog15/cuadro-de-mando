-- Reciben la puntuación actual y la anterior de un KPI. Sin fórmula propia, se usa la variación en porcentaje.
CREATE TABLE tendencia (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  texto TEXT NOT NULL
) STRICT;
ALTER TABLE kpi ADD COLUMN tendencia INTEGER REFERENCES tendencia;

CREATE TABLE adjunto (
  id INTEGER PRIMARY KEY,
  kpi INTEGER NOT NULL REFERENCES kpi ON DELETE CASCADE,
  nombre TEXT NOT NULL,
  contenido BLOB NOT NULL
) STRICT;
CREATE INDEX adjunto_kpi ON adjunto (kpi);

-- Puntuación de cada día. «elemento» es el id en la tabla que indica «nivel».
CREATE TABLE historico (
  nivel TEXT NOT NULL CHECK (nivel IN ('VISION', 'PERSPECTIVA', 'OBJETIVO', 'KPI')),
  elemento INTEGER NOT NULL,
  frecuencia TEXT NOT NULL,
  departamento INTEGER REFERENCES departamento ON DELETE CASCADE,
  empleado INTEGER REFERENCES empleado ON DELETE CASCADE,
  fecha TEXT NOT NULL,
  valor TEXT NOT NULL
) STRICT;
CREATE UNIQUE INDEX historico_unico
  ON historico (fecha, nivel, elemento, frecuencia, ifnull(departamento, 0), ifnull(empleado, 0));

-- Sin departamento, el análisis es de toda la organización.
CREATE TABLE dafo (
  perspectiva INTEGER NOT NULL REFERENCES perspectiva,
  departamento INTEGER REFERENCES departamento,
  tipo TEXT NOT NULL CHECK (tipo IN ('FORTALEZA', 'DEBILIDAD', 'OPORTUNIDAD', 'AMENAZA')),
  texto TEXT NOT NULL
) STRICT;
CREATE UNIQUE INDEX dafo_unico ON dafo (perspectiva, ifnull(departamento, 0), tipo);

CREATE TABLE mapa_posicion (
  objetivo INTEGER PRIMARY KEY REFERENCES objetivo ON DELETE CASCADE,
  x INTEGER NOT NULL,
  y INTEGER NOT NULL
) STRICT;

CREATE TABLE mapa_flecha (
  origen INTEGER NOT NULL REFERENCES objetivo ON DELETE CASCADE,
  destino INTEGER NOT NULL REFERENCES objetivo ON DELETE CASCADE,
  PRIMARY KEY (origen, destino),
  CHECK (origen <> destino)
) STRICT, WITHOUT ROWID;

-- Solo se guardan los ajustes que la persona ha cambiado.
CREATE TABLE ajuste (
  clave TEXT PRIMARY KEY,
  valor TEXT NOT NULL
) STRICT, WITHOUT ROWID;

-- Un rol con alguna fila aquí limita los departamentos y empleados que se pueden consultar.
CREATE TABLE rol_departamento (
  rol INTEGER NOT NULL REFERENCES rol ON DELETE CASCADE,
  departamento INTEGER NOT NULL REFERENCES departamento,
  PRIMARY KEY (rol, departamento)
) STRICT, WITHOUT ROWID;

CREATE TABLE rol_empleado (
  rol INTEGER NOT NULL REFERENCES rol ON DELETE CASCADE,
  empleado INTEGER NOT NULL REFERENCES empleado,
  PRIMARY KEY (rol, empleado)
) STRICT, WITHOUT ROWID;

-- Por debajo del primer tramo se usa su color, así que no hace falta un número tan bajo.
UPDATE color SET desde = -1000 WHERE desde = -1000000000;
