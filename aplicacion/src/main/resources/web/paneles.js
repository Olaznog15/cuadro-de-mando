import { conPestanas, elegir, formulario, pedir, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { verEspacios } from './espacios.js';
import { conInforme, pedirOpciones } from './filtro.js';
import { AYUDA, AZUL, cargarMundo, cifra, corto, ejeTexto, ejeValor, grafico, RAYA } from './graficos.js';
import { cabeceraVision, celda, marca, pedirAjustes, salidas, titulo } from './resultado.js';

const NIVELES = { PERSPECTIVA: 1, OBJETIVO: 2, KPI: 3 };
/** Radio medio de cada anillo y ancho de una letra, en píxeles, para saber cuánto nombre cabe en un sector. */
const RADIOS = [85, 160, 240];
const ANCHO_LETRA = 7;
const nodos = (nodo, nivel) => nivel ? nodo.hijos.flatMap(h => nodos(h, nivel - 1)) : [nodo];

export const verPaneles = conPestanas('paneles', { indicadores: verIndicadores, anillo: verAnillo, regiones: verRegiones, espacios: verEspacios });

let nivel = 'PERSPECTIVA';

async function verIndicadores(contenido) {
  const ajustes = await pedirAjustes();
  await conInforme(contenido, (resultado, { columnas, vision }) => {
    const paneles = el('div', { class: 'paneles' });
    const datos = el('details', { class: 'datos-tabla' });
    const dibujar = () => {
      const elegidos = nodos(vision, NIVELES[nivel]);
      paneles.replaceChildren(...elegidos.map(n => panel(n, columnas)));
      datos.replaceChildren(el('summary', {}, t('ver_datos')), tablaPaneles(elegidos, columnas, titulo(ajustes, nivel)));
    };
    const niveles = el('div', { class: 'acciones', role: 'group', 'aria-label': t('nivel') }, Object.keys(NIVELES).map(n =>
      boton(titulo(ajustes, n), {
        type: 'button', class: 'discreto', 'aria-pressed': String(n === nivel),
        onclick: evento => {
          nivel = n;
          for (const b of niveles.children) b.setAttribute('aria-pressed', String(b === evento.target));
          dibujar();
        },
      })));
    dibujar();
    resultado.replaceChildren(cabeceraVision(vision), el('div', { class: 'titulo barra' }, niveles, salidas(vision.nombre, resultado)), paneles, datos);
  });
}

const tablaPaneles = (elegidos, columnas, nombre) => el('div', { class: 'tabla' }, el('table', { 'data-hoja': nombre },
  el('thead', {}, el('tr', {}, [nombre, t('TITULO_META'), t('puntuacion'), ...columnas].map(c => el('th', {}, c)))),
  el('tbody', {}, elegidos.map(n => el('tr', {}, el('td', {}, n.nombre), el('td', { 'data-valor': n.objetivo }, cifra(n.objetivo)), celda(n), n.periodos.map(celda))))));

function panel(n, columnas) {
  const hay = n.estado === 'CORRECTA';
  const maximo = Math.max(100, n.valor ?? 0, n.objetivo ?? 0);
  return el('article', { class: 'panel' }, el('h3', {}, n.nombre, marca(n)),
    grafico({
      series: [{
        type: 'gauge', min: Math.min(0, n.valor ?? 0), max: maximo, startAngle: 200, endAngle: -20, radius: '100%', center: ['50%', '62%'],
        progress: { show: hay, width: 12, itemStyle: { color: AZUL } }, axisLine: { lineStyle: { width: 12, color: [[1, RAYA]] } },
        pointer: { show: false }, axisTick: { show: false }, splitLine: { show: false }, axisLabel: { show: false },
        detail: { offsetCenter: [0, 0], fontSize: 24, fontWeight: 600, color: '#1c2b30', formatter: hay ? cifra(n.valor) : t(n.estado) },
        title: { offsetCenter: [0, '34%'], fontSize: 13, color: '#56676d' }, data: [{ value: n.valor ?? 0, name: t('meta', cifra(n.objetivo)) }],
      }],
    }, { alto: 150, etiqueta: `${n.nombre}: ${hay ? cifra(n.valor) : t(n.estado)}. ${t('meta', cifra(n.objetivo))}` }),
    grafico({
      grid: { left: 4, right: 4, top: 8, bottom: 4, containLabel: true },
      tooltip: { ...AYUDA, trigger: 'axis', axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(28,43,48,.06)' } }, valueFormatter: cifra },
      xAxis: ejeTexto(columnas), yAxis: ejeValor(),
      series: [{ type: 'bar', barMaxWidth: 22, barCategoryGap: '30%', itemStyle: { color: AZUL, borderRadius: [4, 4, 0, 0] }, data: n.periodos.map(p => p.valor) }],
    }, { alto: 140, etiqueta: t('evolucion', n.nombre) }));
}

function verAnillo(contenido) {
  return conInforme(contenido, (resultado, { vision }) => {
    // El tamaño es el peso dentro de toda la visión y el color, el de la puntuación.
    const sector = (n, peso, anillo) => ({
      name: n.nombre, puntos: n.estado === 'CORRECTA' ? cifra(n.valor) : t(n.estado), peso, largo: Math.floor(RADIOS[anillo] * 2 * Math.PI * peso / 100 / ANCHO_LETRA),
      itemStyle: { color: n.fondo }, label: { color: n.texto },
      ...(n.hijos.length ? { children: hijos(n, peso, anillo + 1) } : { value: peso }),
    });
    const hijos = (n, peso, anillo) => n.hijos.map(h => sector(h, peso * h.peso / 100, anillo));
    resultado.replaceChildren(cabeceraVision(vision), salidas(vision.nombre, resultado), grafico({
      tooltip: { ...AYUDA, formatter: ({ data }) => data.puntos ? `${data.name}\n${t('puntuacion')}: ${data.puntos}\n${t('peso')}: ${cifra(data.peso)} %` : '' },
      series: [{
        type: 'sunburst', radius: ['16%', '96%'], sort: null, nodeClick: 'rootToNode', data: hijos(vision, 100, 0),
        itemStyle: { borderColor: '#fff', borderWidth: 2 }, emphasis: { focus: 'ancestor' },
        label: { fontSize: 12, minAngle: 8, rotate: 'tangential', formatter: ({ data }) => data.puntos ? `${corto(data.name, Math.min(24, data.largo))}\n${data.puntos}` : '' },
      }],
    }, { alto: 620, etiqueta: t('anillo') }), el('p', { class: 'nota' }, t('anillo_nota')));
  });
}

async function verRegiones(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  if (!opciones.lugares.length) {
    contenido.replaceChildren(el('p', {}, t('sin_lugares')));
    return;
  }
  const resultado = el('section', { 'aria-live': 'polite' });
  const calcular = async ({ vision, anio }) => {
    await cargarMundo();
    const lugares = await Promise.all(opciones.lugares.map(async l => ({
      ...l, vision: (await pedir('informe?' + new URLSearchParams({
        vision, frecuencia: 'ANUAL', desde: anio + '-01-01', hasta: anio + '-12-31', departamento: l.id,
      }))).vision,
    })));
    const detalle = el('div', { class: 'separado' });
    const elegirLugar = l => detalle.replaceChildren(el('h2', {}, l.nombre), l.direccion ? el('p', { class: 'nota' }, l.direccion) : '',
      el('div', { class: 'tabla' }, el('table', { 'data-hoja': l.nombre }, el('thead', {}, el('tr', {}, el('th', {}, t('kpi')), el('th', {}, t('puntuacion')))),
        el('tbody', {}, nodos(l.vision, 3).map(k => el('tr', {}, el('td', {}, k.nombre, marca(k)), celda(k)))))));
    elegirLugar(lugares[0]);
    const margen = 4;
    const lon = lugares.map(l => l.longitud);
    const lat = lugares.map(l => l.latitud);
    resultado.replaceChildren(salidas(t('regiones'), resultado), grafico({
      tooltip: { ...AYUDA, formatter: ({ data }) => data?.lugar ? `${data.name}\n${t('puntuacion')}: ${cifra(data.lugar.vision.valor)}` : '' },
      geo: {
        map: 'mundo', roam: true, silent: true, itemStyle: { areaColor: '#eef2f3', borderColor: '#c3cfd3' },
        boundingCoords: [[Math.max(-180, Math.min(...lon) - margen), Math.min(85, Math.max(...lat) + margen)], [Math.min(180, Math.max(...lon) + margen), Math.max(-85, Math.min(...lat) - margen)]],
      },
      series: [{
        type: 'scatter', coordinateSystem: 'geo', symbolSize: 16, itemStyle: { color: AZUL, borderColor: '#fff', borderWidth: 2 },
        label: { show: true, position: 'right', color: '#1c2b30', formatter: ({ data }) => `${data.name}  ${cifra(data.lugar.vision.valor)}` }, labelLayout: { hideOverlap: true },
        data: lugares.map(l => ({ name: l.nombre, value: [l.longitud, l.latitud], lugar: l })),
      }],
    }, { alto: 460, etiqueta: t('regiones'), clic: ({ data }) => data?.lugar && elegirLugar(data.lugar) }),
    el('div', { class: 'acciones' }, lugares.map(l => boton(l.nombre, { type: 'button', class: 'discreto', onclick: () => elegirLugar(l) }))), detalle);
  };
  const anio = new Date().getFullYear();
  contenido.replaceChildren(formulario({}, calcular, lista(t('vision'), 'vision', elegir(opciones.visiones)),
    campo(t('anio'), { name: 'anio', type: 'number', min: 1900, max: 2200, value: anio }), boton(t('calcular'))), resultado);
  await calcular({ vision: opciones.visiones[0].id, anio });
}
