import { elegir, formulario, intentar, pedir, principal, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';

export async function verUsuarios() {
  const { usuarios, roles } = await pedir('usuarios');
  principal.replaceChildren(el('h1', {}, t('usuarios')),
    formulario({}, async ({ rol, ...datos }) => {
      await pedir('usuarios', { ...datos, roles: [rol] });
      await verUsuarios();
    },
    campo(t('nombre'), { name: 'nombre' }), campo(t('cuenta'), { name: 'cuenta', autocomplete: 'off' }),
    campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, autocomplete: 'new-password' }),
    lista(t('rol'), 'rol', elegir(roles), String(roles.at(-1).id)), boton(t('crear'))),
    el('div', { class: 'tabla' }, el('table', {},
      el('thead', {}, el('tr', {}, ['cuenta', 'nombre', 'permisos', 'estado'].map(c => el('th', { class: 'izquierda' }, t(c))), el('th', {}))),
      el('tbody', {}, usuarios.map(u => el('tr', {},
        el('td', {}, u.cuenta), el('td', { class: 'izquierda' }, u.nombre),
        el('td', { class: 'izquierda' }, u.permisos.map(p => t(p)).join(', ')),
        el('td', { class: 'izquierda' }, t(u.activo ? 'activa' : 'inactiva')),
        el('td', {}, boton(t(u.activo ? 'desactivar' : 'activar'), {
          class: 'discreto', type: 'button',
          onclick: () => intentar(async () => {
            await pedir('usuarios/activar', { id: u.id, activo: !u.activo });
            await verUsuarios();
          }),
        }))))))));
}
