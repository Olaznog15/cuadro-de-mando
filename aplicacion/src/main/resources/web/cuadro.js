import { pedir, principal, t } from './comun.js';
import { casilla, el } from './dom.js';
import { conInforme } from './filtro.js';
import { cabeceraVision, celda, coloresCabecera, marca, pedirAjustes, salidas, titulo } from './resultado.js';

let conDetalles = false;

export async function verCuadro() {
  const [ajustes, { adjuntos }] = await Promise.all([pedirAjustes(), pedir('adjuntos')]);
  await conInforme(principal, (resultado, informe) => {
    const tabla = el('div', { class: 'tabla', tabindex: 0 });
    const dibujar = () => tabla.replaceChildren(pintarTabla(informe, ajustes, adjuntos));
    dibujar();
    resultado.replaceChildren(cabeceraVision(informe.vision), el('div', { class: 'titulo barra' },
      casilla(t('ver_detalles'), {
        checked: conDetalles,
        onchange: evento => {
          conDetalles = evento.target.checked;
          dibujar();
        },
      }), salidas(informe.vision.nombre, resultado)), tabla);
  });
}

function pintarTabla({ columnas, vision }, ajustes, adjuntos) {
  const cabecera = coloresCabecera(ajustes);
  const filas = [];
  const agregar = (nodo, nivel) => {
    const suyos = nivel === 3 ? adjuntos.filter(a => a.kpi === nodo.id) : [];
    filas.push(el('tr', { class: 'nivel' + nivel },
      el('td', {}, nodo.nombre, marca(nodo), conDetalles ? detalles(nodo, ajustes, suyos) : null),
      el('td', {}, nodo.peso + ' %'), celda(nodo), nodo.periodos.map(celda)));
    nodo.hijos.forEach(h => agregar(h, nivel + 1));
  };
  vision.hijos.forEach(h => agregar(h, 1));
  return el('table', { 'data-hoja': vision.nombre },
    el('thead', {}, el('tr', {}, el('th', { style: cabecera }, ['PERSPECTIVA', 'OBJETIVO', 'KPI'].map(n => titulo(ajustes, n)).join(' / ')),
      ['PESO', 'PUNTUACION'].map(n => el('th', { style: cabecera }, titulo(ajustes, n))), columnas.map(c => el('th', { style: cabecera }, c)))),
    el('tbody', {}, filas));
}

function detalles(n, ajustes, adjuntos) {
  const datos = [['MAXIMO', n.maximo], ['META', n.objetivo], ['MINIMO', n.minimo], ['UNIDAD', n.unidad], ['CRITERIO', n.criterio && t(n.criterio)],
    ['CALCULO', n.agregacion && t(n.agregacion)], ['FORMULA', n.formula]].filter(([, v]) => v != null && v !== '');
  return el('small', { class: 'detalle' }, n.descripcion ? el('span', {}, n.descripcion) : null, el('span', {}, datos.map(([k, v]) => `${titulo(ajustes, k)}: ${v}`).join(' · ')),
    adjuntos.map(a => el('a', { href: 'api/adjunto?id=' + a.id, target: '_blank', rel: 'noopener' }, a.nombre)));
}
