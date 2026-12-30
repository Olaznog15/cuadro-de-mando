import { elegir, formulario, FRECUENCIAS, numero, pedir, principal, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';

let ultimoFiltro = null;

/** Al salir, la siguiente persona no hereda el filtro. */
export const olvidarFiltro = () => { ultimoFiltro = null; };

export async function verCuadro() {
  const opciones = await pedir('opciones');
  if (!opciones.visiones.length) {
    principal.replaceChildren(el('p', {}, t('sin_vision')));
    return;
  }
  const anio = new Date().getFullYear();
  const f = ultimoFiltro ?? {
    vision: String(opciones.visiones[0].id), frecuencia: 'ANUAL', desde: `${anio - 7}-01-01`, hasta: `${anio}-12-31`,
    departamento: '', empleado: '',
  };
  const resultado = el('section', { 'aria-live': 'polite' });
  const calcular = async filtro => {
    const informe = await pedir('informe?' + new URLSearchParams(filtro));
    ultimoFiltro = filtro;
    resultado.replaceChildren(...pintarInforme(informe));
  };
  principal.replaceChildren(formulario({}, calcular,
    lista(t('vision'), 'vision', elegir(opciones.visiones), f.vision),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, f.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: f.desde }),
    campo(t('hasta'), { name: 'hasta', type: 'date', value: f.hasta }),
    lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)], f.departamento),
    opciones.empleados.length
      ? lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(opciones.empleados)], f.empleado) : null,
    boton(t('calcular'))), resultado);
  await calcular(f);
}

const mostrar = r => r.estado === 'CORRECTA' ? numero.format(r.valor) : t(r.estado);
const explicar = r => [r.estado === 'CORRECTA' && r.cobertura < 100 ? t('cobertura', r.cobertura) : '', ...r.avisos].filter(Boolean).join('\n');

function celda(r) {
  const nota = explicar(r);
  return el('td', { style: { background: r.fondo, color: r.texto }, title: nota || null }, mostrar(r), nota ? ' *' : '');
}

function pintarInforme({ columnas, vision }) {
  const filas = [];
  const agregar = (nodo, nivel) => {
    filas.push(el('tr', { class: 'nivel' + nivel },
      el('td', {}, nodo.nombre, nodo.valoracion
        ? el('span', { class: nodo.valoracion, title: t(nodo.valoracion), 'aria-label': t(nodo.valoracion), role: 'img' }, nodo.valoracion === 'BUENA' ? ' ▲' : ' ▼') : null),
      el('td', {}, nodo.peso + ' %'), celda(nodo), nodo.periodos.map(celda)));
    nodo.hijos.forEach(h => agregar(h, nivel + 1));
  };
  vision.hijos.forEach(h => agregar(h, 1));
  const nota = explicar(vision);
  return [
    el('div', { class: 'vision', style: { background: vision.fondo, color: vision.texto } },
      el('div', {}, el('h2', {}, vision.nombre), nota ? el('small', {}, nota) : null), el('strong', {}, mostrar(vision))),
    el('div', { class: 'tabla', tabindex: 0 }, el('table', {},
      el('thead', {}, el('tr', {}, el('th', {}, t('vision')), el('th', {}, t('peso')), el('th', {}, t('puntuacion')), columnas.map(c => el('th', {}, c)))),
      el('tbody', {}, filas))),
  ];
}
