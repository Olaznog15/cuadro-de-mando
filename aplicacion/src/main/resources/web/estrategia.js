import { avisar, conPestanas, elegir, formulario, intentar, pedir, puede, t } from './comun.js';
import { boton, descargar, el, lista } from './dom.js';
import { pedirOpciones } from './filtro.js';
import { salidas } from './resultado.js';

export const verEstrategia = conPestanas('estrategia', { mapa: verMapa, dafo: verDafo });

const TIPOS = ['FORTALEZA', 'DEBILIDAD', 'OPORTUNIDAD', 'AMENAZA'];

async function verDafo(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const resultado = el('section');
  const abrir = async filtro => {
    const { perspectivas, celdas } = await pedir('dafo?' + new URLSearchParams(filtro));
    const edita = puede('EDITAR');
    const area = (p, tipo) => {
      const texto = celdas.find(c => c.perspectiva === p.id && c.tipo === tipo)?.texto ?? '';
      return el('textarea', {
        'data-perspectiva': p.id, 'data-tipo': tipo, 'aria-label': `${p.nombre}: ${t(tipo)}`, readonly: !edita, maxlength: 2000, rows: Math.max(4, texto.split('\n').length),
      }, texto);
    };
    resultado.replaceChildren(salidas(t('dafo'), resultado), formulario({ class: 'dafo' }, async (_, form) => {
      await pedir('dafo', {
        ...filtro, celdas: [...form.querySelectorAll('textarea')].map(a => ({ perspectiva: a.dataset.perspectiva, tipo: a.dataset.tipo, texto: a.value })),
      });
      avisar(t('guardado'));
    }, el('div', { class: 'tabla' }, el('table', { 'data-hoja': t('dafo') },
      el('thead', {}, el('tr', {}, el('th', {}, t('TITULO_PERSPECTIVA')), TIPOS.map(x => el('th', { class: 'izquierda ' + x }, t(x))))),
      el('tbody', {}, perspectivas.map(p => el('tr', {}, el('td', {}, p.nombre), TIPOS.map(x => el('td', { class: 'izquierda' }, area(p, x)))))))),
    edita ? boton(t('guardar')) : null));
  };
  const primero = { vision: String(opciones.visiones[0].id), departamento: '' };
  contenido.replaceChildren(formulario({}, abrir, lista(t('vision'), 'vision', elegir(opciones.visiones)),
    lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)]), boton(t('abrir'))), resultado);
  await abrir(primero);
}

const ANCHO = 190;
const ALTO = 70;
const SEPARACION = { x: 220, y: 130 };
const PASO = 10;

const svg = (etiqueta, atributos = {}, ...hijos) => {
  const nodo = document.createElementNS('http://www.w3.org/2000/svg', etiqueta);
  for (const [n, v] of Object.entries(atributos)) nodo.setAttribute(n, v);
  nodo.append(...hijos.flat());
  return nodo;
};

async function verMapa(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const resultado = el('section');
  const abrir = async ({ vision }) => {
    const mapa = await pedir('mapa?vision=' + vision);
    resultado.replaceChildren(...(mapa.objetivos.length ? dibujarMapa(vision, mapa) : [el('p', {}, t('vacio'))]));
  };
  contenido.replaceChildren(opciones.visiones.length > 1 ? formulario({}, abrir, lista(t('vision'), 'vision', elegir(opciones.visiones)), boton(t('abrir'))) : '', resultado);
  await abrir({ vision: opciones.visiones[0].id });
}

/** Coloca en filas, una por perspectiva, los objetivos que todavía no tienen sitio. */
function colocar(objetivos) {
  const filas = [...new Set(objetivos.map(o => o.perspectiva))];
  const usados = {};
  for (const o of objetivos) {
    const n = usados[o.perspectiva] = (usados[o.perspectiva] ?? -1) + 1;
    o.x ??= 20 + n * SEPARACION.x;
    o.y ??= 20 + filas.indexOf(o.perspectiva) * SEPARACION.y;
  }
}

function renglones(texto, largo, maximo) {
  const lineas = [''];
  for (const palabra of texto.split(/\s+/)) {
    if ((lineas.at(-1) + ' ' + palabra).length > largo && lineas.at(-1)) lineas.push('');
    lineas[lineas.length - 1] = (lineas.at(-1) + ' ' + palabra).trim();
  }
  return lineas.length > maximo ? [...lineas.slice(0, maximo - 1), lineas[maximo - 1] + '…'] : lineas;
}

/** Punto del borde de la caja en dirección a otro centro. */
function borde(caja, hacia) {
  const c = { x: caja.x + ANCHO / 2, y: caja.y + ALTO / 2 };
  const dx = hacia.x + ANCHO / 2 - c.x;
  const dy = hacia.y + ALTO / 2 - c.y;
  const escala = Math.min(dx ? ANCHO / 2 / Math.abs(dx) : Infinity, dy ? ALTO / 2 / Math.abs(dy) : Infinity);
  return Number.isFinite(escala) ? { x: c.x + dx * escala, y: c.y + dy * escala } : c;
}

function dibujarMapa(vision, { objetivos, flechas }) {
  const edita = puede('EDITAR');
  colocar(objetivos);
  const lienzo = svg('svg', { xmlns: 'http://www.w3.org/2000/svg', role: 'group', 'aria-label': t('mapa'), 'font-family': 'system-ui, sans-serif' });
  let elegido = null;

  const pintar = () => {
    const ancho = Math.max(900, ...objetivos.map(o => o.x + ANCHO + 20));
    const alto = Math.max(300, ...objetivos.map(o => o.y + ALTO + 20));
    for (const [n, v] of Object.entries({ viewBox: `0 0 ${ancho} ${alto}`, width: ancho, height: alto })) lienzo.setAttribute(n, v);
    const conFoco = document.activeElement?.dataset?.objetivo;
    lienzo.replaceChildren(
      svg('defs', {}, svg('marker', { id: 'punta', viewBox: '0 0 10 10', refX: 9, refY: 5, markerWidth: 7, markerHeight: 7, orient: 'auto-start-reverse' }, svg('path', { d: 'M0 0L10 5L0 10z', fill: '#56676d' }))),
      svg('rect', { width: ancho, height: alto, fill: '#fff' }),
      ...flechas.map(f => {
        const [a, b] = [f.origen, f.destino].map(id => objetivos.find(o => o.id === id));
        const [desde, hasta] = [borde(a, b), borde(b, a)];
        return svg('line', { x1: desde.x, y1: desde.y, x2: hasta.x, y2: hasta.y, stroke: '#56676d', 'stroke-width': 2, 'marker-end': 'url(#punta)' });
      }), ...objetivos.map(caja));
    if (conFoco) lienzo.querySelector(`[data-objetivo="${conFoco}"]`)?.focus();
  };

  const caja = o => {
    const nodo = svg('g', { transform: `translate(${o.x} ${o.y})`, 'data-objetivo': o.id, ...(edita ? { tabindex: 0, role: 'button', 'aria-pressed': elegido === o, 'aria-label': `${o.nombre} (${o.perspectiva})` } : {}) },
      svg('title', {}, o.nombre), svg('rect', { width: ANCHO, height: ALTO, rx: 8, fill: '#eef6f8', stroke: elegido === o ? '#f47230' : '#0b5563', 'stroke-width': elegido === o ? 3 : 1.5 }),
      svg('text', { x: 10, y: 17, 'font-size': 11, fill: '#56676d' }, renglones(o.perspectiva, 28, 1)[0]),
      renglones(o.nombre, 25, 2).map((l, i) => svg('text', { x: 10, y: 37 + i * 17, 'font-size': 14, fill: '#1c2b30' }, l)));
    if (edita) {
      nodo.addEventListener('pointerdown', evento => arrastrar(evento, o));
      nodo.addEventListener('keydown', evento => mover(evento, o));
    }
    return nodo;
  };

  /** Primero se elige el origen y después el destino. Repetirlo quita la flecha. */
  const unir = o => {
    if (elegido && elegido !== o) {
      const i = flechas.findIndex(f => f.origen === elegido.id && f.destino === o.id);
      if (i < 0) flechas.push({ origen: elegido.id, destino: o.id });
      else flechas.splice(i, 1);
      elegido = null;
    } else {
      elegido = elegido ? null : o;
    }
    pintar();
  };

  const arrastrar = (inicio, o) => {
    if (inicio.button) return;
    inicio.preventDefault();
    const origen = { x: o.x, y: o.y };
    let movido = false;
    const seguir = e => {
      const dx = e.clientX - inicio.clientX;
      const dy = e.clientY - inicio.clientY;
      movido ||= Math.hypot(dx, dy) > 5;
      if (!movido) return;
      o.x = Math.max(0, Math.round((origen.x + dx) / PASO) * PASO);
      o.y = Math.max(0, Math.round((origen.y + dy) / PASO) * PASO);
      pintar();
    };
    const soltar = e => {
      removeEventListener('pointermove', seguir);
      removeEventListener('pointerup', soltar);
      removeEventListener('pointercancel', soltar);
      if (!movido && e.type === 'pointerup') unir(o);
    };
    addEventListener('pointermove', seguir);
    addEventListener('pointerup', soltar);
    addEventListener('pointercancel', soltar);
  };

  const mover = (evento, o) => {
    const paso = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[evento.key];
    if (!paso && !['Enter', ' '].includes(evento.key)) return;
    evento.preventDefault();
    if (!paso) return unir(o);
    o.x = Math.max(0, o.x + paso[0] * PASO);
    o.y = Math.max(0, o.y + paso[1] * PASO);
    pintar();
  };

  pintar();
  return [el('div', { class: 'acciones salidas' },
    edita ? boton(t('guardar'), {
      type: 'button',
      onclick: () => intentar(async () => {
        await pedir('mapa', { vision, posiciones: objetivos.map(o => ({ objetivo: o.id, x: o.x, y: o.y })), flechas });
        avisar(t('guardado'));
      }),
    }) : null,
    boton(t('imagen'), { type: 'button', class: 'discreto', onclick: () => intentar(() => guardarImagen(lienzo)) }),
    boton(t('imprimir'), { type: 'button', class: 'discreto', onclick: () => print() })),
  edita ? el('p', { class: 'nota' }, t('mapa_nota')) : '', el('div', { class: 'tabla mapa' }, lienzo)];
}

async function guardarImagen(lienzo) {
  const imagen = new Image();
  imagen.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(new XMLSerializer().serializeToString(lienzo));
  await imagen.decode();
  const papel = el('canvas', { width: imagen.width * 2, height: imagen.height * 2 });
  papel.getContext('2d').drawImage(imagen, 0, 0, papel.width, papel.height);
  papel.toBlob(blob => descargar(t('mapa') + '.png', blob));
}
