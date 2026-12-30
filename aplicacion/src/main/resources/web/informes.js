import { conPestanas, elegir, formulario, FRECUENCIAS, pedir, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { lugar, pedirOpciones } from './filtro.js';
import { AYUDA, AZUL, cifra, corto, ejeTexto, ejeValor, ESCALA, grafico, ROJO } from './graficos.js';
import { celda, coloresCabecera, marca, pedirAjustes, salidas, titulo } from './resultado.js';

export const verInformes = conPestanas('informes', {
  de_departamento: c => verAnual(c, 'departamento'), personal: c => verAnual(c, 'empleado'), tendencias: verTendencias, historico: verHistorico,
});

const hoy = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60_000).toISOString().slice(0, 10);

/** Informe de un año con las puntuaciones de cada semestre y del año. */
async function verAnual(contenido, tipo) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const personas = opciones[tipo + 's'];
  if (!personas.length) {
    contenido.replaceChildren(el('p', {}, t('crear_antes', t(tipo))));
    return;
  }
  const ajustes = await pedirAjustes();
  const resultado = el('section', { 'aria-live': 'polite' });
  const calcular = async datos => {
    const pedirInforme = frecuencia => pedir('informe?' + new URLSearchParams({
      vision: datos.vision, [tipo]: datos[tipo], frecuencia, desde: datos.anio + '-01-01', hasta: datos.anio + '-12-31',
    }));
    const [semestres, anual] = await Promise.all([pedirInforme('SEMESTRE'), pedirInforme('ANUAL')]);
    const quien = personas.find(p => String(p.id) === datos[tipo]);
    resultado.replaceChildren(salidas(`${quien.nombre} ${datos.anio}`, resultado), ...pintarAnual(tipo, quien, datos.anio, semestres.vision, anual.vision, opciones, ajustes));
  };
  const anio = new Date().getFullYear();
  contenido.replaceChildren(formulario({}, calcular,
    lista(t('vision'), 'vision', elegir(opciones.visiones)), lista(t(tipo), tipo, elegir(personas)),
    campo(t('anio'), { name: 'anio', type: 'number', min: 1900, max: 2200, value: anio }), boton(t('calcular'))), resultado);
  await calcular({ vision: opciones.visiones[0].id, [tipo]: String(personas[0].id), anio });
}

function pintarAnual(tipo, quien, anio, semestres, anual, opciones, ajustes) {
  const kpis = vision => vision.hijos.flatMap(p => p.hijos.flatMap(o => o.hijos.map(k => ({ p, o, k }))));
  const porSemestre = kpis(semestres);
  const filas = kpis(anual).map(({ p, o, k }, i) => ({ p, o, k, notas: [...porSemestre[i].k.periodos, k] }));
  // Como en bamboobsc, el total es la suma de las puntuaciones de los KPI.
  const totales = [0, 1, 2].map(i => filas.reduce((s, f) => f.notas[i].valor == null ? s : (s ?? 0) + f.notas[i].valor, null));
  const cabecera = coloresCabecera(ajustes);
  const datos = tipo === 'empleado'
    ? [[titulo(ajustes, 'EMPLEADO'), quien.nombre], [t('campo_cargo'), quien.cargo],
      [titulo(ajustes, 'DEPARTAMENTO'), opciones.departamentos.filter(d => quien.departamentos.includes(d.id)).map(d => d.nombre).join(', ')]]
    : [[titulo(ajustes, 'DEPARTAMENTO'), quien.nombre]];
  const firma = el('div', { class: 'firma' });
  return [
    el('h2', {}, anual.nombre), el('dl', { class: 'datos' }, [...datos, [t('anio'), anio]].map(([n, v]) => el('div', {}, el('dt', {}, n), el('dd', {}, v || '–')))),
    filas.length ? el('div', { class: 'tabla', tabindex: 0 }, el('table', { 'data-hoja': quien.nombre, class: 'compacta' },
      el('thead', {}, el('tr', {}, ['PERSPECTIVA', 'OBJETIVO', 'KPI'].map(n => el('th', { class: 'izquierda', style: cabecera }, titulo(ajustes, n))),
        ['MAXIMO', 'META', 'MINIMO', 'UNIDAD', 'PESO', 'FORMULA'].map(n => el('th', { style: cabecera }, titulo(ajustes, n))),
        ['semestre_1', 'semestre_2', 'anio'].map(n => el('th', { style: cabecera }, t(n))))),
      el('tbody', {}, filas.map(({ p, o, k, notas }) => el('tr', {},
        el('td', {}, p.nombre), el('td', { class: 'izquierda' }, o.nombre), el('td', { class: 'izquierda' }, k.nombre, marca(k)),
        el('td', {}, k.maximo), el('td', {}, k.objetivo), el('td', {}, k.minimo), el('td', {}, k.unidad), el('td', {}, k.peso + ' %'), el('td', {}, k.formula), notas.map(celda)))),
      el('tfoot', {}, el('tr', {}, el('th', { colspan: 9 }, t('total')), totales.map(v => el('th', v == null ? {} : { 'data-valor': v }, cifra(v)))))))
      : el('p', {}, t('sin_kpi')),
    tipo === 'empleado' ? el('p', { class: 'niveles' }, ajustes.NIVELES_PERSONAL) : '',
    el('label', { class: 'subir' }, t('firma'), el('input', {
      type: 'file', accept: 'image/png,image/jpeg,image/webp',
      onchange: evento => ponerFirma(firma, evento.target.files[0]),
    })), firma,
  ];
}

/** La firma solo se ve en esta página y al imprimirla; no se envía ni se guarda. */
function ponerFirma(sitio, archivo) {
  sitio.replaceChildren();
  if (!archivo) return;
  const lector = new FileReader();
  lector.addEventListener('load', () => sitio.replaceChildren(el('img', { src: lector.result, alt: t('firma') })));
  lector.readAsDataURL(archivo);
}

async function verTendencias(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const anio = new Date().getFullYear();
  const resultado = el('section', { 'aria-live': 'polite' });
  const periodo = (clave, a) => el('fieldset', { name: clave, class: 'periodo' }, el('legend', {}, t(clave)),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, 'ANUAL'), campo(t('desde'), { name: 'desde', type: 'date', value: a + '-01-01' }),
    campo(t('hasta'), { name: 'hasta', type: 'date', value: a + '-12-31' }), ...lugar(opciones, '', ''));
  const leer = grupo => Object.fromEntries([...grupo.querySelectorAll('[name]')].map(c => [c.name, c.value]));
  const form = formulario({}, async ({ vision }) => {
    const [actual, anterior] = [...form.querySelectorAll('fieldset')].map(leer);
    const datos = await pedir('tendencias', { vision, actual, anterior });
    resultado.replaceChildren(...pintarTendencias(datos, resultado));
  }, lista(t('vision'), 'vision', elegir(opciones.visiones)), periodo('periodo_actual', anio), periodo('periodo_anterior', anio - 1), boton(t('comparar')));
  contenido.replaceChildren(form, resultado);
  form.requestSubmit();
}

function pintarTendencias({ columnas, lineas }, resultado) {
  if (!lineas.length) return [el('p', {}, t('sin_kpi'))];
  const conCambio = lineas.filter(l => l.cambio.valor != null).reverse();
  return [salidas(t('tendencias'), resultado),
    conCambio.length ? grafico({
      grid: { left: 20, right: 56, top: 8, bottom: 4, containLabel: true }, tooltip: { ...AYUDA, valueFormatter: cifra },
      xAxis: ejeValor(), yAxis: ejeTexto(conCambio.map(l => l.nombre), { axisLabel: { formatter: n => corto(n, 32), color: '#1c2b30' }, axisLine: { show: false } }),
      series: [{
        type: 'bar', name: t('cambio'), barMaxWidth: 18,
        data: conCambio.map(l => ({
          value: l.cambio.valor, itemStyle: { color: l.cambio.valor < 0 ? ROJO : AZUL, borderRadius: l.cambio.valor < 0 ? [4, 0, 0, 4] : [0, 4, 4, 0] },
          label: { show: true, position: l.cambio.valor < 0 ? 'left' : 'right', color: '#1c2b30', formatter: ({ value }) => cifra(value) },
        })),
      }],
    }, { alto: 40 + conCambio.length * 34, etiqueta: t('cambio') }) : '',
    el('div', { class: 'tabla', tabindex: 0 }, el('table', { 'data-hoja': t('tendencias') },
      el('thead', {}, el('tr', {}, el('th', {}, t('kpi')), ['periodo_anterior', 'periodo_actual', 'cambio'].map(c => el('th', {}, t(c))), columnas.length > 1 ? columnas.map(c => el('th', {}, c)) : null)),
      el('tbody', {}, lineas.map(l => el('tr', {}, el('td', {}, l.nombre), celda(l.anterior), celda(l.actual), celda(l.cambio), columnas.length > 1 ? l.columnas.map(celda) : null))))),
    el('p', { class: 'nota' }, t('cambio_nota'))];
}

async function verHistorico(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const resultado = el('section', { 'aria-live': 'polite' });
  const form = formulario({}, async datos => {
    const historico = await pedir('historico?' + new URLSearchParams(datos));
    resultado.replaceChildren(...pintarHistorico(historico, resultado));
  }, lista(t('vision'), 'vision', elegir(opciones.visiones)),
  lista(t('nivel'), 'nivel', ['VISION', 'PERSPECTIVA', 'OBJETIVO', 'KPI'].map(n => [n, t('TITULO_' + n)]), 'KPI'),
  lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, 'ANUAL'), ...lugar(opciones, '', ''),
  campo(t('hasta'), { name: 'hasta', type: 'date', value: hoy() }), boton(t('calcular')));
  contenido.replaceChildren(form, resultado);
  form.requestSubmit();
}

function pintarHistorico({ dias, series }, resultado) {
  if (!series.length) return [el('p', {}, t('sin_historico'))];
  const etiquetas = dias.map(d => d.slice(8) + '/' + d.slice(5, 7));
  const valores = series.flatMap(s => s.valores).filter(v => v != null);
  const lineas = series.map(s => el('article', { class: 'panel' }, el('h3', {}, s.nombre), grafico({
    grid: { left: 4, right: 12, top: 10, bottom: 4, containLabel: true }, tooltip: { ...AYUDA, trigger: 'axis', valueFormatter: cifra },
    xAxis: ejeTexto(etiquetas), yAxis: ejeValor(valores.every(v => v >= 0 && v <= 100) ? { min: 0, max: 100, interval: 25 } : {}),
    series: [{ type: 'line', name: s.nombre, data: s.valores, symbolSize: 8, showAllSymbol: true, showSymbol: s.valores.filter(v => v != null).length < 8, lineStyle: { width: 2 }, itemStyle: { color: AZUL } }],
  }, { alto: 160, etiqueta: s.nombre })));
  return [salidas(t('historico'), resultado),
    grafico({
      grid: { left: 4, right: 12, top: 8, bottom: 48, containLabel: true },
      tooltip: { ...AYUDA, formatter: ({ value: [x, y, v] }) => `${series[y].nombre}\n${etiquetas[x]}: ${cifra(v)}` },
      xAxis: ejeTexto(etiquetas), yAxis: ejeTexto(series.map(s => s.nombre), { inverse: true, axisLabel: { formatter: n => corto(n, 28), color: '#1c2b30' } }),
      visualMap: { min: Math.min(0, ...valores), max: Math.max(100, ...valores), orient: 'horizontal', left: 'center', bottom: 0, itemHeight: 120, itemWidth: 12, inRange: { color: ESCALA }, text: [cifra(Math.max(100, ...valores)), cifra(Math.min(0, ...valores))], formatter: cifra },
      series: [{ type: 'heatmap', itemStyle: { borderColor: '#fff', borderWidth: 2 }, data: series.flatMap((s, y) => s.valores.flatMap((v, x) => v == null ? [] : [[x, y, v]])) }],
    }, { alto: 90 + series.length * 32, etiqueta: t('historico') }),
    el('div', { class: 'paneles' }, lineas),
    el('details', {}, el('summary', {}, t('ver_datos')), el('div', { class: 'tabla' }, el('table', { 'data-hoja': t('historico') },
      el('thead', {}, el('tr', {}, el('th', {}, ''), dias.map(d => el('th', {}, d)))),
      el('tbody', {}, series.map(s => el('tr', {}, el('td', {}, s.nombre), s.valores.map(v => el('td', v == null ? {} : { 'data-valor': v }, v == null ? '' : cifra(v))))))))),
    el('p', { class: 'nota' }, t('historico_nota'))];
}
