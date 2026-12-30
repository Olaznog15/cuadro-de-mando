import { elegir, FRECUENCIAS, formulario, pedir, puede, t, traducir } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { tabla } from './fichas.js';
import { lugar, pedirOpciones } from './filtro.js';
import { AYUDA, AZUL, cifra, ejeTexto, ejeValor, grafico } from './graficos.js';
import { salidas } from './resultado.js';

export async function verPronosticos(contenido) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const { filas } = await pedir('pronosticos');
  const resultado = el('section', { 'aria-live': 'polite' });
  const volver = () => verPronosticos(contenido);
  const filtro = el('div');
  /** Cada pronóstico recuerda su filtro. */
  const abrir = async id => {
    const p = filas.find(f => String(f.id) === id);
    const form = formulario({}, async datos => {
      resultado.replaceChildren(...pintar(p.nombre, await pedir('pronostico?' + new URLSearchParams(datos)), resultado));
    }, elegirPronostico(id), lista(t('vision'), 'vision', elegir(opciones.visiones)), lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, p.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: p.desde }), campo(t('hasta'), { name: 'hasta', type: 'date', value: p.hasta }),
    ...lugar(opciones, String(p.departamento ?? ''), String(p.empleado ?? '')), boton(t('calcular')));
    filtro.replaceChildren(form);
    form.requestSubmit();
  };
  const elegirPronostico = id => {
    const control = lista(t('pronostico'), 'pronostico', elegir(filas), id);
    control.addEventListener('change', evento => abrir(evento.target.value));
    return control;
  };
  contenido.replaceChildren(filtro, resultado, puede('EDITAR') ? await tabla('PRONOSTICO', 'pronosticos', ['codigo', 'nombre', 'descripcion'], volver) : '');
  if (filas.length) await abrir(String(filas[0].id));
  else filtro.replaceChildren(el('p', {}, t('sin_pronosticos')));
}

function pintar(nombre, { reales, futuras, lineas }, resultado) {
  const columnas = [...reales, ...futuras];
  return [salidas(nombre, resultado), el('div', { class: 'paneles' }, lineas.filter(l => l.nivel < 2).map(l => panel(l, columnas))),
    el('div', { class: 'tabla', tabindex: 0 }, el('table', { 'data-hoja': nombre },
      el('thead', {}, el('tr', {}, el('th', {}, ''), reales.map(c => el('th', {}, c)), futuras.map(c => el('th', {}, t('futuro', c))))),
      el('tbody', {}, lineas.map(l => el('tr', { class: 'nivel' + l.nivel }, el('td', {}, l.nombre), l.reales.map(valor),
        l.aviso ? el('td', { colspan: futuras.length, class: 'izquierda' }, traducir(l.aviso)) : l.futuras.map(valor)))))),
    el('p', { class: 'nota' }, t('pronostico_nota'))];
}

const valor = v => el('td', v == null ? {} : { 'data-valor': v }, cifra(v));

/** Línea continua hasta el último dato y discontinua desde él. */
function panel({ nombre, reales, futuras, aviso }, columnas) {
  const previos = Array(reales.length - 1).fill(null);
  const serie = (n, data, type) => ({ type: 'line', name: n, data, symbolSize: 8, itemStyle: { color: AZUL }, lineStyle: { width: 2, type } });
  return el('article', { class: 'panel' }, el('h3', {}, nombre), grafico({
    grid: { left: 4, right: 12, top: 10, bottom: 4, containLabel: true }, tooltip: { ...AYUDA, trigger: 'axis', valueFormatter: cifra },
    xAxis: ejeTexto(columnas), yAxis: ejeValor(),
    series: [serie(t('puntuacion'), reales, 'solid'), ...(futuras.length ? [serie(t('pronostico'), [...previos, reales.at(-1), ...futuras], 'dashed')] : [])],
  }, { alto: 180, etiqueta: nombre }), aviso ? el('p', { class: 'nota' }, traducir(aviso)) : null);
}
