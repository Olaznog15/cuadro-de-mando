import { accion, avisar, conPestanas, elegir, formulario, grupo, intentar, marcadas, pedir, principal, t, tabla, texto } from './comun.js';
import { verActividad, verEmpresa } from './conexiones.js';
import { boton, campo, casilla, el, lista } from './dom.js';

const nombres = (todos, ids) => todos.filter(o => ids.includes(o.id)).map(o => o.nombre).join(', ');
export const verUsuarios = conPestanas('usuarios', { cuentas: verCuentas, empresa: verEmpresa, actividad: verActividad });

async function verCuentas(contenido) {
  const datos = await pedir('usuarios');
  const { usuarios, roles, permisos, departamentos, empleados } = datos;
  contenido.replaceChildren(formulario({}, async ({ rol, ...cuenta }) => {
    await pedir('usuarios', { ...cuenta, roles: [rol] });
    await verUsuarios();
  },
  campo(t('nombre'), { name: 'nombre' }), campo(t('cuenta'), { name: 'cuenta', autocomplete: 'off' }),
  campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, autocomplete: 'new-password' }),
  lista(t('rol'), 'rol', elegir(roles), '3'), boton(t('crear'))),
    tabla(['cuenta', 'nombre', 'roles', 'empleado', 'estado'], usuarios.map(u => el('tr', {},
      el('td', {}, u.cuenta), texto(u.nombre), texto(nombres(roles, u.roles)), texto(nombres(empleados, [u.empleado])), texto(t(u.activo ? 'activa' : 'inactiva'), u.directorio ? ` · ${t('empresa')}` : ''),
      el('td', {}, accion('editar_', () => editarUsuario(u, datos)), ' ', accion(u.activo ? 'desactivar' : 'activar', async () => {
        await pedir('usuarios/activar', { id: u.id, activo: !u.activo });
        await verUsuarios();
      }))))),
    el('div', { class: 'titulo' }, el('h2', {}, t('roles')), accion('crear_rol', () => editarRol({ nombre: '', permisos: ['VER'], departamentos: [], empleados: [] }, datos))),
    tabla(['nombre', 'permisos', 'limites'], roles.map(r => el('tr', {}, el('td', {}, r.nombre), texto(permisos.filter(p => r.permisos.includes(p)).map(p => t(p)).join(', ')),
      texto([nombres(departamentos, r.departamentos), nombres(empleados, r.empleados)].filter(Boolean).join(', ') || t('sin_limites')),
      el('td', {}, accion('copiar', () => editarRol({ ...r, id: null, nombre: '' }, datos)), ' ', r.id === 1 ? '' : accion('editar_', () => editarRol(r, datos)))))));
}

function editar(nombre, guardar, borrar, ...campos) {
  principal.replaceChildren(el('h1', {}, t('editar_de', nombre)), formulario({ class: 'columna ancha' }, async (datos, form) => {
    await guardar(datos, form);
    avisar(t('guardado'));
    await verUsuarios();
  }, ...campos, el('div', { class: 'acciones' }, boton(t('guardar')), boton(t('cancelar'), { type: 'button', class: 'discreto', onclick: () => intentar(verUsuarios) }), borrar)));
}

const editarUsuario = (u, { roles, empleados, conDirectorio }) => editar(u.cuenta,
  ({ nombre, empleado, clave, directorio }, form) => pedir('usuarios/editar', { id: u.id, nombre, empleado, clave, directorio: Boolean(directorio), roles: marcadas(form, 'roles') }), null,
  campo(t('nombre'), { name: 'nombre', value: u.nombre }), grupo('roles', t('roles'), elegir(roles), u.roles),
  lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(empleados)], String(u.empleado ?? '')),
  conDirectorio || u.directorio ? casilla(t('entra_con_empresa'), { name: 'directorio', checked: u.directorio }) : null,
  campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, required: false, autocomplete: 'new-password', placeholder: t('clave_conservar') }));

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
