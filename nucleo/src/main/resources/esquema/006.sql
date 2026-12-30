-- Bases de datos ajenas que se pueden consultar.
CREATE TABLE fuente (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE,
  url TEXT NOT NULL,
  usuario TEXT NOT NULL,
  clave TEXT NOT NULL
) STRICT;

-- Sin fuente, consulta los datos de esta aplicación.
CREATE TABLE consulta (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE,
  fuente INTEGER REFERENCES fuente,
  sql TEXT NOT NULL,
  grafico TEXT NOT NULL,
  para_todos INTEGER NOT NULL
) STRICT;

-- Columnas que se dibujan: una da los nombres y la otra, los valores.
CREATE TABLE consulta_serie (
  consulta INTEGER NOT NULL REFERENCES consulta ON DELETE CASCADE,
  posicion INTEGER NOT NULL,
  etiqueta TEXT NOT NULL,
  valor TEXT NOT NULL,
  PRIMARY KEY (consulta, posicion)
) STRICT, WITHOUT ROWID;

CREATE TABLE espacio (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL UNIQUE,
  descripcion TEXT NOT NULL
) STRICT;

-- La consulta y la dirección solo se usan en los tipos que las necesitan.
CREATE TABLE espacio_panel (
  espacio INTEGER NOT NULL REFERENCES espacio ON DELETE CASCADE,
  posicion INTEGER NOT NULL,
  tipo TEXT NOT NULL,
  titulo TEXT NOT NULL,
  ancho INTEGER NOT NULL CHECK (ancho IN (1, 2)),
  consulta INTEGER REFERENCES consulta,
  direccion TEXT NOT NULL,
  PRIMARY KEY (espacio, posicion)
) STRICT, WITHOUT ROWID;
