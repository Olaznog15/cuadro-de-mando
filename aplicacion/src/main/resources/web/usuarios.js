import { avisar, elegir, formulario, intentar, pedir, principal, t } from './comun.js';
import { boton, campo, casilla, el, lista } from './dom.js';

const nombres = (todos, ids) => todos.filter(o => ids.includes(o.id)).map(o => o.nombre).join(', ');
const grupo = (nombre, leyenda, opciones, elegidas) => el('fieldset', { 'data-grupo': nombre }, el('legend', {}, leyenda),
  opciones.map(([valor, texto]) => casilla(texto, { value: valor, checked: elegidas.map(String).includes(valor) })));
const marcadas = (form, nombre) => [...form.querySelectorAll(`[data-grupo=${nombre}] :checked`)].map(c => c.value);
const tabla = (columnas, filas) => el('div', { class: 'tabla' }, el('table', {},
  el('thead', {}, el('tr', {}, columnas.map(c => el('th', { class: 'izquierda' }, t(c))), el('th', {}))), el('tbody', {}, filas)));
const texto = contenido => el('td', { class: 'izquierda' }, contenido);

export async function verUsuarios() {
  const datos = await pedir('usuarios');
  const { usuarios, roles, permisos, departamentos, empleados } = datos;
  const accion = (clave, hacer) => boton(t(clave), { class: 'discreto', type: 'button', onclick: () => intentar(hacer) });
  principal.replaceChildren(el('h1', {}, t('usuarios')),
    formulario({}, async ({ rol, ...cuenta }) => {
      await pedir('usuarios', { ...cuenta, roles: [rol] });
      await verUsuarios();
    },
    campo(t('nombre'), { name: 'nombre' }), campo(t('cuenta'), { name: 'cuenta', autocomplete: 'off' }),
    campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, autocomplete: 'new-password' }),
    lista(t('rol'), 'rol', elegir(roles), '3'), boton(t('crear'))),
    tabla(['cuenta', 'nombre', 'roles', 'empleado', 'estado'], usuarios.map(u => el('tr', {},
      el('td', {}, u.cuenta), texto(u.nombre), texto(nombres(roles, u.roles)), texto(nombres(empleados, [u.empleado])), texto(t(u.activo ? 'activa' : 'inactiva')),
      el('td', {}, accion('editar_', () => editarUsuario(u, datos)), ' ', accion(u.activo ? 'desactivar' : 'activar', async () => {
        await pedir('usuarios/activar', { id: u.id, activo: !u.activo });
        await verUsuarios();
      }))))),
    el('div', { class: 'titulo' }, el('h2', {}, t('roles')), accion('crear_rol', () => editarRol({ nombre: '', permisos: ['VER'], departamentos: [], empleados: [] }, datos))),
    tabla(['nombre', 'permisos', 'limites'], roles.map(r => el('tr', {}, el('td', {}, r.nombre), texto(permisos.filter(p => r.permisos.includes(p)).map(p => t(p)).join(', ')),
      texto([nombres(departamentos, r.departamentos), nombres(empleados, r.empleados)].filter(Boolean).join(', ') || t('sin_limites')),
      el('td', {}, r.id === 1 ? '' : accion('editar_', () => editarRol(r, datos)))))));
}

function editar(nombre, guardar, borrar, ...campos) {
  principal.replaceChildren(el('h1', {}, t('editar_') + ' ' + nombre), formulario({ class: 'columna ancha' }, async (datos, form) => {
    await guardar(datos, form);
    avisar(t('guardado'));
    await verUsuarios();
  }, ...campos, el('div', { class: 'acciones' }, boton(t('guardar')), boton(t('cancelar'), { type: 'button', class: 'discreto', onclick: () => intentar(verUsuarios) }), borrar)));
}

const editarUsuario = (u, { roles, empleados }) => editar(u.cuenta,
  ({ nombre, empleado }, form) => pedir('usuarios/editar', { id: u.id, nombre, empleado, roles: marcadas(form, 'roles') }), null,
  campo(t('nombre'), { name: 'nombre', value: u.nombre }), grupo('roles', t('roles'), elegir(roles), u.roles),
  lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(empleados)], String(u.empleado ?? '')));

const editarRol = (r, { permisos, departamentos, empleados }) => editar(r.nombre || t('rol'),
  ({ nombre }, form) => pedir('roles', {
    id: r.id, nombre, permisos: marcadas(form, 'permisos'), departamentos: marcadas(form, 'departamentos'), empleados: marcadas(form, 'empleados'),
  }),
  r.id ? boton(t('eliminar'), {
    type: 'button', class: 'peligro',
    onclick: () => intentar(async () => {
      if (!confirm(t('confirmar', r.nombre))) return;
      await pedir('roles/borrar', { id: r.id });
      await verUsuarios();
    }),
  }) : null,
  campo(t('nombre'), { name: 'nombre', value: r.nombre, maxlength: 100 }), grupo('permisos', t('permisos'), permisos.map(p => [p, t(p)]), r.permisos),
  el('p', { class: 'nota' }, t('limites_nota')), grupo('departamentos', t('departamentos'), elegir(departamentos), r.departamentos),
  grupo('empleados', t('empleados'), elegir(empleados), r.empleados));
