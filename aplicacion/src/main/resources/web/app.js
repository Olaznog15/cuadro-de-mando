import { pedir as pedirApi } from './api.js';
import { boton, campo, casilla, el, lista, valores } from './dom.js';

const textos = await (await fetch('textos/es.json')).json();
const t = (clave, ...datos) => (textos[clave] ?? clave).replace(/\{(\d)\}/g, (_, i) => datos[i]);
const numero = new Intl.NumberFormat('es', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const principal = document.querySelector('main');
const cabecera = document.querySelector('header');
const FRECUENCIAS = ['ANUAL', 'SEMESTRE', 'TRIMESTRE', 'MES', 'SEMANA', 'DIA'].map(f => [f, t(f)]);
const PANTALLAS = { cuadro: ['VER', verCuadro], medir: ['MEDIR', verMedir], usuarios: ['ADMINISTRAR', verUsuarios], clave: ['VER', verClave] };
let usuario = null;
let ultimoFiltro = null;

const pedir = (ruta, datos) => pedirApi(ruta, datos, t('sin_conexion'));

function avisar(texto, error = false) {
  const aviso = document.querySelector('#aviso');
  aviso.textContent = texto;
  aviso.className = error ? 'error' : '';
  aviso.hidden = false;
  clearTimeout(avisar.reloj);
  avisar.reloj = setTimeout(() => { aviso.hidden = true; }, error ? 8000 : 3000);
}

/** Ejecuta una acción y enseña el error si falla. Si la sesión ha caducado, vuelve a la entrada. */
async function intentar(accion) {
  try {
    await accion();
  } catch (error) {
    avisar(error.message, true);
    if (error.codigo === 401) await iniciar();
  }
}

function formulario(atributos, alEnviar, ...campos) {
  return el('form', {
    ...atributos,
    onsubmit: evento => {
      evento.preventDefault();
      const enviar = evento.target.querySelector('button:not([type=button])');
      enviar.disabled = true;
      intentar(() => alEnviar(valores(evento.target), evento.target)).finally(() => { enviar.disabled = false; });
    },
  }, ...campos);
}

async function iniciar() {
  const estado = await pedir('estado');
  usuario = estado.usuario;
  cabecera.hidden = !usuario;
  if (!estado.configurado) return verConfigurar();
  if (!usuario) return verEntrar();
  document.querySelector('#quien').textContent = usuario.nombre;
  await navegar();
}

async function navegar() {
  if (!usuario) return;
  const permitidas = Object.keys(PANTALLAS).filter(p => usuario.permisos.includes(PANTALLAS[p][0]));
  const actual = permitidas.includes(location.hash.slice(1)) ? location.hash.slice(1) : 'cuadro';
  cabecera.querySelector('nav').replaceChildren(...permitidas.map(p =>
    el('a', { href: '#' + p, 'aria-current': p === actual && 'page' }, t(p))));
  await intentar(PANTALLAS[actual][1]);
}

function verConfigurar() {
  principal.replaceChildren(formulario({ class: 'columna entrada' }, async datos => {
    await pedir('configurar', datos);
    await iniciar();
  },
  el('h1', {}, t('bienvenida')), el('p', { class: 'nota' }, t('bienvenida_nota')),
  campo(t('nombre'), { name: 'nombre', autocomplete: 'name' }),
  campo(t('cuenta'), { name: 'cuenta', autocomplete: 'username' }),
  campo(t('clave_nueva'), { name: 'clave', type: 'password', minlength: 10, autocomplete: 'new-password' }),
  casilla(t('ejemplo'), { name: 'ejemplo', checked: true }),
  boton(t('empezar'))));
}

function verEntrar() {
  principal.replaceChildren(formulario({ class: 'columna entrada' }, async datos => {
    await pedir('entrar', datos);
    await iniciar();
  },
  el('h1', {}, 'Cuadro de mando'),
  campo(t('cuenta'), { name: 'cuenta', autocomplete: 'username', autofocus: true }),
  campo(t('clave'), { name: 'clave', type: 'password', autocomplete: 'current-password' }),
  boton(t('entrar'))));
}

const elegir = opciones => opciones.map(o => [String(o.id), o.nombre]);

async function verCuadro() {
  const opciones = await pedir('opciones');
  if (!opciones.visiones.length) {
    principal.replaceChildren(el('p', {}, t('sin_vision')));
    return;
  }
  const anio = new Date().getFullYear();
  const f = ultimoFiltro ?? {
    vision: String(opciones.visiones[0].id), frecuencia: 'ANUAL', desde: `${anio - 7}-01-01`, hasta: `${anio}-12-31`,
    departamento: '', empleado: '',
  };
  const resultado = el('section', { 'aria-live': 'polite' });
  const calcular = async filtro => {
    const informe = await pedir('informe?' + new URLSearchParams(filtro));
    ultimoFiltro = filtro;
    resultado.replaceChildren(...pintarInforme(informe));
  };
  principal.replaceChildren(formulario({}, calcular,
    lista(t('vision'), 'vision', elegir(opciones.visiones), f.vision),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, f.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: f.desde }),
    campo(t('hasta'), { name: 'hasta', type: 'date', value: f.hasta }),
    lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)], f.departamento),
    opciones.empleados.length
      ? lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(opciones.empleados)], f.empleado) : null,
    boton(t('calcular'))), resultado);
  await calcular(f);
}

const mostrar = r => r.estado === 'CORRECTA' ? numero.format(r.valor) : t(r.estado);
const explicar = r => [r.estado === 'CORRECTA' && r.cobertura < 100 ? t('cobertura', r.cobertura) : '', ...r.avisos].filter(Boolean).join('\n');

function celda(r) {
  const nota = explicar(r);
  return el('td', { style: { background: r.fondo, color: r.texto }, title: nota || null }, mostrar(r), nota ? ' *' : '');
}

function pintarInforme({ columnas, vision }) {
  const filas = [];
  const agregar = (nodo, nivel) => {
    filas.push(el('tr', { class: 'nivel' + nivel },
      el('td', {}, nodo.nombre, nodo.valoracion
        ? el('span', { class: nodo.valoracion, title: t(nodo.valoracion), 'aria-label': t(nodo.valoracion), role: 'img' }, nodo.valoracion === 'BUENA' ? ' ▲' : ' ▼') : null),
      el('td', {}, nodo.peso + ' %'), celda(nodo), nodo.periodos.map(celda)));
    nodo.hijos.forEach(h => agregar(h, nivel + 1));
  };
  vision.hijos.forEach(h => agregar(h, 1));
  const nota = explicar(vision);
  return [
    el('div', { class: 'vision', style: { background: vision.fondo, color: vision.texto } },
      el('div', {}, el('h2', {}, vision.nombre), nota ? el('small', {}, nota) : null), el('strong', {}, mostrar(vision))),
    el('div', { class: 'tabla', tabindex: 0 }, el('table', {},
      el('thead', {}, el('tr', {}, el('th', {}, t('vision')), el('th', {}, t('peso')), el('th', {}, t('puntuacion')), columnas.map(c => el('th', {}, c)))),
      el('tbody', {}, filas))),
  ];
}

async function verMedir() {
  const opciones = await pedir('opciones');
  if (!opciones.kpis.length) {
    principal.replaceChildren(el('p', {}, t('sin_vision')));
    return;
  }
  principal.replaceChildren(el('h1', {}, t('medir')), formulario({ class: 'columna' }, async datos => {
    await pedir('mediciones', datos);
    avisar(t('guardado'));
  },
  lista(t('kpi'), 'kpi', elegir(opciones.kpis)),
  lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, 'ANUAL'),
  campo(t('fecha'), { name: 'fecha', type: 'date', value: `${new Date().getFullYear()}-01-01` }),
  lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)]),
  opciones.empleados.length ? lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(opciones.empleados)]) : null,
  campo(t('objetivo'), { name: 'objetivo', inputmode: 'decimal' }),
  campo(t('real'), { name: 'real', inputmode: 'decimal' }),
  boton(t('guardar'))));
}

async function verUsuarios() {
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

async function verClave() {
  principal.replaceChildren(el('h1', {}, t('clave')), formulario({ class: 'columna' }, async (datos, form) => {
    await pedir('clave', datos);
    form.reset();
    avisar(t('guardado'));
  },
  campo(t('clave_actual'), { name: 'actual', type: 'password', autocomplete: 'current-password' }),
  campo(t('clave_nueva'), { name: 'nueva', type: 'password', minlength: 10, autocomplete: 'new-password' }),
  boton(t('cambiar'))));
}

document.querySelector('#salir').textContent = t('salir');
document.querySelector('#salir').addEventListener('click', () => intentar(async () => {
  await pedir('salir', {});
  ultimoFiltro = null;
  await iniciar();
}));
addEventListener('hashchange', navegar);
await intentar(iniciar);
