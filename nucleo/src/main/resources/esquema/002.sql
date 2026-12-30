-- Un departamento y un empleado pueden depender de varios superiores, como en bamboobsc.
CREATE TABLE departamento_superior (
  departamento INTEGER NOT NULL REFERENCES departamento ON DELETE CASCADE,
  superior INTEGER NOT NULL REFERENCES departamento,
  PRIMARY KEY (departamento, superior)
) STRICT, WITHOUT ROWID;
INSERT INTO departamento_superior SELECT id, superior FROM departamento WHERE superior IS NOT NULL;
ALTER TABLE departamento DROP COLUMN superior;
ALTER TABLE departamento ADD COLUMN descripcion TEXT NOT NULL DEFAULT '';
ALTER TABLE departamento ADD COLUMN direccion TEXT NOT NULL DEFAULT '';
ALTER TABLE departamento ADD COLUMN latitud TEXT;
ALTER TABLE departamento ADD COLUMN longitud TEXT;

CREATE TABLE empleado_superior (
  empleado INTEGER NOT NULL REFERENCES empleado ON DELETE CASCADE,
  superior INTEGER NOT NULL REFERENCES empleado,
  PRIMARY KEY (empleado, superior)
) STRICT, WITHOUT ROWID;

ALTER TABLE formula ADD COLUMN descripcion TEXT NOT NULL DEFAULT '';
ALTER TABLE kpi ADD COLUMN activo INTEGER NOT NULL DEFAULT 1 CHECK (activo IN (0, 1));
-- Si se admiten mediciones propias de cada departamento o empleado asignado.
ALTER TABLE kpi ADD COLUMN por_departamento INTEGER NOT NULL DEFAULT 1 CHECK (por_departamento IN (0, 1));
ALTER TABLE kpi ADD COLUMN por_empleado INTEGER NOT NULL DEFAULT 1 CHECK (por_empleado IN (0, 1));

INSERT INTO rol_permiso (rol, permiso) VALUES (1, 'EDITAR'), (2, 'EDITAR');
