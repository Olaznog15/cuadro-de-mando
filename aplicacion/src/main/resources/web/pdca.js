import { verTramite } from './aprobacion.js';
import { accion, avisar, elegir, eliminar, fecha, formulario, FRECUENCIAS, grupo, hoy, intentar, marcadas, pedir, puede, t, tabla, texto } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { celda, salidas } from './resultado.js';

const FASES = ['PLANIFICAR', 'HACER', 'VERIFICAR', 'ACTUAR'];
const plazo = x => `${fecha(x.inicio)} – ${fecha(x.fin)}`;
const area = (clave, valor) => el('label', {}, t(clave), el('textarea', { name: 'descripcion', rows: 2, maxlength: 2000 }, valor));

export async function verPdca(contenido) {
  const id = location.hash.split('/')[2];
  if (id) return verProyecto(contenido, id);
  const { proyectos } = await pedir('pdca');
  contenido.replaceChildren(
    puede('EDITAR') ? el('div', { class: 'acciones barra' }, accion('crear_pdca', () => editar(contenido, null, () => verPdca(contenido)), '')) : '',
    proyectos.length ? tabla(['nombre', 'plazo', 'situacion'], proyectos.map(p => el('tr', {}, el('td', {}, p.nombre), texto(plazo(p)), texto(t(p.situacion)),
      el('td', {}, el('a', { href: '#mejora/pdca/' + p.id }, t('abrir')))))) : el('p', {}, t('vacio')));
}

async function verProyecto(contenido, id) {
  const datos = await pedir('pdca/uno?id=' + id);
  const { proyecto, adjuntos, kpis } = datos;
  const p = proyecto.datos;
  const edita = puede('EDITAR') && !proyecto.aprobado;
  const nombres = (cuales, ids) => datos[cuales].filter(o => ids.includes(o.id)).map(o => o.nombre).join(', ') || '–';
  const abrir = () => verProyecto(contenido, id);
  const archivos = tarea => verAdjuntos(id, tarea, adjuntos.filter(a => a.tarea === tarea), edita, abrir);
  const dato = (clave, ...valor) => el('div', {}, el('dt', {}, t(clave)), el('dd', {}, ...valor));
  contenido.replaceChildren(el('div', { class: 'titulo' }, el('h1', {}, p.nombre), el('div', { class: 'acciones' },
    edita ? accion('editar_', () => editar(contenido, proyecto, abrir)) : null, puede('EDITAR') ? eliminar(p.nombre, async () => {
      await pedir('pdca/borrar', { id });
      location.hash = '#mejora/pdca';
    }) : null)), salidas(p.nombre, contenido),
  p.descripcion ? el('p', { class: 'parrafo' }, p.descripcion) : '',
  el('dl', { class: 'datos' }, dato('situacion', t(proyecto.aprobado ? 'APROBADO' : datos.pendientes.length ? 'EN_APROBACION' : 'BORRADOR')), dato('plazo', plazo(p)),
    dato('departamentos', nombres('departamentos', p.departamentos)), dato('responsables', nombres('empleados', p.empleados)),
    proyecto.cadena.length > 1 ? dato('cadena', ...proyecto.cadena.flatMap((c, i) => [i ? ' → ' : '', c.id === proyecto.id ? el('strong', {}, c.nombre) : el('a', { href: '#mejora/pdca/' + c.id }, c.nombre)])) : null),
  archivos(null),
  el('div', { class: 'tabla' }, el('table', { 'data-hoja': 'PDCA' }, el('thead', {}, el('tr', {}, ['fase', 'nombre', 'descripcion', 'responsables', 'plazo'].map(c => el('th', { class: 'izquierda' }, t(c))))),
    el('tbody', {}, FASES.flatMap(f => p.tareas.filter(x => x.fase === f)).map(x => el('tr', {}, texto(t(x.fase)), texto(x.nombre),
      texto(el('span', { class: 'parrafo' }, x.descripcion), archivos(x.id)), texto(nombres('empleados', x.empleados)), texto(plazo(x))))))),
  el('h2', { class: 'separado' }, t('resultados_kpi')), el('p', { class: 'nota' }, `${t(p.mediciones.frecuencia)}, ${fecha(p.mediciones.desde)} – ${fecha(p.mediciones.hasta)}`),
  kpis.length ? el('div', { class: 'tabla' }, el('table', { 'data-hoja': 'KPI' }, el('thead', {}, el('tr', {}, ['kpi', 'TITULO_META', 'TITULO_MINIMO', 'puntuacion'].map(c => el('th', {}, t(c))))),
    el('tbody', {}, kpis.map(k => el('tr', {}, el('td', {}, k.nombre), el('td', {}, k.objetivo), el('td', {}, k.minimo), celda(k)))))) : el('p', {}, t('SIN_DATOS')),
  verTramite('PDCA', proyecto.id, datos, proyecto.aprobado, abrir));
}

/** @param tarea null para los archivos de todo el proyecto */
function verAdjuntos(id, tarea, adjuntos, edita, alCambiar) {
  if (!adjuntos.length && !edita) return '';
  return el('div', { class: 'adjuntos' }, tarea ? null : el('h2', {}, t('adjuntos')), el('ul', {}, adjuntos.map(a => el('li', {},
    el('a', { href: `api/pdca/adjunto?id=${id}&adjunto=${a.id}`, target: '_blank', rel: 'noopener' }, a.nombre), ' ',
    edita ? eliminar(a.nombre, async () => {
      await pedir('pdca/adjuntos/borrar', { id, adjunto: a.id });
      await alCambiar();
    }) : null))), edita ? el('label', { class: 'subir' }, t('subir_archivo'), el('input', {
    type: 'file',
    onchange: evento => intentar(async () => {
      const archivo = evento.target.files[0];
      if (!archivo) return;
      await pedir('pdca/adjuntos?' + new URLSearchParams({ id, tarea: tarea ?? '', nombre: archivo.name }), archivo);
      await alCambiar();
    }),
  })) : null);
}

async function editar(contenido, proyecto, volver) {
  const opciones = await pedir('opciones');
  const falta = ['departamentos', 'empleados', 'kpis'].find(n => !opciones[n].length);
  if (falta) return avisar(t('crear_antes', t(falta)), true);
  const anio = hoy().slice(0, 4);
  const p = proyecto?.datos ?? {
    nombre: '', descripcion: '', inicio: hoy(), fin: anio + '-12-31', departamentos: [], empleados: [], kpis: [],
    mediciones: { frecuencia: 'ANUAL', desde: anio + '-01-01', hasta: anio + '-12-31' }, tareas: FASES.map(fase => ({ fase, nombre: '', descripcion: '', inicio: hoy(), fin: anio + '-12-31', empleados: [] })),
  };
  const fechas = x => [campo(t('inicio'), { name: 'inicio', type: 'date', value: x.inicio }), campo(t('fin'), { name: 'fin', type: 'date', value: x.fin })];
  const personas = elegir(opciones.empleados);
  const tarea = x => {
    const caja = el('fieldset', { class: 'tarea', 'data-id': x.id }, el('legend', {}, t('tarea')), lista(t('fase'), 'fase', FASES.map(f => [f, t(f)]), x.fase),
      campo(t('nombre'), { name: 'nombre', value: x.nombre, maxlength: 100 }), area('descripcion', x.descripcion), ...fechas(x),
      grupo('empleados', t('responsables'), personas, x.empleados), accion('quitar', () => caja.remove()));
    return caja;
  };
  const tareas = el('div', { class: 'tareas' }, p.tareas.map(tarea));
  const leer = donde => Object.fromEntries([...donde.querySelectorAll('[name]')].map(c => [c.name, c.value]));
  const general = el('div', { class: 'tareas' }, campo(t('nombre'), { name: 'nombre', value: p.nombre, maxlength: 100 }), area('descripcion', p.descripcion), el('div', { class: 'acciones' }, ...fechas(p)),
    grupo('departamentos', t('departamentos'), elegir(opciones.departamentos), p.departamentos), grupo('responsables', t('responsables'), personas, p.empleados),
    grupo('kpis', t('KPI'), elegir(opciones.kpis), p.kpis));
  const mediciones = el('fieldset', {}, el('legend', {}, t('mediciones_informe')), lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, p.mediciones.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: p.mediciones.desde }), campo(t('hasta'), { name: 'hasta', type: 'date', value: p.mediciones.hasta }),
    lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)], String(p.mediciones.departamento ?? '')),
    lista(t('empleado'), 'empleado', [['', t('ninguno')], ...personas], String(p.mediciones.empleado ?? '')));
  contenido.replaceChildren(el('h1', {}, t(proyecto ? 'editar_' : 'crear_pdca')), formulario({ class: 'columna ancha' }, async () => {
    const { id } = await pedir('pdca', {
      id: proyecto?.id, ...leer(general), departamentos: marcadas(general, 'departamentos'), empleados: marcadas(general, 'responsables'), kpis: marcadas(general, 'kpis'),
      mediciones: leer(mediciones), tareas: [...tareas.children].map(c => ({ ...leer(c), id: c.dataset.id, empleados: marcadas(c, 'empleados') })),
    });
    avisar(t('guardado'));
    if (proyecto) await volver();
    else location.hash = '#mejora/pdca/' + id;
  }, general, mediciones, el('h2', {}, t('tareas')), tareas, accion('agregar_tarea', () => tareas.append(tarea({ ...p.tareas.at(-1), id: undefined, nombre: '', descripcion: '', empleados: [], inicio: p.inicio, fin: p.fin, fase: 'HACER' }))),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver))));
}
