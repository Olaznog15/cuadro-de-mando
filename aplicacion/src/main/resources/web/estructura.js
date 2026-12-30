import { avisar, formulario, intentar, nada, pedir, principal, puede, t } from './comun.js';
import { verCsv } from './csv.js';
import { boton, el } from './dom.js';
import { editar, tabla } from './fichas.js';
import { icono } from './iconos.js';

/** De arriba abajo: tipo de ficha y campo que la une con el nivel anterior. */
const NIVELES = [['VISION'], ['PERSPECTIVA', 'vision'], ['OBJETIVO', 'perspectiva'], ['KPI', 'objetivo_estrategico']];

export async function verEstructura() {
  const filas = await Promise.all(NIVELES.map(async ([tipo]) => (await pedir('fichas?tipo=' + tipo)).filas));
  principal.replaceChildren(
    el('div', { class: 'titulo' }, el('h1', {}, t('estructura')),
      boton(t('crear_de', t('VISION')), { onclick: () => intentar(() => editar('VISION', null, verEstructura)) })),
    ...filas[0].map(vision => elemento(filas, 0, vision)),
    ...(filas[0].length ? [] : [nada('vacio')]),
    await tabla('FORMULA', 'formulas', ['codigo', 'nombre', 'lenguaje', 'texto'], verEstructura),
    puede('ADMINISTRAR') ? await tabla('AGREGACION', 'agregaciones', ['codigo', 'nombre', 'lenguaje', 'texto'], verEstructura) : '',
    await tabla('TENDENCIA', 'formulas_tendencia', ['codigo', 'nombre', 'lenguaje', 'texto'], verEstructura), verCsv(verEstructura));
}

function elemento(filas, nivel, fila) {
  const [tipo] = NIVELES[nivel];
  const siguiente = NIVELES[nivel + 1];
  return el('div', { class: 'elemento nivel' + nivel },
    el('div', { class: 'linea' }, el('span', {}, el('small', { title: t(tipo) }, fila.codigo), ' ', fila.nombre,
      fila.peso === undefined || fila.activo === false ? null : el('small', {}, ` · ${fila.peso}\u00a0%`),
      fila.activo === false ? el('small', {}, ' (' + t('inactivo') + ')') : null),
    el('button', { class: 'simple', 'aria-label': t('editar_de', fila.nombre), title: t('editar_'), onclick: () => intentar(() => editar(tipo, fila, verEstructura)) }, icono('medir')),
    siguiente ? el('button', {
      class: 'simple',
      onclick: () => intentar(() => editar(siguiente[0], null, verEstructura, { [siguiente[1]]: fila.id })),
    }, icono('crear'), t(siguiente[0])) : null),
    siguiente ? hijos(filas, nivel + 1, fila) : null);
}

function hijos(filas, nivel, padre) {
  const [tipo, enlace] = NIVELES[nivel];
  const grupo = filas[nivel].filter(f => f[enlace] === padre.id);
  const conPeso = grupo.filter(f => f.activo !== false);
  if (!grupo.length) return null;
  return el('div', { class: 'hijos' }, conPeso.length ? pesos(tipo, padre, conPeso) : null, grupo.map(f => elemento(filas, nivel, f)));
}

/** Los pesos de un grupo se cambian juntos porque tienen que sumar 100. */
function pesos(tipo, padre, grupo) {
  const total = el('output');
  const form = formulario({ class: 'pesos', oninput: () => sumar() }, async datos => {
    await pedir('pesos', { tipo, padre: padre.id, pesos: datos });
    avisar(t('guardado'));
    await verEstructura();
  },
  grupo.map(f => el('label', {}, f.nombre, el('input', { name: f.id, value: f.peso, inputmode: 'decimal', required: true, size: 5 }))),
  total, boton(t('guardar_pesos'), { class: 'discreto' }));
  const sumar = () => {
    const suma = [...form.querySelectorAll('input')].reduce((s, i) => s + Number(i.value.replace(',', '.')), 0);
    const redonda = Math.round(suma * 100) / 100;
    total.textContent = t('suma', Number.isNaN(suma) ? '?' : redonda);
    total.className = redonda === 100 ? 'BUENA' : 'MALA';
  };
  sumar();
  const bien = total.className === 'BUENA';
  return el('details', { open: !bien }, el('summary', { class: bien ? '' : 'MALA' }, t('reparto', t(tipo + '_varios')), bien ? '' : ': ' + total.textContent), form);
}
