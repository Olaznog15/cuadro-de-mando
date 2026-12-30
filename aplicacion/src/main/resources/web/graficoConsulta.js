import { nada, t } from './comun.js';
import { el } from './dom.js';
import { AYUDA, cifra, ejeTexto, ejeValor, grafico } from './graficos.js';

/** En este orden se distinguen también con daltonismo. */
export const COLORES = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17', '#6a4ce2', '#ec4647'];
const SECTORES = 7;

/** Dibuja una consulta como se haya guardado. */
export function dibujar({ nombre, grafico: tipo, series }, datos) {
  if (!datos.filas.length) return nada('sin_filas');
  if (tipo === 'TABLA') return tablaDatos(nombre, datos);
  const posicion = c => datos.columnas.indexOf(c);
  const falta = series.flatMap(s => [s.etiqueta, s.valor]).find(c => posicion(c) < 0);
  if (falta) return el('p', { class: 'MALA' }, t('falta_columna', falta));
  // Si un nombre se repite, sus valores se suman.
  const grupos = series.map(s => {
    const valores = new Map();
    for (const f of datos.filas) valores.set(String(f[posicion(s.etiqueta)] ?? '–'), (valores.get(String(f[posicion(s.etiqueta)] ?? '–')) ?? 0) + Number(f[posicion(s.valor)] ?? 0));
    return { nombre: s.valor, valores };
  });
  if (grupos.some(g => [...g.valores.values()].some(Number.isNaN))) return el('p', { class: 'MALA' }, t('no_son_numeros'));
  return tipo === 'TARTA' ? el('div', { class: 'paneles' }, grupos.map(g => tarta(g))) : ejes(nombre, tipo, grupos);
}

function ejes(nombre, tipo, grupos) {
  const nombres = [...new Set(grupos.flatMap(g => [...g.valores.keys()]))];
  return grafico({
    color: COLORES, legend: { show: grupos.length > 1, type: 'scroll', top: 0, icon: 'roundRect' }, grid: { left: 8, right: 16, top: grupos.length > 1 ? 36 : 12, bottom: 8, containLabel: true },
    tooltip: { ...AYUDA, trigger: 'axis', valueFormatter: cifra }, xAxis: ejeTexto(nombres), yAxis: ejeValor(),
    series: grupos.slice(0, COLORES.length).map(g => ({
      type: tipo === 'BARRAS' ? 'bar' : 'line', name: g.nombre, data: nombres.map(n => g.valores.get(n) ?? null), barMaxWidth: 28, symbolSize: 8, lineStyle: { width: 2 },
      itemStyle: { borderRadius: tipo === 'BARRAS' ? [4, 4, 0, 0] : 0 }, areaStyle: tipo === 'AREA' ? { opacity: 0.15 } : undefined,
    })),
  }, { alto: 320, etiqueta: nombre });
}

/** Los sectores más pequeños se juntan en uno. */
export function tarta({ nombre, valores }) {
  const orden = [...valores].sort((a, b) => b[1] - a[1]);
  const resto = orden.slice(SECTORES).reduce((s, [, v]) => s + v, 0);
  const datos = [...orden.slice(0, SECTORES).map(([name, value]) => ({ name, value })), ...(resto ? [{ name: t('otros'), value: resto, itemStyle: { color: '#9db0b6' } }] : [])];
  return el('article', { class: 'panel' }, el('h3', {}, nombre), grafico({
    color: COLORES, tooltip: { ...AYUDA, valueFormatter: cifra },
    series: [{ type: 'pie', radius: ['45%', '72%'], itemStyle: { borderColor: '#fff', borderWidth: 2 }, label: { formatter: '{b}\n{d} %', color: '#1c2b30' }, data: datos }],
  }, { alto: 260, etiqueta: nombre }));
}

export const tablaDatos = (nombre, { columnas, filas, cortado }) => el('div', {}, el('div', { class: 'tabla separado', tabindex: 0 }, el('table', { 'data-hoja': nombre, class: 'compacta' },
  el('thead', {}, el('tr', {}, columnas.map(c => el('th', {}, c)))),
  el('tbody', {}, filas.map(f => el('tr', {}, f.map(v => typeof v === 'number' ? el('td', { 'data-valor': v }, Number.isInteger(v) ? v : cifra(v)) : el('td', { class: 'izquierda' }, v == null ? '' : String(v)))))))),
cortado ? el('p', { class: 'nota' }, t('cortado', filas.length)) : null);
