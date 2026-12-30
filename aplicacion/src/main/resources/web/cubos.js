import { accion, cabeza, FRECUENCIAS, intentar, nada, pedir, puede, t } from './comun.js';
import { verConsultas } from './consultas.js';
import { listaDisenos } from './disenos.js';
import { casilla, el, lista } from './dom.js';
import { editar } from './fichas.js';
import { dibujar } from './graficoConsulta.js';
import { icono } from './iconos.js';
import { idioma } from './idioma.js';
import { salidas } from './resultado.js';

const MEDIDAS = '[Measures]';
const frecuencias = Object.fromEntries(FRECUENCIAS);

export async function verCubos(contenido) {
  const analisis = await listaDisenos('ANALISIS', async d => explorar(contenido, d.cubo, d.nombre, (await pedir('analisis?id=' + d.id)).mdx));
  const cubos = await listaDisenos('CUBO', d => explorar(contenido, d.id, d.nombre));
  contenido.replaceChildren(el('h2', {}, t('cubos')), ...cubos, el('h2', { class: 'separado' }, t('analisis_guardados')), ...analisis);
}

/** Pantalla para cruzar los datos de un cubo. Lo que se elige se traduce a MDX, que también se puede escribir a mano. */
async function explorar(contenido, id, nombre, mdxGuardado) {
  const { cubos } = await pedir('cubos/estructura?id=' + id);
  /** Niveles puestos en cada sitio, en el orden en que se eligen. «abiertos» son los elementos de los que se ven sus partes. */
  const puestos = [];
  const estado = { cubo: cubos[0], medidas: [], vacias: false, orden: null, aMano: false };
  const controles = el('div', { class: 'panel cubo' });
  const resultado = el('section', { 'aria-live': 'polite' });
  const area = el('textarea', { class: 'codigo', rows: 5, spellcheck: 'false', 'aria-label': 'MDX' });

  const jerarquias = () => estado.cubo.dentro.filter(h => h.unico !== MEDIDAS);
  const medidas = () => estado.cubo.dentro.find(h => h.unico === MEDIDAS).dentro;
  const hacer = async (mdx, aMano = false) => {
    area.value = mdx;
    estado.aMano = aMano; // lo elegido arriba ya no corresponde a la consulta
    const datos = await pedir('cubos/analizar', { id, mdx, idioma });
    resultado.replaceChildren(...pintar(nombre, datos, estado, puestos, renovar));
  };
  const renovar = () => {
    if (!estado.medidas.length) {
      estado.medidas = [medidas()[0].unico];
      dibujarControles();
    }
    return hacer(escribirMdx(estado, puestos));
  };

  const empezar = () => {
    puestos.length = 0;
    Object.assign(estado, { medidas: medidas().slice(0, 2).map(m => m.unico), orden: null });
    const primera = jerarquias()[0];
    if (primera) puestos.push({ jerarquia: primera.unico, sitio: 'filas', nivel: primera.dentro[0].unico, abiertos: [] });
  };

  const colocar = (jerarquia, cambio) => intentar(async () => {
    let p = puestos.find(x => x.jerarquia === jerarquia.unico);
    if (!p) puestos.push(p = { jerarquia: jerarquia.unico, sitio: '', nivel: jerarquia.dentro[0].unico, abiertos: [] });
    if ('sitio' in cambio && cambio.sitio !== p.sitio) puestos.push(...puestos.splice(puestos.indexOf(p), 1)); // el último que se pone va dentro de los anteriores
    if ('sitio' in cambio || 'nivel' in cambio) p.abiertos = [];
    Object.assign(p, cambio);
    if (p.sitio === 'solo' && ('sitio' in cambio || 'nivel' in cambio)) {
      const { filas } = await pedir('cubos/analizar', { id, mdx: `SELECT {} ON COLUMNS, {${p.nivel}.Members} ON ROWS FROM ${estado.cubo.unico}` });
      Object.assign(p, { miembros: filas.map(([m]) => m), miembro: filas[0]?.[0].unico });
    }
    if (!p.sitio) puestos.splice(puestos.indexOf(p), 1);
    estado.orden = null;
    dibujarControles();
    await renovar();
  });

  const dibujarControles = () => {
    const linea = h => {
      const p = puestos.find(x => x.jerarquia === h.unico);
      const elegido = (clave, opciones, valor) => {
        const l = lista(t(clave), clave, opciones, valor);
        l.addEventListener('change', evento => colocar(h, { [clave]: evento.target.value }));
        return l;
      };
      return el('div', { class: 'dimension' }, el('strong', {}, h.nombre), elegido('sitio', ['', 'filas', 'columnas', 'solo'].map(s => [s, t('sitio_' + (s || 'ninguno'))]), p?.sitio ?? ''),
        p && h.dentro.length > 1 ? elegido('nivel', h.dentro.map(n => [n.unico, n.nombre]), p.nivel) : null,
        p?.sitio === 'solo' && p.miembros ? elegido('miembro', p.miembros.map(m => [m.unico, bonito(m.nombre)]), p.miembro) : null);
    };
    controles.replaceChildren(
      cubos.length > 1 ? el('div', { onchange: evento => {
        estado.cubo = cubos.find(c => c.unico === evento.target.value);
        empezar();
        dibujarControles();
        intentar(renovar);
      } }, lista(t('campo_cubo'), 'cubo', cubos.map(c => [c.unico, c.nombre]), estado.cubo.unico)) : '',
      el('div', { class: 'dimensiones' }, jerarquias().map(linea)),
      el('div', { class: 'medidas', role: 'group', 'aria-label': t('medidas') }, el('strong', {}, t('medidas')), medidas().map(m => {
        const c = casilla(m.nombre, { checked: estado.medidas.includes(m.unico) });
        c.addEventListener('change', evento => {
          estado.medidas = medidas().map(x => x.unico).filter(u => u === m.unico ? evento.target.checked : estado.medidas.includes(u));
          estado.orden = null;
          intentar(renovar);
        });
        return c;
      })),
      el('div', { class: 'acciones' }, accion('girar', async () => {
        for (const p of puestos) p.sitio = { filas: 'columnas', columnas: 'filas' }[p.sitio] ?? p.sitio;
        estado.orden = null;
        dibujarControles();
        await renovar();
      }), casilla(t('ver_vacias'), { checked: estado.vacias, onchange: evento => {
        estado.vacias = evento.target.checked;
        intentar(renovar);
      } })));
  };

  if (!mdxGuardado) empezar();
  dibujarControles();
  contenido.replaceChildren(cabeza(nombre, () => verCubos(contenido)), controles,
    el('details', { class: 'panel', open: Boolean(mdxGuardado) }, el('summary', {}, 'MDX'), el('p', { class: 'nota' }, t('mdx_nota')), area, el('div', { class: 'acciones' }, accion('hacer_consulta', () => hacer(area.value, true), ''),
      puede('ADMINISTRAR') ? accion('guardar_analisis', () => editar('ANALISIS', null, () => verConsultas(), { cubo: id, texto: area.value })) : null)), resultado);
  await (mdxGuardado ? hacer(mdxGuardado, true) : renovar());
}

/** @param puestos niveles elegidos y dónde van; @returns la consulta */
function escribirMdx({ cubo, medidas, vacias, orden }, puestos) {
  const conjunto = p => p.abiertos.length ? `Hierarchize({${[p.nivel + '.Members', ...p.abiertos.map(a => a + '.Children')].join(', ')}})` : `{${p.nivel}.Members}`;
  const cruzar = conjuntos => conjuntos.reduceRight((dentro, c) => dentro ? `CrossJoin(${c}, ${dentro})` : c, '');
  const eje = sitio => puestos.filter(p => p.sitio === sitio).map(conjunto);
  const columnas = cruzar([...eje('columnas'), `{${medidas.join(', ')}}`]);
  let filas = cruzar(eje('filas'));
  if (filas && orden) filas = `Order(${filas}, (${orden.columna.join(', ')}), ${orden.sentido})`;
  const limpio = vacias ? '' : 'NON EMPTY ';
  const solo = puestos.filter(p => p.sitio === 'solo' && p.miembro).map(p => p.miembro);
  return `SELECT ${limpio}${columnas} ON COLUMNS${filas ? `,\n  ${limpio}${filas} ON ROWS` : ''}\nFROM ${cubo.unico}${solo.length ? `\nWHERE (${solo.join(', ')})` : ''}`;
}

/** Las frecuencias se guardan con su nombre interno. */
const bonito = nombre => frecuencias[nombre] ?? nombre;

/** Las columnas seguidas que comparten título hasta el nivel n, con cuántas son. */
function agrupar(columnas, n) {
  const grupos = [];
  const titulo = c => JSON.stringify(c.slice(0, n + 1).map(m => m.unico));
  for (const c of columnas) {
    if (grupos.length && titulo(grupos.at(-1)[0]) === titulo(c)) grupos.at(-1)[1]++;
    else grupos.push([c, 1]);
  }
  return grupos;
}

function pintar(nombre, { columnas, filas, celdas, cortada }, estado, puestos, renovar) {
  if (!columnas.length || !filas.length) return [nada('sin_filas')];
  const niveles = columnas[0].length;
  const titulos = filas[0].length;
  const escrita = f => f.map(m => bonito(m.nombre)).join(' · ');
  const abrir = m => {
    const p = !estado.aMano && puestos.find(x => m.unico.startsWith(x.jerarquia + '.') && ['filas', 'columnas'].includes(x.sitio));
    if (!p || !m.conHijos) return el('span', { class: p?.abiertos.length ? 'hoja' : null }, bonito(m.nombre));
    const abierto = p.abiertos.includes(m.unico);
    return el('button', { type: 'button', class: 'simple abrir', 'aria-expanded': String(abierto), 'aria-label': bonito(m.nombre), onclick: () => intentar(async () => {
      p.abiertos = abierto ? p.abiertos.filter(a => a !== m.unico && !a.startsWith(m.unico + '.')) : [...p.abiertos, m.unico];
      await renovar();
    }) }, icono('abrir'), bonito(m.nombre));
  };
  const ordenar = c => {
    if (estado.aMano) return bonito(c.at(-1).nombre);
    const suya = JSON.stringify(c.map(m => m.unico));
    const actual = estado.orden && JSON.stringify(estado.orden.columna) === suya ? estado.orden.sentido : null;
    return el('button', { type: 'button', class: 'simple', 'aria-label': bonito(c.at(-1).nombre), title: t('ordenar'), onclick: () => intentar(async () => {
      estado.orden = actual === 'BASC' ? null : { columna: JSON.parse(suya), sentido: actual ? 'BASC' : 'BDESC' };
      await renovar();
    }) }, bonito(c.at(-1).nombre), actual ? icono(actual === 'BASC' ? 'sube' : 'baja') : '');
  };
  const profundidad = titulos ? Math.min(...filas.map(f => f[0].nivel)) : 0;
  const cabecera = Array.from({ length: niveles }, (_, n) => el('tr', {}, titulos ? el('th', { colspan: titulos }) : null, agrupar(columnas, n).map(([c, cuantas]) => el('th', { colspan: cuantas }, n === niveles - 1 ? ordenar(c) : abrir(c[n])))));
  const cuerpo = filas.map((f, y) => el('tr', {}, f.map((m, i) => el('th', { class: 'izquierda', scope: 'row', style: i ? {} : { paddingLeft: `${0.75 + (m.nivel - profundidad) * 1.25}rem` } }, abrir(m))),
    celdas[y].map(({ valor, texto }) => typeof valor === 'number' ? el('td', { 'data-valor': valor }, texto) : el('td', {}, texto))));
  const series = columnas.map(escrita);
  const sinAbrir = f => f.every(m => puestos.every(p => !p.abiertos.includes(m.unico)));
  const datos = { columnas: ['', ...series], filas: filas.flatMap((f, y) => sinAbrir(f) ? [[escrita(f), ...celdas[y].map(c => c.valor)]] : []) };
  return [el('div', { class: 'acciones barra' }, salidas(nombre, document.querySelector('#hoja'))),
    titulos && typeof celdas[0][0]?.valor === 'number' ? dibujar({ nombre, grafico: 'BARRAS', series: series.slice(0, 8).map(valor => ({ etiqueta: '', valor })) }, datos) : '',
    el('div', { class: 'tabla separado', tabindex: 0 }, el('table', { 'data-hoja': nombre, class: 'compacta cruzada' }, el('thead', {}, cabecera), el('tbody', {}, cuerpo))),
    cortada ? el('p', { class: 'nota' }, t('cortado', filas.length)) : ''];
}
