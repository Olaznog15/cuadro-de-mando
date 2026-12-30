import { avisar, formulario, pedir, principal, t } from './comun.js';
import { boton, campo, casilla, el } from './dom.js';
import { cambiarIdioma, idioma, IDIOMAS } from './idioma.js';

export const elegirIdioma = () => el('select', { 'aria-label': t('idioma'), onchange: e => cambiarIdioma(e.target.value) },
  Object.entries(IDIOMAS).map(([codigo, nombre]) => el('option', { value: codigo, lang: codigo, selected: codigo === idioma }, nombre)));

/** @param alEntrar se llama cuando la sesión ya está abierta */
export function verConfigurar(alEntrar) {
  principal.replaceChildren(formulario({ class: 'columna entrada' }, async datos => {
    await pedir('configurar', { ...datos, idioma });
    await alEntrar();
  },
  el('h1', {}, t('bienvenida')), el('p', { class: 'nota' }, t('bienvenida_nota')),
  campo(t('nombre'), { name: 'nombre', autocomplete: 'name' }),
  campo(t('cuenta'), { name: 'cuenta', autocomplete: 'username' }),
  campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, autocomplete: 'new-password' }),
  casilla(t('ejemplo'), { name: 'ejemplo', checked: true }),
  boton(t('empezar')), elegirIdioma()));
}

export function verEntrar(alEntrar) {
  principal.replaceChildren(formulario({ class: 'columna entrada' }, async datos => {
    await pedir('entrar', datos);
    await alEntrar();
  },
  el('h1', {}, t('aplicacion')),
  campo(t('cuenta'), { name: 'cuenta', autocomplete: 'username', autofocus: true }),
  campo(t('clave'), { name: 'clave', type: 'password', autocomplete: 'current-password' }),
  boton(t('entrar')), elegirIdioma()));
}

export async function verClave() {
  principal.replaceChildren(el('h1', {}, t('clave')), formulario({ class: 'columna' }, async (datos, form) => {
    await pedir('clave', datos);
    form.reset();
    avisar(t('guardado'));
  },
  campo(t('clave_actual'), { name: 'actual', type: 'password', autocomplete: 'current-password' }),
  campo(t('clave_nueva'), { name: 'nueva', type: 'password', minlength: 10, autocomplete: 'new-password' }),
  boton(t('cambiar'))));
}
