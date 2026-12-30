ALTER TABLE tendencia ADD COLUMN lenguaje TEXT NOT NULL DEFAULT 'SIMPLE';

-- Formas de resumir varias mediciones escritas con código. Si un KPI tiene una, se usa en lugar de «agregacion».
CREATE TABLE agregacion (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  lenguaje TEXT NOT NULL,
  texto TEXT NOT NULL
) STRICT;
ALTER TABLE kpi ADD COLUMN agregacion_propia INTEGER REFERENCES agregacion;

-- Código para las tareas programadas. Con «momento» y «sobre», también se hace al guardar esa clase de ficha.
CREATE TABLE programa (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  lenguaje TEXT NOT NULL,
  texto TEXT NOT NULL,
  momento TEXT NOT NULL DEFAULT '' CHECK (momento IN ('', 'ANTES', 'DESPUES')),
  sobre TEXT NOT NULL DEFAULT ''
) STRICT;
ALTER TABLE tarea ADD COLUMN programa INTEGER REFERENCES programa;
