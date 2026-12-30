import { avisar, formulario, pedir, principal, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { IDIOMAS } from './idioma.js';

export async function verAjustes() {
  const { ajustes, colores } = await pedir('ajustes');
  const guardado = async () => {
    avisar(t('guardado'));
    await verAjustes();
  };
  principal.replaceChildren(el('h1', {}, t('ajustes')), formularioColores(colores, guardado),
    formulario({ class: 'columna ancha' }, async datos => {
      await pedir('ajustes', datos);
      await guardado();
    }, el('h2', {}, t('textos_informes')), el('p', { class: 'nota' }, t('textos_nota')),
    el('div', { class: 'campos' }, Object.entries(ajustes).map(([clave, valor]) => control(clave, valor))), boton(t('guardar'))));
}

function control(clave, valor) {
  if (clave.startsWith('TITULO_')) return campo(t(clave), { name: clave, value: valor, placeholder: t(clave), required: false, maxlength: 60 });
  if (clave.startsWith('CABECERA_')) return campo(t(clave), { name: clave, value: valor, type: 'color' });
  if (clave === 'NIVELES_PERSONAL') return el('label', {}, t(clave), el('textarea', { name: clave, rows: 3, maxlength: 500 }, valor));
  if (clave === 'PLANTILLA_CORREO') return el('label', {}, t(clave), el('textarea', { name: clave, rows: 6, maxlength: 10_000, class: 'codigo', spellcheck: 'false' }, valor));
  if (clave === 'IDIOMA') return lista(t(clave), clave, Object.entries(IDIOMAS), valor);
  return campo(t(clave), { name: clave, value: valor, inputmode: 'numeric' });
}

function formularioColores(colores, guardado) {
  const fila = ({ desde, texto, fondo }) => {
    const muestra = el('td', { class: 'izquierda' }, t('muestra'));
    const linea = el('tr', { oninput: () => pintar() },
      el('td', {}, el('input', { value: desde, inputmode: 'numeric', required: true, size: 12, 'aria-label': t('desde_puntos') })),
      ...[[texto, 'color_texto'], [fondo, 'color_fondo']].map(([valor, n]) => el('td', {}, el('input', { type: 'color', value: valor, 'aria-label': t(n) }))),
      muestra, el('td', {}, boton(t('eliminar'), { type: 'button', class: 'discreto', onclick: () => linea.remove() })));
    const pintar = () => {
      const [, tinta, papel] = linea.querySelectorAll('input');
      Object.assign(muestra.style, { color: tinta.value, background: papel.value });
    };
    pintar();
    return linea;
  };
  const cuerpo = el('tbody', {}, colores.map(fila));
  return formulario({ class: 'columna ancha' }, async () => {
    await pedir('colores', {
      colores: [...cuerpo.rows].map(f => {
        const [desde, texto, fondo] = [...f.querySelectorAll('input')].map(i => i.value);
        return { desde, texto, fondo };
      }),
    });
    await guardado();
  }, el('h2', {}, t('colores')), el('p', { class: 'nota' }, t('colores_nota')),
  el('div', { class: 'tabla' }, el('table', { class: 'compacta' }, el('thead', {}, el('tr', {}, ['desde_puntos', 'color_texto', 'color_fondo', 'muestra'].map(c => el('th', { class: 'izquierda' }, t(c))), el('th', {}))), cuerpo)),
  el('div', { class: 'acciones' }, boton(t('guardar')),
    boton(t('agregar_color'), { type: 'button', class: 'discreto', onclick: () => cuerpo.append(fila({ desde: '', texto: '#1c2b30', fondo: '#ffffff' })) })));
}
