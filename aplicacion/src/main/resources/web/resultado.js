import { numero, pedir, t, traducir } from './comun.js';
import { boton, el } from './dom.js';
import { exportar } from './excel.js';
import { anillo, chispa, icono } from './iconos.js';

const mostrar = r => r.estado === 'CORRECTA' ? numero.format(r.valor) : t(r.estado);
const explicar = r => [r.estado === 'CORRECTA' && r.cobertura < 100 ? t('cobertura', r.cobertura) : '', ...r.avisos.map(traducir)].filter(Boolean).join('\n');

/** Celda con una puntuación. El valor exacto va aparte para que Excel lo reciba como número. */
export function celda(r) {
  const nota = explicar(r);
  const vacia = r.estado === 'SIN_DATOS';
  return el('td', { title: nota || (vacia ? t(r.estado) : null), 'data-valor': r.valor }, vacia ? el('span', { class: 'vacia', 'aria-label': t(r.estado) }, '–') : insignia(r, nota));
}

/** Puntuación con el color de su tramo. */
export const insignia = (r, aviso = explicar(r)) => el('span', { class: 'puntos', style: { background: r.fondo ?? '', color: r.texto ?? '' }, title: aviso || null }, mostrar(r), aviso ? ' *' : '');
/** El color del tramo, más intenso para que se vea en líneas y barras. */
export const tono = r => `oklch(from ${r.fondo} calc(l - .22) calc(c + .07) h)`;

/** Cambio entre los dos últimos periodos con datos; null si no los hay. */
export function cambio(nodo) {
  const [antes, ahora] = nodo.periodos.map(p => p.valor).filter(v => v != null).slice(-2);
  if (ahora == null) return null;
  const d = ahora - antes;
  return el('span', { class: 'cambio', title: t('cambio_anterior') }, icono(d > 0 ? 'sube' : d < 0 ? 'baja' : 'igual'), numero.format(Math.abs(d)));
}

export function cabeceraVision(vision) {
  const nota = explicar(vision);
  return el('div', { class: 'vision' },
    el('div', {}, el('h1', {}, vision.nombre), vision.descripcion ? el('p', {}, vision.descripcion) : null, nota ? el('small', {}, nota) : null),
    el('div', { class: 'total' }, anillo(vision.valor, tono(vision)), el('strong', {}, mostrar(vision))),
    el('div', { class: 'marcha' }, chispa(vision.periodos.map(p => p.valor), { ancho: 220, alto: 64, relleno: true }), cambio(vision)));
}

export const marca = nodo => nodo.valoracion
  ? ['\u00a0', el('span', { class: 'marca ' + nodo.valoracion, title: t(nodo.valoracion), 'aria-label': t(nodo.valoracion), role: 'img' }, icono(nodo.valoracion === 'BUENA' ? 'bien' : 'mal'))]
  : null;

export const pedirAjustes = async () => (await pedir('ajustes')).ajustes;

/** Título que ha puesto la organización o, si no ha puesto ninguno, el normal. */
export const titulo = (ajustes, nombre) => ajustes['TITULO_' + nombre] || t('TITULO_' + nombre);

export const coloresCabecera = ajustes => ({ background: ajustes.CABECERA_FONDO, color: ajustes.CABECERA_TEXTO });

/** Botones para llevarse lo que hay en el contenedor. El PDF se guarda desde el diálogo de impresión. */
export const salidas = (nombre, contenedor) => el('div', { class: 'acciones salidas' },
  el('button', { type: 'button', class: 'simple', onclick: () => exportar(nombre, contenedor) }, icono('excel'), t('excel')),
  el('button', { type: 'button', class: 'simple', onclick: () => print() }, icono('imprimir'), t('imprimir')));
