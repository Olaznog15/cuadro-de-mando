import { accion, avisar, conPestanas, elegir, eliminar, formulario, FRECUENCIAS, grupo, intentar, marcadas, momento, nada, pedir, t, tabla, texto, traducir } from './comun.js';
import { verArchivos, verLlaves } from './conexiones.js';
import { boton, campo, casilla, el, lista } from './dom.js';
import { tabla as tablaFichas } from './fichas.js';
import { lugar } from './filtro.js';
import { formato } from './idioma.js';

export const verAutomatico = conPestanas('automatico', { tareas: verTareas, programas: verProgramas, archivos: contenido => verArchivos(contenido, verAutomatico), llaves: verLlaves, correo: verCorreo, procesos: verProcesos });

const DIAS = Array.from({ length: 7 }, (_, i) => [String(i + 1), new Intl.DateTimeFormat(formato, { weekday: 'long', timeZone: 'UTC' }).format(new Date(Date.UTC(2024, 0, i + 1)))]);
const cifras = n => Array.from({ length: n }, (_, i) => [String(i), String(i).padStart(2, '0')]);
const cuando = c => [c.dia ? DIAS[c.dia - 1][1] : t('cada_dia'), c.hora == null ? c.minuto == null ? t('cada_minuto') : t('cada_hora', String(c.minuto).padStart(2, '0'))
  : `${String(c.hora).padStart(2, '0')}:${c.minuto == null ? '**' : String(c.minuto).padStart(2, '0')}`].join(', ');

async function verTareas(contenido) {
  const datos = await pedir('tareas');
  const volver = () => verTareas(contenido);
  contenido.replaceChildren(el('div', { class: 'acciones barra' }, accion('crear_tarea', () => editarTarea(contenido, null, datos, volver), '')), el('p', { class: 'nota' }, t('tareas_nota')),
    tabla(['nombre', 'cuando', 'ultima_vez', 'estado'], datos.tareas.map(x => el('tr', {}, el('td', {}, x.nombre), texto(cuando(x.cuando)), texto(x.ultima ? momento(new Date(x.ultima) / 1000) : '–'), texto(t(x.activa ? 'activa' : 'inactiva')),
      el('td', {}, accion('hacer_ahora', async () => {
        await pedir('tareas/hacer', { id: x.id });
        avisar(t('hecho'));
        await volver();
      }), ' ', accion('editar_', () => editarTarea(contenido, x, datos, volver)))))));
}

async function verProgramas(contenido) {
  contenido.replaceChildren(el('p', { class: 'nota' }, t('programas_nota')),
    await tablaFichas('PROGRAMA', 'programas', ['codigo', 'nombre', 'lenguaje', 'momento', 'sobre'], verAutomatico));
}

async function editarTarea(contenido, tarea, { tipos, avisar: modos }, volver) {
  const opciones = await pedir('opciones');
  const [{ filas: programas }, { filas: transferencias }] = await Promise.all(['PROGRAMA', 'TRANSFERENCIA'].map(f => pedir('fichas?tipo=' + f)));
  const x = tarea ?? { nombre: '', tipo: 'AVISO_PUNTUACIONES', activa: true, cuando: { hora: 8, minuto: 0 }, avisar: 'FALLO', contacto: '', aviso: { frecuencia: 'ANUAL', para: '' } };
  const a = x.aviso;
  const todos = lista => [['', t('todos')], ...lista];
  const para = campo(t('para'), { name: 'para', value: a.para, required: false, maxlength: 500 });
  const programa = lista(t('PROGRAMA'), 'programa', [['', t('ninguno')], ...elegir(programas)], String(x.programa ?? ''));
  const transferencia = lista(t('TRANSFERENCIA'), 'transferencia', [['', t('ninguno')], ...elegir(transferencias)], String(x.transferencia ?? ''));
  const extra = el('fieldset', {}, el('legend', {}, t('que_puntuaciones')),
    lista(t('vision'), 'vision', todos(elegir(opciones.visiones)), String(a.vision ?? '')),
    lista(t('nivel'), 'nivel', todos(['VISION', 'PERSPECTIVA', 'OBJETIVO', 'KPI'].map(n => [n, t('TITULO_' + n)])), a.nivel ?? ''),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, a.frecuencia), ...lugar(opciones, String(a.departamento ?? ''), String(a.empleado ?? '')),
    campo(t('puntuacion_desde'), { name: 'minimo', value: a.minimo ?? '', inputmode: 'decimal', required: false }), campo(t('puntuacion_hasta'), { name: 'maximo', value: a.maximo ?? '', inputmode: 'decimal', required: false }));
  const tipo = lista(t('tipo'), 'tipo', tipos.map(n => [n, t(n)]), x.tipo);
  const mostrar = () => {
    const elegido = tipo.querySelector('select').value;
    extra.hidden = elegido !== 'AVISO_PUNTUACIONES';
    programa.hidden = elegido !== 'PROGRAMA';
    transferencia.hidden = elegido !== 'TRANSFERENCIA';
    para.hidden = ['HISTORICO', 'COPIA'].includes(elegido);
  };
  tipo.addEventListener('change', mostrar);
  mostrar();
  const historial = el('section');
  contenido.replaceChildren(el('h1', {}, t(tarea ? 'editar_' : 'crear_tarea')), formulario({ class: 'columna ancha' }, async datos => {
    await pedir('tareas', { ...datos, id: tarea?.id });
    avisar(t('guardado'));
    await volver();
  }, campo(t('nombre'), { name: 'nombre', value: x.nombre, maxlength: 100 }), tipo, casilla(t('activa'), { name: 'activa', checked: x.activa }),
  el('fieldset', {}, el('legend', {}, t('cuando')), lista(t('dia'), 'dia', todos(DIAS), String(x.cuando.dia ?? '')), lista(t('hora'), 'hora', todos(cifras(24)), String(x.cuando.hora ?? '')), lista(t('minuto'), 'minuto', todos(cifras(60)), String(x.cuando.minuto ?? ''))),
  programa, transferencia, para, extra, el('fieldset', {}, el('legend', {}, t('como_ha_ido')), lista(t('avisar'), 'avisar', modos.map(m => [m, t('avisar_' + m)]), x.avisar), campo(t('avisar_a'), { name: 'contacto', value: x.contacto, required: false, maxlength: 500 })),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), tarea ? eliminar(x.nombre, async () => {
    await pedir('tareas/borrar', { id: tarea.id });
    await volver();
  }) : null)), historial);
  if (!tarea) return;
  const { ejecuciones } = await pedir('tareas/ejecuciones?id=' + tarea.id);
  historial.replaceChildren(el('h2', { class: 'separado' }, t('ultimas_veces')), ejecuciones.length ? el('div', { class: 'tabla' }, el('table', {}, el('tbody', {},
    ejecuciones.map(e => el('tr', {}, texto(momento(e.inicio)), texto(e.error ? traducir(e.error) : t('bien'))))))) : nada('vacio'));
}

async function verCorreo(contenido) {
  const { servidor: s, seguridades, conClave, envios } = await pedir('correo');
  const abrir = () => verCorreo(contenido);
  const con = (ruta, id) => async () => {
    await pedir('correo/' + ruta, { id });
    await abrir();
  };
  contenido.replaceChildren(formulario({ class: 'columna ancha' }, async datos => {
    await pedir('correo', datos);
    avisar(t('guardado'));
    await abrir();
  }, el('h2', {}, t('servidor_correo')), el('p', { class: 'nota' }, t('correo_nota')), casilla(t('enviar_correos'), { name: 'activo', checked: s.activo }),
  campo(t('servidor'), { name: 'servidor', value: s.servidor, placeholder: 'smtp.example.org' }), campo(t('puerto'), { name: 'puerto', value: s.puerto, inputmode: 'numeric' }),
  lista(t('seguridad'), 'seguridad', seguridades.map(n => [n, t('seguridad_' + n)]), s.seguridad), campo(t('usuario'), { name: 'usuario', value: s.usuario, required: false, autocomplete: 'off' }),
  campo(t('clave'), { name: 'clave', type: 'password', required: false, autocomplete: 'new-password', placeholder: conClave ? t('clave_guardada') : '' }), campo(t('remitente'), { name: 'remitente', value: s.remitente, type: 'email' }), boton(t('guardar'))),
  s.servidor ? formulario({}, async datos => {
    await pedir('correo/probar', datos);
    avisar(t('correo_enviado'));
  }, campo(t('probar_con'), { name: 'para', type: 'email' }), boton(t('probar'))) : '',
  el('h2', { class: 'separado' }, t('envios')), envios.length ? tabla(['momento', 'para', 'asunto', 'estado'], envios.map(e => el('tr', {}, texto(momento(e.creado)), texto(e.para), texto(e.asunto), texto(t(e.estado), e.error ? el('div', { class: 'nota' }, e.error) : null),
    el('td', {}, e.estado === 'ENVIADO' ? null : accion('reintentar', con('reintentar', e.id)), ' ', accion('eliminar', con('borrar', e.id)))))) : nada('vacio'));
}

async function verProcesos(contenido) {
  const { procesos, roles } = await pedir('procesos');
  const abrir = () => verProcesos(contenido);
  contenido.replaceChildren(el('p', { class: 'nota' }, t('procesos_nota')), ...procesos.map(p => el('article', { class: 'panel proceso' },
    el('div', { class: 'titulo' }, el('h2', {}, t(p.clave)), el('small', {}, t('version', p.version)), el('a', { href: 'api/procesos/archivo?proceso=' + encodeURIComponent(p.clave) }, t('descargar_bpmn'))),
    p.pasos.map(paso => {
      const cambiar = el('div', { onchange: () => intentar(async () => {
        await pedir('procesos/roles', { proceso: p.clave, paso: paso.nombre, roles: marcadas(cambiar, 'roles') });
        avisar(t('guardado'));
      }) }, grupo('roles', t('responde', t(paso.nombre)), elegir(roles), paso.roles));
      return cambiar;
    }),
    el('details', {}, el('summary', {}, t('ver_dibujo')), el('div', { class: 'tabla' }, el('img', { class: 'dibujo', alt: t(p.clave), loading: 'lazy', src: `api/procesos/dibujo?proceso=${encodeURIComponent(p.clave)}&v=${p.version}` }))))),
  el('label', { class: 'subir' }, t('subir_bpmn'), el('input', {
    type: 'file', accept: '.bpmn,.xml',
    onchange: evento => intentar(async () => {
      const archivo = evento.target.files[0];
      if (!archivo) return;
      await pedir('procesos?' + new URLSearchParams({ nombre: archivo.name }), archivo);
      avisar(t('guardado'));
      await abrir();
    }),
  })));
}
