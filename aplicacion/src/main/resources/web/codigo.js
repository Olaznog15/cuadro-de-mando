import { accion, intentar, pedir, t, traducir } from './comun.js';
import { el } from './dom.js';

const MODOS = { SIMPLE: 'python', GROOVY: 'groovy', BEANSHELL: 'text/x-java', PYTHON: 'python', R: 'r', SQL: 'sql', HTML: 'htmlmixed', XML: 'xml' };
/** Los campos de código que no tienen lenguaje porque siempre es el mismo. */
const FIJOS = { 'PLANTILLA.texto': 'XML', 'FORMULARIO.pagina': 'HTML', 'CUBO.texto': 'XML', 'ANALISIS.texto': 'SQL' };
/** Datos con los que se prueba cada clase de ficha. */
const KPI = { nombre: 'KPI', unidad: '%', peso: 100, maximo: 100, objetivo: 80, minimo: 50 };
const PRUEBAS = {
  FORMULA: { target: 80, actual: 60, kpi: KPI },
  TENDENCIA: { actual: 60, anterior: 50 },
  AGREGACION: { valores: [75, 80], mediciones: [{ fecha: '2026-01-01', objetivo: 80, real: 60 }, { fecha: '2026-02-01', objetivo: 80, real: 64 }], frecuencia: 'MES', kpi: KPI },
  PROGRAMA: { valores: { nombre: 'KPI', objetivo: 80 }, usuario: 'admin' },
  FORMULARIO: { accion: '', datos: {}, usuario: 'admin' },
};
/** Lo que cada clase de programa puede cambiar, para enseñarlo al probar. */
const CAMBIAN = { PROGRAMA: 'valores', FORMULARIO: 'datos' };

let cargado;
/** CodeMirror solo se descarga al abrir un editor. */
const cargar = () => cargado ??= new Promise((listo, fallo) => {
  document.head.append(el('link', { rel: 'stylesheet', href: 'externo/codemirror.css' }),
    el('script', { src: 'externo/codemirror.js', onload: () => listo(window.CodeMirror), onerror: fallo }));
});

/** Pone colores y números de línea a un cuadro de texto que ya está en la página. Si no se puede, sigue siendo un cuadro de texto. */
export async function conColores(area, modo, entero = true) {
  const CodeMirror = await cargar();
  if (!area.isConnected) return null;
  const editor = CodeMirror.fromTextArea(area, { mode: MODOS[modo], lineNumbers: true, matchBrackets: true, lineWrapping: true, indentUnit: 4, viewportMargin: entero ? Infinity : 10,
    screenReaderLabel: area.getAttribute('aria-label'), extraKeys: { Tab: false, 'Shift-Tab': false } });
  area.required = false; // está oculto y el navegador no podría señalarlo; el servidor avisa si falta
  editor.on('change', () => editor.save());
  if (!entero) editor.getWrapperElement().classList.add('largo');
  return { modo: nuevo => editor.setOption('mode', MODOS[nuevo]), poner: texto => editor.setValue(texto) };
}

/** Editor de un texto que no es un programa. También se puede traer de un archivo. */
function editorFijo(tipo, modo, etiqueta, nombre, valor) {
  const area = el('textarea', { name: nombre, rows: 16, class: 'codigo', spellcheck: 'false', required: true, 'aria-label': etiqueta }, valor ?? '');
  let editor;
  setTimeout(async () => { editor = await conColores(area, modo, false); });
  return el('div', {}, el('span', { class: 'etiqueta' }, etiqueta), area, el('p', { class: 'nota' }, t('ayuda_' + tipo + '_' + nombre)),
    el('label', { class: 'subir' }, t('traer_archivo'), el('input', { type: 'file', onchange: ({ target }) => intentar(async () => {
      if (target.files[0]) editor.poner(await target.files[0].text());
    }) })));
}

/** Editor de un campo de código, con una prueba debajo. El lenguaje es el campo «lenguaje» del mismo formulario. */
export function editorCodigo(tipo, nombre, valor) {
  const fijo = FIJOS[`${tipo}.${nombre}`];
  const etiqueta = t(fijo ? `etiqueta_${tipo}` : ['FORMULA', 'TENDENCIA'].includes(tipo) ? 'campo_texto' : 'codigo_programa');
  if (fijo) return editorFijo(tipo, fijo, etiqueta, nombre, valor);
  const area = el('textarea', { name: nombre, rows: 8, class: 'codigo', spellcheck: 'false', required: true, 'aria-label': etiqueta }, valor ?? '');
  const datos = el('textarea', { rows: 6, class: 'codigo', spellcheck: 'false' }, JSON.stringify(PRUEBAS[tipo], null, 1));
  const resultado = el('output', { class: 'resultado codigo' });
  const probar = async () => {
    const { lenguaje } = area.form.elements;
    const r = await pedir('programas/probar', { lenguaje: lenguaje.value, texto: area.value, variables: datos.value });
    resultado.className = 'resultado codigo' + (r.error ? ' MALA' : '');
    resultado.textContent = r.error ? traducir(r.error)
      : [r.salida, r.valor == null ? '' : `${t('resultado')}: ${typeof r.valor === 'object' ? JSON.stringify(r.valor) : r.valor}`,
        CAMBIAN[tipo] && r.variables[CAMBIAN[tipo]] ? JSON.stringify(r.variables[CAMBIAN[tipo]], null, 1) : ''].filter(Boolean).join('\n') || t('bien');
  };
  // El formulario se pone en la página justo después de crear sus campos.
  setTimeout(async () => {
    const { lenguaje } = area.form.elements;
    const editor = await conColores(area, lenguaje.value);
    lenguaje.addEventListener('change', () => editor?.modo(lenguaje.value));
  });
  return el('div', {}, el('span', { class: 'etiqueta' }, etiqueta), area, el('p', { class: 'nota' }, t('ayuda_' + tipo)),
    el('details', {}, el('summary', {}, t('probar')), el('label', {}, t('datos_prueba'), datos), el('div', { class: 'acciones' }, accion('probar', probar)), resultado));
}
