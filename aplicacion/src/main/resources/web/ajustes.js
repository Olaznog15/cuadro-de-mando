import { accion, avisar, conPestanas, formulario, intentar, momento, nada, numero, pedir, t, tabla, texto } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { IDIOMAS } from './idioma.js';

export const verAjustes = conPestanas('ajustes', { textos: verTextos, copias: verCopias });

async function verTextos(contenido) {
  const { ajustes: { CARPETA_COPIAS: _, ...ajustes }, colores } = await pedir('ajustes');
  const guardado = async () => {
    avisar(t('guardado'));
    await verTextos(contenido);
  };
  contenido.replaceChildren(formularioColores(colores, guardado),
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

/** Copias de seguridad de todos los datos. */
async function verCopias(contenido) {
  const [{ copias, carpeta, preparada }, { ajustes }] = await Promise.all([pedir('copias'), pedir('ajustes')]);
  const abrir = () => verCopias(contenido);
  const recuperar = async (ruta, datos) => {
    if (!confirm(t('confirmar_recuperar'))) return;
    await pedir(ruta, datos);
    await abrir();
    scrollTo(0, 0);
  };
  contenido.replaceChildren(preparada ? el('div', { class: 'panel destacado' }, el('h2', {}, t('copia_preparada')), el('p', {}, t('copia_preparada_nota')),
    accion('no_recuperar', async () => {
      await pedir('copias/cancelar', {});
      await abrir();
    })) : '',
  el('div', { class: 'acciones barra' }, accion('hacer_copia', async () => {
    await pedir('copias/hacer', {});
    avisar(t('hecho'));
    await abrir();
  }, '')), el('p', { class: 'nota' }, t('copias_nota')),
  copias.length ? tabla(['momento', 'tamano'], copias.map(c => el('tr', {}, el('td', {}, momento(c.instante)), texto(numero.format(c.bytes / 1024 / 1024) + ' MB'),
    el('td', {}, accion('descargar', () => el('a', { href: 'api/copias/bajar?nombre=' + c.nombre, download: c.nombre }).click()), ' ',
      accion('recuperar', () => recuperar('copias/recuperar', { nombre: c.nombre })))))) : nada('sin_copias'),
  formulario({ class: 'columna ancha separado' }, async datos => {
    await pedir('ajustes', { ...ajustes, ...datos });
    avisar(t('guardado'));
    await abrir();
  }, el('h2', {}, t('donde_copias')), el('p', { class: 'nota' }, t('donde_copias_nota')), campo(t('CARPETA_COPIAS'), { name: 'CARPETA_COPIAS', value: ajustes.CARPETA_COPIAS, placeholder: carpeta, required: false, maxlength: 500 }), boton(t('guardar'))),
  el('label', { class: 'subir separado' }, t('recuperar_archivo'), el('input', {
    type: 'file', accept: '.zip',
    onchange: ({ target }) => intentar(async () => {
      if (target.files[0]) await recuperar('copias/subir', target.files[0]);
    }),
  })));
}
