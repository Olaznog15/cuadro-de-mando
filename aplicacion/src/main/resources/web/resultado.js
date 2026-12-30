import { numero, pedir, t, traducir } from './comun.js';
import { boton, el } from './dom.js';
import { exportar } from './excel.js';

const mostrar = r => r.estado === 'CORRECTA' ? numero.format(r.valor) : t(r.estado);
const explicar = r => [r.estado === 'CORRECTA' && r.cobertura < 100 ? t('cobertura', r.cobertura) : '', ...r.avisos.map(traducir)].filter(Boolean).join('\n');

/** Celda con una puntuación. El valor exacto va aparte para que Excel lo reciba como número. */
export function celda(r) {
  const nota = explicar(r);
  return el('td', { style: { background: r.fondo ?? '', color: r.texto ?? '' }, title: nota || null, 'data-valor': r.valor },
    mostrar(r), nota ? ' *' : '');
}

export function cabeceraVision(vision) {
  const nota = explicar(vision);
  return el('div', { class: 'vision', style: { background: vision.fondo, color: vision.texto } },
    el('div', {}, el('h2', {}, vision.nombre), nota ? el('small', {}, nota) : null), el('strong', {}, mostrar(vision)));
}

export const marca = nodo => nodo.valoracion
  ? el('span', { class: nodo.valoracion, title: t(nodo.valoracion), 'aria-label': t(nodo.valoracion), role: 'img' }, nodo.valoracion === 'BUENA' ? ' ▲' : ' ▼')
  : null;

export const pedirAjustes = async () => (await pedir('ajustes')).ajustes;

/** Título que ha puesto la organización o, si no ha puesto ninguno, el normal. */
export const titulo = (ajustes, nombre) => ajustes['TITULO_' + nombre] || t('TITULO_' + nombre);

export const coloresCabecera = ajustes => ({ background: ajustes.CABECERA_FONDO, color: ajustes.CABECERA_TEXTO });

/** Botones para llevarse lo que hay en el contenedor. El PDF se guarda desde el diálogo de impresión. */
export const salidas = (nombre, contenedor) => el('div', { class: 'acciones salidas' },
  boton(t('excel'), { type: 'button', class: 'discreto', onclick: () => exportar(nombre, contenedor) }),
  boton(t('imprimir'), { type: 'button', class: 'discreto', onclick: () => print() }));
