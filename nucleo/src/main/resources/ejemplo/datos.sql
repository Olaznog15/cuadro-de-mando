-- Organización inventada para probar la aplicación. Las cifras proceden de los datos de ejemplo de bamboobsc (Apache 2.0).
INSERT INTO departamento (id, codigo, nombre) VALUES (1, 'DIR', 'Dirección'), (2, 'VEN', 'Ventas'), (3, 'PER', 'Personas');
INSERT INTO departamento_superior (departamento, superior) VALUES (2, 1), (3, 1);
INSERT INTO vision (id, codigo, nombre, contenido) VALUES (1, 'VIS-1', 'Visión de ejemplo', 'Crecer de forma sostenible, con clientes satisfechos y un buen lugar de trabajo.');
INSERT INTO perspectiva (id, vision, codigo, nombre, peso, objetivo, minimo) VALUES (1, 1, 'PER-1', 'Financiera', '25', '100', '50');
INSERT INTO objetivo (id, perspectiva, codigo, nombre, peso, objetivo, minimo) VALUES (1, 1, 'OBJ-1', 'Aumentar la facturación', '50', '70', '30');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (1, 1, 'KPI-1', 'Ventas', '100', '%', 1, 'AVG_001', '200', '50', '10', 'MAYOR_MEJOR', 'OBJETIVO', '0');
INSERT INTO objetivo (id, perspectiva, codigo, nombre, peso, objetivo, minimo) VALUES (2, 1, 'OBJ-2', 'Invertir', '50', '100', '60');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (2, 2, 'KPI-2', 'Fondo de inversión', '50', '%', 1, 'AVG_001', '150', '100', '50', 'MAYOR_MEJOR', 'OBJETIVO', '0');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (3, 2, 'KPI-3', 'Proyectos en países en desarrollo', '50', '%', 1, 'AVG_001', '150', '100', '50', 'MAYOR_MEJOR', 'OBJETIVO', '0');
INSERT INTO perspectiva (id, vision, codigo, nombre, peso, objetivo, minimo) VALUES (2, 1, 'PER-2', 'Clientes', '25', '100', '70');
INSERT INTO objetivo (id, perspectiva, codigo, nombre, peso, objetivo, minimo) VALUES (3, 2, 'OBJ-3', 'Aumentar los clientes', '100', '100', '50');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (4, 3, 'KPI-4', 'Expansión en Asia-Pacífico', '100', '%', 1, 'AVG_001', '150', '100', '60', 'MAYOR_MEJOR', 'OBJETIVO', '0');
INSERT INTO perspectiva (id, vision, codigo, nombre, peso, objetivo, minimo) VALUES (3, 1, 'PER-3', 'Procesos internos', '25', '90', '40');
INSERT INTO objetivo (id, perspectiva, codigo, nombre, peso, objetivo, minimo) VALUES (4, 3, 'OBJ-4', 'Mejorar la organización', '100', '100', '50');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (5, 4, 'KPI-5', 'Cierre de sedes con pérdidas', '100', 'puntos', 1, 'AVG_001', '150', '100', '50', 'MENOR_MEJOR', 'OBJETIVO', '0');
INSERT INTO perspectiva (id, vision, codigo, nombre, peso, objetivo, minimo) VALUES (4, 1, 'PER-4', 'Aprendizaje y crecimiento', '25', '100', '55');
INSERT INTO objetivo (id, perspectiva, codigo, nombre, peso, objetivo, minimo) VALUES (5, 4, 'OBJ-5', 'Mejorar las capacidades', '100', '100', '50');
INSERT INTO kpi (id, objetivo_estrategico, codigo, nombre, peso, unidad, formula, agregacion, maximo, objetivo, minimo, criterio, comparar_con, margen) VALUES (6, 5, 'KPI-6', 'Formación', '100', 'sesiones', 1, 'AVG_001', '150', '70', '30', 'CERCANO_MEJOR', 'OBJETIVO', '5');
INSERT INTO kpi_departamento (kpi, departamento) VALUES (1, 1), (1, 2), (2, 1), (3, 1), (4, 1), (4, 2), (4, 3), (5, 1), (5, 2), (6, 1), (6, 2), (6, 3);
INSERT INTO medicion (kpi, frecuencia, fecha, objetivo, real) VALUES
  (1, 'ANUAL', '2014-01-01', '100', '64'),
  (1, 'ANUAL', '2015-01-01', '100', '55'),
  (1, 'ANUAL', '2016-01-01', '100', '57'),
  (1, 'ANUAL', '2017-01-01', '100', '61'),
  (1, 'ANUAL', '2018-01-01', '100', '70'),
  (1, 'ANUAL', '2019-01-01', '100', '67'),
  (1, 'ANUAL', '2020-01-01', '100', '61'),
  (1, 'ANUAL', '2021-01-01', '100', '57'),
  (2, 'ANUAL', '2014-01-01', '100', '75'),
  (2, 'ANUAL', '2015-01-01', '100', '63'),
  (2, 'ANUAL', '2016-01-01', '100', '65'),
  (2, 'ANUAL', '2017-01-01', '100', '67'),
  (2, 'ANUAL', '2018-01-01', '100', '69'),
  (2, 'ANUAL', '2019-01-01', '100', '72'),
  (2, 'ANUAL', '2020-01-01', '100', '51'),
  (2, 'ANUAL', '2021-01-01', '100', '42'),
  (3, 'ANUAL', '2014-01-01', '100', '71'),
  (3, 'ANUAL', '2015-01-01', '100', '48'),
  (3, 'ANUAL', '2016-01-01', '100', '55'),
  (3, 'ANUAL', '2017-01-01', '100', '60'),
  (3, 'ANUAL', '2018-01-01', '100', '65'),
  (3, 'ANUAL', '2019-01-01', '100', '57'),
  (3, 'ANUAL', '2020-01-01', '100', '51'),
  (3, 'ANUAL', '2021-01-01', '100', '39'),
  (4, 'ANUAL', '2014-01-01', '100', '81'),
  (4, 'ANUAL', '2015-01-01', '100', '66'),
  (4, 'ANUAL', '2016-01-01', '100', '70'),
  (4, 'ANUAL', '2017-01-01', '100', '74'),
  (4, 'ANUAL', '2018-01-01', '100', '78'),
  (4, 'ANUAL', '2019-01-01', '100', '71'),
  (4, 'ANUAL', '2020-01-01', '100', '66'),
  (4, 'ANUAL', '2021-01-01', '100', '62'),
  (5, 'ANUAL', '2014-01-01', '100', '90'),
  (5, 'ANUAL', '2015-01-01', '100', '70'),
  (5, 'ANUAL', '2016-01-01', '100', '75'),
  (5, 'ANUAL', '2017-01-01', '100', '79'),
  (5, 'ANUAL', '2018-01-01', '100', '84'),
  (5, 'ANUAL', '2019-01-01', '100', '76'),
  (5, 'ANUAL', '2020-01-01', '100', '70'),
  (5, 'ANUAL', '2021-01-01', '100', '58'),
  (6, 'ANUAL', '2014-01-01', '100', '97'),
  (6, 'ANUAL', '2015-01-01', '100', '81'),
  (6, 'ANUAL', '2016-01-01', '100', '86'),
  (6, 'ANUAL', '2017-01-01', '100', '90'),
  (6, 'ANUAL', '2018-01-01', '100', '89'),
  (6, 'ANUAL', '2019-01-01', '100', '80'),
  (6, 'ANUAL', '2020-01-01', '100', '77'),
  (6, 'ANUAL', '2021-01-01', '100', '83');

INSERT INTO pronostico (codigo, nombre, coeficiente_1, coeficiente_2, coeficiente_3, diferencias, periodos, frecuencia, desde, hasta) VALUES
  ('PRO-1', 'Los próximos tres años', '0.05', '0.3', '-0.25', '1', '3', 'ANUAL', '2017-01-01', '2021-12-31');
