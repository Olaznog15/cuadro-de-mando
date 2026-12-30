import { t } from './idioma.js';

/** Con qué se empieza al crear un informe, un formulario, un cubo o un análisis. Funciona tal cual, para partir de algo que ya va. */
export const ejemplos = () => ({
  PLANTILLA: { texto: `<jasperReport name="kpi" language="java" pageWidth="595" pageHeight="842" columnWidth="515" leftMargin="40" rightMargin="40" topMargin="40" bottomMargin="40">
  <parameter name="TEXTO" class="java.lang.String">
    <description><![CDATA[${t('ejemplo_contiene')}]]></description>
    <defaultValueExpression><![CDATA[""]]></defaultValueExpression>
  </parameter>
  <query language="sql"><![CDATA[
    SELECT p.nombre AS perspectiva, k.nombre AS kpi, k.objetivo, k.unidad
    FROM kpi k JOIN objetivo o ON o.id = k.objetivo_estrategico JOIN perspectiva p ON p.id = o.perspectiva
    WHERE k.nombre LIKE '%' || $P{TEXTO} || '%' ORDER BY p.id, k.nombre]]></query>
  <field name="perspectiva" class="java.lang.String"/>
  <field name="kpi" class="java.lang.String"/>
  <field name="objetivo" class="java.lang.String"/>
  <field name="unidad" class="java.lang.String"/>
  <group name="perspectiva">
    <expression><![CDATA[$F{perspectiva}]]></expression>
    <groupHeader>
      <band height="34">
        <element kind="textField" fontName="DejaVu Sans" x="0" y="10" width="515" height="20" bold="true" fontSize="12.0"><expression><![CDATA[$F{perspectiva}]]></expression></element>
      </band>
    </groupHeader>
  </group>
  <title height="50">
    <element kind="staticText" fontName="DejaVu Sans" x="0" y="0" width="515" height="30" bold="true" fontSize="20.0"><text><![CDATA[${t('ejemplo_informe')}]]></text></element>
  </title>
  <detail>
    <band height="20">
      <element kind="textField" fontName="DejaVu Sans" x="10" y="0" width="395" height="18"><expression><![CDATA[$F{kpi}]]></expression></element>
      <element kind="textField" fontName="DejaVu Sans" x="405" y="0" width="110" height="18" hTextAlign="Right"><expression><![CDATA[$F{objetivo} + " " + $F{unidad}]]></expression></element>
    </band>
  </detail>
  <pageFooter height="20">
    <element kind="textField" fontName="DejaVu Sans" x="0" y="0" width="515" height="18" hTextAlign="Right"><expression><![CDATA[$V{PAGE_NUMBER}]]></expression></element>
  </pageFooter>
</jasperReport>` },
  FORMULARIO: { lenguaje: 'GROOVY',
    pagina: `<h2>${t('ejemplo_lista')}</h2>
<div class="linea"><label>${t('campo_nombre')} <input name="nombre"></label> <button name="crear">${t('ejemplo_agregar')}</button></div>
<div class="tabla"><table>
  <tbody>
  <#list datos.lista as fila>
    <tr><td>\${fila.nombre}</td><td><button name="borrar \${fila.id}" class="discreto">${t('eliminar')}</button></td></tr>
  </#list>
  </tbody>
</table></div>`,
    texto: `import groovy.sql.Sql

def bd = new Sql(conexion)
resultado = ''
bd.execute('CREATE TABLE IF NOT EXISTS propia_lista (id INTEGER PRIMARY KEY, nombre TEXT NOT NULL)')
if (accion == 'crear' && datos.nombre) {
    bd.execute('INSERT INTO propia_lista (nombre) VALUES (?)', [datos.nombre])
    resultado = '${t('guardado')}'
}
if (accion.startsWith('borrar ')) {
    bd.execute('DELETE FROM propia_lista WHERE id = ?', [accion.substring(7) as long])
    resultado = '${t('eliminado')}'
}
datos.lista = bd.rows('SELECT id, nombre FROM propia_lista ORDER BY nombre')` },
  CUBO: { texto: `<Schema name="KPI">
  <Cube name="KPI">
    <View alias="medicion">
      <SQL dialect="generic"><![CDATA[
        SELECT p.nombre AS perspectiva, k.nombre AS kpi, ifnull(d.nombre, '–') AS departamento, ifnull(e.nombre, '–') AS empleado, m.frecuencia,
          substr(m.fecha, 1, 4) AS anio, substr(m.fecha, 6, 2) AS mes, CAST(m.objetivo AS REAL) AS objetivo, CAST(m.real AS REAL) AS alcanzado
        FROM medicion m JOIN kpi k ON k.id = m.kpi JOIN objetivo o ON o.id = k.objetivo_estrategico JOIN perspectiva p ON p.id = o.perspectiva
        LEFT JOIN departamento d ON d.id = m.departamento LEFT JOIN empleado e ON e.id = m.empleado]]></SQL>
    </View>
    <Dimension name="${t('kpi')}">
      <Hierarchy hasAll="true"><Level name="${t('TITULO_PERSPECTIVA')}" column="perspectiva"/><Level name="${t('kpi')}" column="kpi"/></Hierarchy>
    </Dimension>
    <Dimension name="${t('ejemplo_fecha')}">
      <Hierarchy hasAll="true"><Level name="${t('anio')}" column="anio"/><Level name="${t('mes')}" column="mes"/></Hierarchy>
    </Dimension>
    <Dimension name="${t('frecuencia')}">
      <Hierarchy hasAll="true"><Level name="${t('frecuencia')}" column="frecuencia"/></Hierarchy>
    </Dimension>
    <Dimension name="${t('departamento')}">
      <Hierarchy hasAll="true"><Level name="${t('departamento')}" column="departamento"/></Hierarchy>
    </Dimension>
    <Dimension name="${t('empleado')}">
      <Hierarchy hasAll="true"><Level name="${t('empleado')}" column="empleado"/></Hierarchy>
    </Dimension>
    <Measure name="${t('ejemplo_real')}" column="alcanzado" aggregator="avg" formatString="#,##0.0"/>
    <Measure name="${t('ejemplo_objetivo')}" column="objetivo" aggregator="avg" formatString="#,##0.0"/>
    <Measure name="${t('ejemplo_mediciones')}" column="alcanzado" aggregator="count" formatString="0"/>
  </Cube>
</Schema>` },
});
