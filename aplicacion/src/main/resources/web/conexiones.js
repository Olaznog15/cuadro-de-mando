import { accion, avisar, elegir, eliminar, formulario, momento, nada, pedir, t, tabla, texto } from './comun.js';
import { boton, campo, casilla, el, lista } from './dom.js';
import { tabla as tablaFichas } from './fichas.js';

const parrafo = (nombre, atributos, valor) => el('label', {}, nombre, el('textarea', { spellcheck: 'false', ...atributos }, valor));

/** Claves con las que otros programas usan la aplicación. */
export async function verLlaves(contenido) {
  const { llaves, cuentas } = await pedir('llaves');
  const abrir = () => verLlaves(contenido);
  const nueva = el('section', { class: 'separado', 'aria-live': 'polite' });
  const api = new URL('api/', location.href.split('#')[0]).href;
  contenido.replaceChildren(el('p', { class: 'nota' }, t('llaves_nota')), formulario({}, async datos => {
    const { clave } = await pedir('llaves', datos);
    await abrir();
    contenido.querySelector('section').replaceChildren(el('div', { class: 'panel' }, el('h2', {}, t('llave_nueva')), el('p', {}, t('llave_nueva_nota')), el('pre', { class: 'codigo' }, clave)));
  }, campo(t('nombre'), { name: 'nombre', maxlength: 100, placeholder: t('llave_ejemplo') }), lista(t('cuenta'), 'usuario', elegir(cuentas)), boton(t('crear_llave'))), nueva,
  llaves.length ? tabla(['nombre', 'cuenta', 'llave_creada', 'ultima_vez'], llaves.map(l => el('tr', {}, el('td', {}, l.nombre), texto(l.cuenta), texto(momento(l.creada)), texto(l.usada ? momento(l.usada) : '–'),
    el('td', {}, eliminar(l.nombre, async () => {
      await pedir('llaves/borrar', { id: l.id });
      await abrir();
    }))))) : nada('vacio'),
  el('h2', { class: 'separado' }, t('como_se_usa')), el('p', { class: 'nota' }, t('api_nota')),
  el('pre', { class: 'codigo' }, `curl -H "Authorization: Bearer …" "${api}informe?vision=1&frecuencia=ANUAL&desde=2026-01-01&hasta=2026-12-31"

curl -H "Authorization: Bearer …" ${api}mediciones \\
  -d '{"kpi": 1, "frecuencia": "MES", "fecha": "2026-03-01", "objetivo": 100, "real": 72.5}'`),
  el('p', { class: 'nota' }, t('soap_nota'), ' ', el('a', { href: 'soap?wsdl', target: '_blank', rel: 'noopener' }, 'soap?wsdl')));
}

/** Servidores de archivos y lo que se trae o se lleva a ellos. «volver» dibuja de nuevo la pantalla entera. */
export async function verArchivos(contenido, volver) {
  const resultado = el('section', { 'aria-live': 'polite' });
  contenido.replaceChildren(el('p', { class: 'nota' }, t('archivos_nota')),
    await tablaFichas('TRANSFERENCIA', 'transferencias', ['codigo', 'nombre', 'sentido', 'servidor_archivos'], volver, f => accion('hacer_ahora', async () => {
      const { resultado: hecho } = await pedir('transferencias/hacer', { id: f.id });
      resultado.replaceChildren(el('div', { class: 'panel' }, el('h2', {}, f.nombre), hecho ? el('pre', { class: 'codigo' }, hecho) : el('p', {}, t('sin_archivos'))));
    })), resultado,
    await tablaFichas('SERVIDOR_ARCHIVOS', 'servidores', ['codigo', 'nombre', 'tipo', 'servidor'], volver, f => accion('probar', async () => {
      avisar(t('servidor_responde', (await pedir('servidores/probar', { id: f.id })).archivos));
    })));
}

/** Entrar con las cuentas del directorio de la empresa. */
export async function verEmpresa(contenido) {
  const { conexion: c, conClave, guardada, roles } = await pedir('directorio');
  contenido.replaceChildren(formulario({ class: 'columna ancha' }, async datos => {
    await pedir('directorio', datos);
    avisar(t('guardado'));
    await verEmpresa(contenido);
  }, el('h2', {}, t('empresa')), el('p', { class: 'nota' }, t('directorio_nota')), casilla(t('directorio_activo'), { name: 'activo', checked: c.activo }),
  campo(t('directorio_url'), { name: 'url', value: c.url, placeholder: 'ldaps://directorio.example.org:636', maxlength: 500 }),
  lista(t('directorio_rol'), 'rol', [['', t('directorio_sin_rol')], ...elegir(roles)], String(c.rol ?? '')),
  el('fieldset', {}, el('legend', {}, t('directorio_buscar')), el('p', { class: 'nota' }, t('directorio_buscar_nota')), el('div', { class: 'campos' },
    campo(t('directorio_cuenta'), { name: 'cuenta', value: c.cuenta, required: false, autocomplete: 'off', maxlength: 500, placeholder: 'cn=lector,dc=example,dc=org' }),
    campo(t('clave'), { name: 'clave', type: 'password', required: false, autocomplete: 'new-password', placeholder: conClave ? t('clave_guardada') : '' }),
    parrafo(t('directorio_bases'), { name: 'bases', rows: 3, maxlength: 2000, placeholder: 'ou=personas,dc=example,dc=org' }, c.bases),
    campo(t('directorio_filtro'), { name: 'filtro', value: c.filtro, required: false, maxlength: 500 }))),
  el('fieldset', {}, el('legend', {}, t('directorio_directo')), el('p', { class: 'nota' }, t('directorio_directo_nota')), el('div', { class: 'campos' },
    campo(t('directorio_directa'), { name: 'directa', value: c.directa, required: false, maxlength: 500, placeholder: '{0}@example.org' }))), boton(t('guardar'))),
  guardada ? el('section', {}, el('h2', { class: 'separado' }, t('probar')), formulario({}, async datos => {
    avisar(t('directorio_bien', (await pedir('directorio/probar', datos)).nombre));
  }, campo(t('cuenta'), { name: 'cuenta', autocomplete: 'off' }), campo(t('clave'), { name: 'clave', type: 'password', autocomplete: 'off' }), boton(t('probar')))) : '');
}

const VERBO = /^(CREAR|EDITAR|ELIMINAR|IMPORTAR|PESOS)_(DEPARTAMENTO|EMPLEADO|VISION|PERSPECTIVA|OBJETIVO|FORMULA|TENDENCIA|AGREGACION|KPI|PRONOSTICO|PROGRAMA|PLANTILLA|FORMULARIO|CUBO|ANALISIS|SERVIDOR_ARCHIVOS|TRANSFERENCIA|MEDICION)$/;
function hecho(accionHecha) {
  const partes = VERBO.exec(accionHecha);
  return partes ? `${t('hecho_' + partes[1])}: ${t(partes[2])}` : t('hecho_' + accionHecha);
}

/** Quién ha hecho qué y cuándo. */
export async function verActividad(contenido) {
  let buscar = '';
  let ultimo = '';
  const cuerpo = el('tbody');
  const mas = accion('ver_mas', () => cargar());
  const cargar = async () => {
    const { apuntes } = await pedir('registro?' + new URLSearchParams({ buscar, antes: ultimo }));
    cuerpo.append(...apuntes.map(a => el('tr', {}, texto(momento(a.instante)), texto(a.cuenta), texto(hecho(a.accion)), el('td', { class: 'izquierda detalle', title: a.detalle }, a.detalle))));
    ultimo = apuntes.at(-1)?.id ?? '';
    mas.hidden = apuntes.length < 100;
  };
  contenido.replaceChildren(el('p', { class: 'nota' }, t('actividad_nota')), formulario({}, async datos => {
    buscar = datos.buscar;
    ultimo = '';
    cuerpo.replaceChildren();
    await cargar();
  }, campo(t('buscar'), { name: 'buscar', type: 'search', required: false }), boton(t('buscar'))),
  el('div', { class: 'tabla' }, el('table', {}, el('thead', {}, el('tr', {}, ['momento', 'cuenta', 'actividad', 'detalle'].map(n => el('th', { class: 'izquierda' }, t(n))))), cuerpo)), mas);
  await cargar();
}
