import { descargar } from './dom.js';

const texto = new TextEncoder();
const xml = s => String(s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\ufffe\uffff]/g, '')
  .replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
const CABECERA = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n';
const HOJA = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main';
const RELACIONES = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';
const relaciones = lista => CABECERA + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
  + lista.map(([tipo, destino], i) => `<Relationship Id="r${i + 1}" Type="${RELACIONES}/${tipo}" Target="${destino}"/>`).join('') + '</Relationships>';

/** Descarga un libro con una hoja por cada tabla del contenedor y otra con sus gráficos. */
export function exportar(nombre, contenedor) {
  const tablas = [...contenedor.querySelectorAll('table')];
  const imagenes = [...contenedor.querySelectorAll('.grafico, .firma')].filter(g => g.imagen).map(g => g.imagen());
  descargar(nombre + '.xlsx', new Blob([libro(tablas, imagenes)],
    { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }));
}

function libro(tablas, imagenes) {
  const estilos = nuevosEstilos();
  const hojas = tablas.map((t, i) => [t.dataset.hoja ?? 'Hoja ' + (i + 1), hojaTabla(t, estilos)]);
  if (imagenes.length) hojas.push(['Gráficos', `${CABECERA}<worksheet xmlns="${HOJA}" xmlns:r="${RELACIONES}"><sheetData/><drawing r:id="r1"/></worksheet>`]);
  const archivos = {
    '[Content_Types].xml': CABECERA + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
      + '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="png" ContentType="image/png"/>'
      + '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
      + '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
      + hojas.map((_, i) => `<Override PartName="/xl/worksheets/hoja${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join('')
      + (imagenes.length ? '<Override PartName="/xl/drawings/dibujo.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>' : '') + '</Types>',
    '_rels/.rels': relaciones([['officeDocument', 'xl/workbook.xml']]),
    'xl/workbook.xml': `${CABECERA}<workbook xmlns="${HOJA}" xmlns:r="${RELACIONES}"><sheets>`
      + hojas.map(([n], i) => `<sheet name="${xml(nombreHoja(n, i, hojas))}" sheetId="${i + 1}" r:id="r${i + 1}"/>`).join('') + '</sheets></workbook>',
    'xl/_rels/workbook.xml.rels': relaciones([...hojas.map((_, i) => ['worksheet', `worksheets/hoja${i + 1}.xml`]), ['styles', 'styles.xml']]),
    'xl/styles.xml': estilos.escribir(),
  };
  hojas.forEach(([, contenido], i) => { archivos[`xl/worksheets/hoja${i + 1}.xml`] = contenido; });
  if (imagenes.length) {
    archivos[`xl/worksheets/_rels/hoja${hojas.length}.xml.rels`] = relaciones([['drawing', '../drawings/dibujo.xml']]);
    archivos['xl/drawings/dibujo.xml'] = dibujo(imagenes);
    archivos['xl/drawings/_rels/dibujo.xml.rels'] = relaciones(imagenes.map((_, i) => ['image', `../media/imagen${i + 1}.png`]));
    imagenes.forEach((img, i) => { archivos[`xl/media/imagen${i + 1}.png`] = Uint8Array.from(atob(img.datos.split(',')[1]), c => c.charCodeAt(0)); });
  }
  return comprimir(archivos);
}

/** Excel no admite más de 31 letras, ciertos símbolos ni dos hojas con el mismo nombre. */
function nombreHoja(nombre, i, hojas) {
  const limpio = nombre.replace(/[[\]:*?/\\']/g, ' ').slice(0, 27);
  return hojas.findIndex(([n]) => n === nombre) === i ? limpio : `${limpio} ${i + 1}`;
}

const columna = n => (n >= 26 ? columna(Math.floor(n / 26) - 1) : '') + String.fromCharCode(65 + n % 26);

function hojaTabla(tabla, estilos) {
  const unidas = [];
  const anchos = [];
  const filas = [...tabla.rows].map((fila, y) => {
    let x = 0;
    return `<row r="${y + 1}">` + [...fila.cells].map(c => {
      const sitio = columna(x) + (y + 1);
      const area = c.querySelector('textarea');
      const contenido = area ? area.value : [...c.childNodes].map(n => n.ariaLabel ?? n.textContent).join(' ').replace(/[ \t]+/g, ' ').trim();
      const esNumero = c.dataset.valor !== undefined;
      if (c.colSpan > 1) unidas.push(`${sitio}:${columna(x + c.colSpan - 1)}${y + 1}`);
      else anchos[x] = Math.max(anchos[x] ?? 8, Math.min(60, esNumero ? 10 : contenido.length + 2));
      x += c.colSpan;
      const s = estilos.para(c, esNumero);
      return esNumero ? `<c r="${sitio}" s="${s}"><v>${Number(c.dataset.valor)}</v></c>`
        : `<c r="${sitio}" s="${s}" t="inlineStr"><is><t xml:space="preserve">${xml(contenido)}</t></is></c>`;
    }).join('') + '</row>';
  }).join('');
  return `${CABECERA}<worksheet xmlns="${HOJA}"><cols>`
    + Array.from(anchos, (a, i) => `<col min="${i + 1}" max="${i + 1}" width="${a ?? 8}" customWidth="1"/>`).join('') + `</cols><sheetData>${filas}</sheetData>`
    + (unidas.length ? `<mergeCells count="${unidas.length}">${unidas.map(u => `<mergeCell ref="${u}"/>`).join('')}</mergeCells>` : '') + '</worksheet>';
}

/** Junta los colores usados en las celdas; cada combinación es un estilo del libro. */
function nuevosEstilos() {
  const usados = [''];
  const argb = color => {
    const [r, g, b, a = 1] = (color.match(/[\d.]+/g) ?? []).map(Number);
    return a === 0 || b === undefined ? '' : 'FF' + [r, g, b].map(n => n.toString(16).padStart(2, '0')).join('').toUpperCase();
  };
  return {
    para(celda, esNumero) {
      const estilo = getComputedStyle(celda.querySelector('.puntos') ?? celda);
      const clave = [argb(estilo.backgroundColor), argb(estilo.color), Number(estilo.fontWeight) >= 600 ? 'b' : '', esNumero ? 'n' : ''].join('|');
      if (!usados.includes(clave)) usados.push(clave);
      return usados.indexOf(clave);
    },
    escribir() {
      const partes = usados.map(u => u ? u.split('|') : ['', '', '', '']);
      return `${CABECERA}<styleSheet xmlns="${HOJA}"><fonts count="${partes.length}">`
        + partes.map(([, tinta, negrita]) => `<font>${negrita ? '<b/>' : ''}<sz val="11"/>${tinta ? `<color rgb="${tinta}"/>` : ''}<name val="Calibri"/></font>`).join('')
        + `</fonts><fills count="${partes.length + 2}"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>`
        + partes.map(([fondo]) => fondo ? `<fill><patternFill patternType="solid"><fgColor rgb="${fondo}"/></patternFill></fill>` : '<fill><patternFill patternType="none"/></fill>').join('')
        + '</fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs>'
        + `<cellXfs count="${partes.length}">` + partes.map(([, , , num], i) => `<xf numFmtId="${num ? 4 : 0}" fontId="${i}" fillId="${i + 2}" borderId="0" xfId="0"`
          + ` applyNumberFormat="1" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="top"${num ? '' : ' wrapText="1"'}/></xf>`).join('') + '</cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>';
    },
  };
}

const EMU = 9525; // unidades de Office por píxel

function dibujo(imagenes) {
  let y = 0;
  const partes = imagenes.map((img, i) => {
    const parte = `<xdr:absoluteAnchor><xdr:pos x="0" y="${Math.round(y * EMU)}"/><xdr:ext cx="${Math.round(img.ancho * EMU)}" cy="${Math.round(img.alto * EMU)}"/>`
      + `<xdr:pic><xdr:nvPicPr><xdr:cNvPr id="${i + 1}" name="Grafico ${i + 1}" descr="${xml(img.etiqueta)}"/><xdr:cNvPicPr/></xdr:nvPicPr>`
      + `<xdr:blipFill><a:blip r:embed="r${i + 1}"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>`
      + `<xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${Math.round(img.ancho * EMU)}" cy="${Math.round(img.alto * EMU)}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr>`
      + '</xdr:pic><xdr:clientData/></xdr:absoluteAnchor>';
    y += img.alto + 20;
    return parte;
  });
  return `${CABECERA}<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="${RELACIONES}">${partes.join('')}</xdr:wsDr>`;
}

const CRC = Uint32Array.from({ length: 256 }, (_, n) => {
  for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1;
  return n;
});
const crc32 = bytes => ~bytes.reduce((c, b) => CRC[(c ^ b) & 255] ^ (c >>> 8), -1) >>> 0;

/** Un .xlsx es un ZIP. Los archivos se guardan sin comprimir, que es lo más sencillo. */
function comprimir(archivos) {
  const partes = [];
  const indice = [];
  let posicion = 0;
  const bloque = (campos, ...resto) => {
    const v = new DataView(new ArrayBuffer(campos.reduce((s, [n]) => s + n, 0)));
    let i = 0;
    for (const [n, valor] of campos) {
      if (n === 2) v.setUint16(i, valor, true); else v.setUint32(i, valor, true);
      i += n;
    }
    return [new Uint8Array(v.buffer), ...resto];
  };
  for (const [ruta, contenido] of Object.entries(archivos)) {
    const nombre = texto.encode(ruta);
    const bytes = typeof contenido === 'string' ? texto.encode(contenido) : contenido;
    // Versión, nombres en UTF-8, sin comprimir, hora 0 y fecha 1/1/1980.
    const comunes = [[2, 20], [2, 0x800], [2, 0], [2, 0], [2, 33], [4, crc32(bytes)], [4, bytes.length], [4, bytes.length], [2, nombre.length], [2, 0]];
    const parte = bloque([[4, 0x04034b50], ...comunes], nombre, bytes);
    indice.push(...bloque([[4, 0x02014b50], [2, 20], ...comunes, [2, 0], [2, 0], [2, 0], [4, 0], [4, posicion]], nombre));
    partes.push(...parte);
    posicion += parte.reduce((s, p) => s + p.length, 0);
  }
  const largo = indice.reduce((s, p) => s + p.length, 0);
  const n = Object.keys(archivos).length;
  const todo = [...partes, ...indice, ...bloque([[4, 0x06054b50], [2, 0], [2, 0], [2, n], [2, n], [4, largo], [4, posicion], [2, 0]])];
  const salida = new Uint8Array(todo.reduce((s, p) => s + p.length, 0));
  let i = 0;
  for (const p of todo) {
    salida.set(p, i);
    i += p.length;
  }
  return salida;
}
