-- Informes en PDF diseñados con JasperReports. Los archivos son sus imágenes e informes interiores.
CREATE TABLE plantilla (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  fuente INTEGER REFERENCES fuente,
  texto TEXT NOT NULL,
  para_todos INTEGER NOT NULL DEFAULT 0
) STRICT;
CREATE TABLE plantilla_archivo (
  id INTEGER PRIMARY KEY,
  plantilla INTEGER NOT NULL REFERENCES plantilla ON DELETE CASCADE,
  nombre TEXT NOT NULL,
  contenido BLOB NOT NULL,
  UNIQUE (plantilla, nombre)
) STRICT;

-- Páginas propias: lo que se ve es una plantilla de FreeMarker y lo que hace, un programa.
CREATE TABLE formulario (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  pagina TEXT NOT NULL,
  lenguaje TEXT NOT NULL,
  texto TEXT NOT NULL,
  para_todos INTEGER NOT NULL DEFAULT 0
) STRICT;

-- Cubos de datos, descritos con un esquema de Mondrian, y los análisis guardados en MDX.
CREATE TABLE cubo (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  fuente INTEGER REFERENCES fuente,
  texto TEXT NOT NULL,
  para_todos INTEGER NOT NULL DEFAULT 0
) STRICT;
CREATE TABLE analisis (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  cubo INTEGER NOT NULL REFERENCES cubo,
  texto TEXT NOT NULL,
  para_todos INTEGER NOT NULL DEFAULT 0
) STRICT;
