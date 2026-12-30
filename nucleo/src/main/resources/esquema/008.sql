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

-- Claves para que otros programas usen la aplicación con los permisos de una cuenta. Solo se guarda su resumen.
CREATE TABLE llave (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL,
  usuario INTEGER NOT NULL REFERENCES usuario ON DELETE CASCADE,
  resumen TEXT NOT NULL UNIQUE,
  creada INTEGER NOT NULL,
  usada INTEGER
) STRICT;

-- Directorio de cuentas de la empresa (LDAP o Active Directory). «rol» es el de las cuentas que se crean al entrar.
CREATE TABLE directorio (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  activo INTEGER NOT NULL CHECK (activo IN (0, 1)),
  url TEXT NOT NULL,
  cuenta TEXT NOT NULL,
  clave TEXT NOT NULL,
  bases TEXT NOT NULL,
  filtro TEXT NOT NULL,
  directa TEXT NOT NULL,
  rol INTEGER REFERENCES rol ON DELETE SET NULL
) STRICT;
ALTER TABLE usuario ADD COLUMN directorio INTEGER NOT NULL DEFAULT 0 CHECK (directorio IN (0, 1));

-- Servidores de archivos y lo que se trae o se lleva a ellos. «huella» identifica a los SFTP.
CREATE TABLE servidor_archivos (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  tipo TEXT NOT NULL,
  servidor TEXT NOT NULL,
  puerto TEXT,
  usuario TEXT NOT NULL DEFAULT '',
  clave TEXT NOT NULL DEFAULT '',
  huella TEXT NOT NULL DEFAULT ''
) STRICT;
CREATE TABLE transferencia (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  servidor_archivos INTEGER NOT NULL REFERENCES servidor_archivos,
  sentido TEXT NOT NULL,
  carpeta TEXT NOT NULL DEFAULT '',
  carpeta_local TEXT NOT NULL DEFAULT '',
  nombres TEXT NOT NULL DEFAULT '',
  programa_nombres INTEGER REFERENCES programa,
  programa INTEGER REFERENCES programa,
  leer INTEGER NOT NULL DEFAULT 0,
  codificacion TEXT NOT NULL DEFAULT '',
  saltar TEXT,
  corte TEXT NOT NULL DEFAULT '',
  separador TEXT NOT NULL DEFAULT '',
  partes TEXT NOT NULL DEFAULT ''
) STRICT;
ALTER TABLE tarea ADD COLUMN transferencia INTEGER REFERENCES transferencia;

-- Una copia de seguridad al día.
INSERT OR IGNORE INTO tarea (nombre, tipo, activa, hora, minuto) VALUES ('Copia de seguridad', 'COPIA', 1, 13, 0);
