# Cuadro de mando

Cuadro de mando integral (BSC) que cada persona instala en su equipo. Es una reescritura de
[bamboobsc](https://github.com/billchen198318/bamboobsc) con menos piezas y sin sus fallos de cálculo y seguridad.

En construcción: el nombre es provisional y todavía faltan funciones.

## Qué funciona

- Cálculo de KPI, objetivos, perspectivas y visión, por periodos, departamento o empleado
- Las ocho formas de agregación de bamboobsc y las fórmulas simples
- Registro de mediciones de toda la organización, de un departamento o de un empleado
- Edición de visiones, perspectivas, objetivos, KPI, pesos y fórmulas simples
- Departamentos y empleados, con su jerarquía
- Paneles con gráficos, anillo de pesos y mapa de departamentos
- Informe por departamento, informe personal, tendencias entre dos periodos e histórico diario
- Mapa estratégico y análisis DAFO
- Exportación a Excel y a PDF, desde el diálogo de impresión del navegador
- Archivos de los KPI, colores y textos de los informes
- Cuentas y roles, que pueden limitar los departamentos y empleados que se consultan

## Qué falta

- PDCA, evaluación 360, aprobaciones, tareas programadas y correo
- Pronósticos, espacios de trabajo, consultas SQL, OLAP, plantillas de informes, formularios y editor de código
- Fórmulas y agregaciones con código, integraciones y panel incrustado
- Los otros 11 idiomas y los instaladores

## Ponerlo en marcha

Hacen falta Java 25 y Maven.

    mvn package
    java -jar aplicacion/target/cuadro-de-mando.jar

Después, abre http://localhost:8321 y crea la primera cuenta. Los datos se guardan en `CuadroDeMando`, dentro de tu
carpeta personal. Se pueden cambiar la carpeta con `CUADRO_DATOS` y el puerto con `CUADRO_PUERTO`.

Para hacer una copia de seguridad, cierra la aplicación y copia esa carpeta.

## Cómo está organizado

| Carpeta | Contenido |
|---|---|
| `nucleo` | Cálculo, base de datos SQLite y cuentas. No sabe nada de la web |
| `aplicacion` | Servidor Tomcat, API y páginas, escritas en HTML, CSS y JavaScript sin compilar |

Los procesos BPMN, las plantillas de informes, las fórmulas con código, OLAP y las integraciones irán en módulos propios.

El esquema de la base de datos está en `nucleo/src/main/resources/esquema`. Para cambiarlo se añade un archivo con el
número siguiente; los ya publicados no se tocan.

## Fórmulas simples

Reciben `target` (valor objetivo) y `actual` (valor real):

    si(target = 0, no_calculable("El objetivo es 0"), actual / target * 100)

Admiten `+ - * /`, comparaciones, `y`, `o`, `no` y las funciones `si`, `abs`, `max`, `min`, `raiz`, `redondear` y
`no_calculable`.

Las fórmulas de tendencia reciben `actual` y `anterior`, las puntuaciones de los dos periodos.

## Diferencias a propósito con bamboobsc

Las pruebas comparan el cálculo con los resultados de bamboobsc 0.7.8. Solo cambia lo que era un error:

| Situación | bamboobsc | Aquí |
|---|---|---|
| KPI sin datos | Cuenta como 0 | «Sin datos»; su peso se reparte y se indica cuánto peso tenía datos |
| Fórmula que falla | Cuenta como 0, sin avisar | «Error», con el motivo |
| Pesos que no suman 100 | Inflan o reducen el resultado | Se reparten en proporción |
| Objetivo 0 en F001 | Da cifras como 600 % | No calculable, salvo que el valor real también sea 0 |
| Bajar de 80 a 0 | −80 % | −100 % |
| KPI en los que menos es mejor | Se valoran al revés | Se valoran bien |
| Día sin guardar en el histórico | Aparece como 0 | Aparece vacío |
| Límites de departamentos por rol | Solo se quitan de las listas | También se comprueban al consultar |
| Informe por departamento o personal | Muestra un semestre o el año | Muestra los dos semestres y el año |
| Consultar la API | Sin contraseña | Hace falta una cuenta con permiso |

## Licencia

Apache 2.0. Consulta `LICENSE` y `NOTICE`.
