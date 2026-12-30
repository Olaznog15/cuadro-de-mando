import { avisar, intentar, pedir, t, traducir } from './comun.js';
import { boton, el, lista } from './dom.js';

const TIPOS = ['VISION', 'PERSPECTIVA', 'OBJETIVO', 'KPI', 'FORMULA', 'TENDENCIA', 'DEPARTAMENTO', 'EMPLEADO', 'PRONOSTICO', 'MEDICION'];

/** @param volver redibuja la pantalla con lo importado */
export function verCsv(volver) {
  const tipo = lista(t('que_datos'), 'tipo', TIPOS.map(n => [n, t(n)]));
  const elegido = () => 'csv?' + new URLSearchParams({ tipo: tipo.querySelector('select').value });
  const fallos = el('div', { 'aria-live': 'polite' });
  return el('section', {}, el('div', { class: 'titulo' }, el('h2', {}, t('csv'))), el('p', { class: 'nota' }, t('csv_nota')),
    el('form', {}, tipo, boton(t('exportar'), { type: 'button', class: 'discreto', onclick: () => { location.href = 'api/' + elegido(); } }),
      el('label', {}, t('importar'), el('input', {
        type: 'file', accept: '.csv,text/csv',
        onchange: ({ target }) => intentar(async () => {
          const [archivo] = target.files;
          if (!archivo) return;
          target.value = '';
          fallos.replaceChildren();
          const r = await pedir(elegido(), archivo);
          if (r.fallos.length) {
            fallos.replaceChildren(el('p', { class: 'MALA' }, t('no_importado')), el('ul', {}, r.fallos.map(f => el('li', {}, `${t('fila', f.fila)}: ${traducir(f.motivo)}`))));
            return;
          }
          avisar(t('importadas', r.guardadas));
          await volver();
        }),
      }))), fallos);
}
