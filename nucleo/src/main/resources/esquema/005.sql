-- Pronósticos. Cada uno recuerda también el filtro con el que se abre.
CREATE TABLE pronostico (
  id INTEGER PRIMARY KEY,
  codigo TEXT NOT NULL UNIQUE,
  nombre TEXT NOT NULL,
  descripcion TEXT NOT NULL DEFAULT '',
  coeficiente_1 TEXT NOT NULL,
  coeficiente_2 TEXT NOT NULL,
  coeficiente_3 TEXT NOT NULL,
  diferencias TEXT NOT NULL,
  periodos TEXT NOT NULL,
  frecuencia TEXT NOT NULL,
  desde TEXT NOT NULL,
  hasta TEXT NOT NULL,
  departamento INTEGER REFERENCES departamento ON DELETE SET NULL,
  empleado INTEGER REFERENCES empleado ON DELETE SET NULL
) STRICT;
