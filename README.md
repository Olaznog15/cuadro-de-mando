# Cuadro de mando

Cuadro de mando integral (BSC) que cada persona instala en su equipo. Es una reescritura de
[bamboobsc](https://github.com/billchen198318/bamboobsc) con menos piezas y sin sus fallos de cálculo y seguridad.

Hace lo mismo que bamboobsc, con unas pocas diferencias: [qué cambia](#qué-cambia-respecto-a-bamboobsc).
El nombre es provisional y todavía no hay una versión publicada.

## Qué funciona

- Cálculo de KPI, objetivos, perspectivas y visión, por periodos, departamento o empleado
- Las ocho formas de agregación de bamboobsc y las fórmulas simples
- Registro de mediciones de toda la organización, de un departamento o de un empleado
- Edición de visiones, perspectivas, objetivos, KPI, pesos y fórmulas simples
- Departamentos y empleados, con su organigrama
- Paneles con gráficos, anillo de pesos y mapa de departamentos
- Informe por departamento, informe personal, tendencias entre dos periodos e histórico diario
- Pronósticos ARIMA de las puntuaciones
- Consultas SQL guardadas, con gráficos, sobre estos datos o los de otras bases
- Espacios de trabajo con los paneles que se elijan, incluidos páginas y código de otras webs
- Informes propios en PDF, diseñados con Jaspersoft Studio
- Formularios propios, con su página y su programa
- Cubos OLAP: cruce de dimensiones, detalle, orden, gráfico y consultas MDX
- Fórmulas, cálculos y programas con código en Groovy, BeanShell, Python o R, con editor y prueba
- Mapa estratégico y análisis DAFO
- Exportación a Excel y a PDF, desde el diálogo de impresión del navegador
- Importación y exportación en CSV de fichas y mediciones
- Archivos de los KPI, firma, colores y textos de los informes y diseño de los correos
- Cuentas y roles, que pueden limitar los departamentos y empleados que se consultan
- Proyectos PDCA y evaluación 360, con aprobación por pasos según un proceso BPMN que se puede cambiar
- Tareas programadas, correo, agenda de notas y anuncios
- Uso desde otros programas, por una API web o por SOAP, con una clave para cada uno
- Entrada con las cuentas de la empresa, en LDAP o Active Directory
- Transferencias de archivos con servidores SFTP, FTPS y FTP, a mano o a una hora
- Registro de quién ha entrado y qué ha cambiado
- Copias de seguridad diarias, que se recuperan desde la propia aplicación
- Español, inglés, alemán, francés, italiano, portugués, ruso, árabe, japonés y chino en la interfaz, los avisos y los correos

## Qué cambia respecto a bamboobsc

- El panel de Twitter es ahora un panel para el código que dan X, YouTube y otras webs. Lo que se vea depende de cada una.
- Los menús, los programas y sus permisos no se registran a mano: hay un menú fijo y cuatro permisos (ver, medir, editar y
  administrar), además del límite de departamentos y empleados.
- La web aparte para el móvil no hace falta, porque la misma se adapta a la pantalla.
- No están las pantallas internas de la plataforma: sitios de aplicación, «beans», textos de los mensajes, presentación del proyecto y
  generador de código para programadores.
- Las plantillas de los informes y de los formularios usan un formato más reciente.
- Los datos no se importan de una instalación de bamboobsc.

## Ponerlo en marcha

Hacen falta Java 25 y Maven.

    mvn package
    java -jar aplicacion/target/cuadro-de-mando.jar

Después, abre http://localhost:8321 y crea la primera cuenta. Los datos se guardan en `CuadroDeMando`, dentro de tu
carpeta personal. Se pueden cambiar la carpeta con `CUADRO_DATOS` y el puerto con `CUADRO_PUERTO`.

### Copias de seguridad

Cada día se guarda una copia de todos los datos y se conservan las 14 últimas. En Ajustes se pueden guardar en otro disco, bajar y
recuperar. No incluyen las subcarpetas `archivos`, `controladores` y `lenguajes`.

### Instaladores

`instalador/crear.sh 1.0.0`, después de `mvn package`, crea el del sistema en el que se ejecuta: `.msi` en Windows (con WiX), `.dmg`
en macOS y `.deb` en Linux. Llevan su propio Java. GitHub crea los de Windows, Linux y los dos tipos de Mac con la acción «Instaladores». No están firmados, así que
Windows y macOS avisan la primera vez que se abren.

## Cómo está organizado

| Carpeta | Contenido |
|---|---|
| `nucleo` | Cálculo, base de datos SQLite, cuentas, proyectos y avisos. No sabe nada de la web |
| `procesos` | Motor de procesos Flowable, con su propia base de datos H2 |
| `correo` | Envío por SMTP |
| `archivos` | Conexión con servidores SFTP, FTPS y FTP |
| `codigo` | Código en Groovy, BeanShell, Python y R, informes en PDF, formularios y cubos, en un proceso aparte |
| `instalador` | Creación de los instaladores |
| `aplicacion` | Servidor Tomcat, API y páginas, escritas en HTML, CSS y JavaScript sin compilar |

La carpeta `repositorio` guarda cuatro bibliotecas que ya no están en Maven Central.

El esquema de la base de datos está en `nucleo/src/main/resources/esquema`. Para cambiarlo se añade un archivo con el
número siguiente; los ya publicados no se tocan.

## Idiomas

Los textos están en `aplicacion/src/main/resources/web/textos`, un archivo por idioma. Para añadir otro, copia `en.json`,
tradúcelo y añade su línea en `IDIOMAS`, en `idioma.js`. Las pruebas comprueban que no falte ningún texto en inglés y
alemán. Los datos que escribe cada persona no se traducen.

## Procesos y correo

Los procesos que se suban solo pueden usar tareas de usuario, decisiones con comparaciones sencillas, inicio y fin. Así
un archivo ajeno no puede ejecutar código.

La contraseña del correo se guarda sin cifrar en la carpeta de datos, porque hace falta para enviar. Conviene usar una
contraseña de aplicación. Las tareas y los correos solo salen mientras la aplicación está abierta; lo que tocaba con ella
cerrada se hace una vez al abrirla.

## Consultas a otras bases de datos

SQLite y H2 funcionan sin instalar nada. Para las demás, copia el archivo `.jar` de su controlador JDBC en la subcarpeta
`controladores` de la carpeta de datos. Las consultas solo leen, paran a los 30 segundos y enseñan como mucho 5000 filas. Las
que usan los datos de esta aplicación no pueden ver contraseñas, notas privadas ni respuestas de evaluaciones.

## Código

Solo quien administra puede escribirlo. Se ejecuta en otro proceso, que se para si una fórmula tarda más de 10 segundos o un
programa programado más de 10 minutos, pero tiene los permisos de este equipo: usa solo código en el que confíes. Python es la
versión 2.7 (Jython), como en bamboobsc. Para usar R, copia el archivo `renjin-script-engine` en la subcarpeta `lenguajes` de la
carpeta de datos; no viene incluido porque su licencia es GPL.

## Informes propios, formularios y cubos

Los crea quien administra, en Consultas, y puede ofrecerlos a todas las cuentas. Al crear uno aparece un ejemplo que ya funciona.

- **Informes:** archivos `.jrxml` de Jaspersoft Studio 7. Los de versiones anteriores hay que abrirlos y guardarlos con esa
  versión. Los parámetros se preguntan antes de hacerlo y también pueden ir en la dirección:
  `api/plantillas/pdf?id=1&NOMBRE=valor`.
- **Formularios:** una página en HTML con marcas de FreeMarker y un programa que se hace al abrirla y con cada botón.
- **Cubos:** un esquema de Mondrian 3 sobre estos datos o los de otra base.

## Otros programas, cuentas de la empresa y archivos

- **Otros programas:** en Automatización se crea una clave por programa, que actúa con los permisos de una cuenta. Va en la
  cabecera `Authorization: Bearer CLAVE`, o como contraseña en la autenticación básica. Sirve para todas las direcciones de
  `api/`, menos para cambiar contraseñas o crear otras claves. Para SOAP, la descripción está en `soap?wsdl`. Solo se atiende a
  programas de este mismo equipo.
- **Cuentas de la empresa:** usa `ldaps://`; con `ldap://` las contraseñas viajan sin cifrar. Siempre queda al menos una cuenta de
  administración con contraseña propia, por si el directorio falla.
- **Archivos:** los que llegan se dejan en la subcarpeta `archivos` de la carpeta de datos, si no se indica otra. Un programa los
  recibe en `archivos`, una lista con `nombre` y `ruta` y, si se pide, `texto` y `filas`. La primera vez que se conecta con un
  servidor SFTP se apunta su huella, y después no se conecta si cambia.

Estas contraseñas se guardan sin cifrar en la carpeta de datos, igual que la del correo.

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
| Pronóstico con dos o más diferencias | Corrige con los errores de la primera | Corrige con los de la diferencia pedida |
| Pronóstico con periodos sin datos | Cuentan como 0 | Se avisa de qué periodo falta |
| Archivo CSV con filas mal | Guarda las demás | No guarda ninguna y dice qué corregir |
| KPI en los que menos es mejor | Se valoran al revés | Se valoran bien |
| Día sin guardar en el histórico | Aparece como 0 | Aparece vacío |
| Límites de departamentos por rol | Solo se quitan de las listas | También se comprueban al consultar |
| Informe por departamento o personal | Muestra un semestre o el año | Muestra los dos semestres y el año |
| Rechazar un paso de aprobación | El motivo es opcional | El motivo es obligatorio |
| Correo que no se puede enviar | Se insiste hasta fin de mes y se abandona sin avisar | Se intenta 8 veces, cada vez más espaciadas, y se puede reintentar |
| Consultar la API | Sin contraseña | Hace falta una cuenta con permiso |

## Licencia

Apache 2.0. Consulta `LICENSE` y `NOTICE`.
