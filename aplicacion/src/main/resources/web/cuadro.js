import { numero, pedir, principal, t } from './comun.js';
import { casilla, el } from './dom.js';
import { conInforme } from './filtro.js';
import { anillo, chispa, icono } from './iconos.js';
import { cabeceraVision, cambio, celda, coloresCabecera, insignia, marca, pedirAjustes, salidas, titulo, tono } from './resultado.js';

let conDetalles = false;

/** Resumen o tabla; se recuerda en este navegador. */
const VISTAS = ['resumen', 'tabla'];
const VISTA = 'vista_cuadro';

export async function verCuadro() {
  const [ajustes, { adjuntos }] = await Promise.all([pedirAjustes(), pedir('adjuntos')]);
  await conInforme(principal, (resultado, informe) => {
    const cuerpo = el('div');
    const dibujar = () => {
      const vista = VISTAS.includes(localStorage.getItem(VISTA)) ? localStorage.getItem(VISTA) : 'resumen';
      for (const b of elegir.children) b.setAttribute('aria-pressed', b.dataset.vista === vista);
      const tabla = pintarTabla(informe, ajustes, adjuntos); // Excel la necesita aunque no se vea
      tabla.hidden = vista !== 'tabla';
      cuerpo.replaceChildren(tabla, vista === 'tabla' ? '' : pintarResumen(informe, ajustes, adjuntos));
    };
    const elegir = el('div', { class: 'segmentos', role: 'group', 'aria-label': t('vista') }, VISTAS.map(v => el('button', {
      type: 'button', 'data-vista': v,
      onclick: () => {
        localStorage.setItem(VISTA, v);
        dibujar();
      },
    }, icono(v), t(v))));
    dibujar();
    resultado.replaceChildren(cabeceraVision(informe.vision), el('div', { class: 'titulo barra' }, elegir,
      casilla(t('ver_detalles'), {
        checked: conDetalles,
        onchange: evento => {
          conDetalles = evento.target.checked;
          dibujar();
        },
      }), salidas(informe.vision.nombre, resultado)), cuerpo);
  });
}

/** Una tarjeta por perspectiva, con sus objetivos y KPI. */
function pintarResumen({ vision }, ajustes, adjuntos) {
  const fila = (n, clase, suyos = []) => el('li', { class: clase }, el('div', { class: 'fila' },
    el('div', { class: 'nombre' }, n.nombre, marca(n), el('small', {}, `${t('peso')} ${n.peso}\u00a0%`), conDetalles ? detalles(n, ajustes, suyos) : null),
    el('div', { class: 'barra-valor', 'aria-hidden': 'true' }, el('span', { style: { width: Math.max(0, Math.min(100, n.valor ?? 0)) + '%', background: tono(n) } })),
    chispa(n.periodos.map(p => p.valor)), insignia(n)),
  n.hijos.length ? el('ul', {}, n.hijos.map(k => fila(k, 'kpi', adjuntos.filter(a => a.ficha === k.id)))) : null);
  return el('div', { class: 'perspectivas' }, vision.hijos.map(p => el('details', { class: 'perspectiva', open: true },
    el('summary', {}, el('div', { class: 'total' }, anillo(p.valor, tono(p)), el('strong', {}, insignia(p))),
      el('div', { class: 'nombre' }, el('h2', {}, p.nombre), el('small', {}, `${t('peso')} ${p.peso}\u00a0%`, p.objetivo == null ? '' : ` · ${t('meta', numero.format(p.objetivo))}`), conDetalles ? detalles(p, ajustes, []) : null),
      cambio(p), chispa(p.periodos.map(x => x.valor), { ancho: 120, alto: 36, relleno: true }), icono('abrir')),
    el('ul', {}, p.hijos.map(o => fila(o, 'objetivo'))))));
}

function pintarTabla({ columnas, vision }, ajustes, adjuntos) {
  const cabecera = coloresCabecera(ajustes);
  const filas = [];
  const agregar = (nodo, nivel) => {
    const suyos = nivel === 3 ? adjuntos.filter(a => a.ficha === nodo.id) : [];
    filas.push(el('tr', { class: 'nivel' + nivel },
      el('td', {}, nodo.nombre, marca(nodo), conDetalles ? detalles(nodo, ajustes, suyos) : null),
      el('td', {}, nodo.peso + '\u00a0%'), celda(nodo), nodo.periodos.map(celda)));
    nodo.hijos.forEach(h => agregar(h, nivel + 1));
  };
  vision.hijos.forEach(h => agregar(h, 1));
  return el('div', { class: 'tabla', tabindex: 0 }, el('table', { 'data-hoja': vision.nombre },
    el('thead', {}, el('tr', {}, el('th', { style: cabecera }, ['PERSPECTIVA', 'OBJETIVO', 'KPI'].map(n => titulo(ajustes, n)).join(' / ')),
      ['PESO', 'PUNTUACION'].map(n => el('th', { style: cabecera }, titulo(ajustes, n))), columnas.map(c => el('th', { style: cabecera }, c)))),
    el('tbody', {}, filas)));
}

function detalles(n, ajustes, adjuntos) {
  const datos = [['MAXIMO', n.maximo], ['META', n.objetivo], ['MINIMO', n.minimo], ['UNIDAD', n.unidad], ['CRITERIO', n.criterio && t(n.criterio)],
    ['CALCULO', n.agregacion && t(n.agregacion)], ['FORMULA', n.formula]].filter(([, v]) => v != null && v !== '');
  return el('small', { class: 'detalle' }, n.descripcion ? el('span', {}, n.descripcion) : null, el('span', {}, datos.map(([k, v]) => `${titulo(ajustes, k)}: ${v}`).join(' · ')),
    adjuntos.map(a => el('a', { href: 'api/adjunto?id=' + a.id, target: '_blank', rel: 'noopener' }, a.nombre)));
}
