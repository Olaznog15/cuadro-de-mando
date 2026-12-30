import { verTramite } from './aprobacion.js';
import { accion, avisar, elegir, eliminar, formulario, grupo, hoy, marcadas, pedir, puede, t, tabla, texto } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { salidas } from './resultado.js';

const DECIMAL = v => v == null ? '–' : String(v).replace('.', (1.1).toLocaleString(document.documentElement.lang)[1]);

export async function verEvaluaciones(contenido) {
  const id = location.hash.split('/')[2];
  if (id) return verUna(contenido, id);
  const { evaluaciones, encargos } = await pedir('evaluaciones');
  const volver = () => verEvaluaciones(contenido);
  contenido.replaceChildren(
    encargos.length ? el('section', {}, el('h2', {}, t('por_responder')), tabla(['nombre', 'evaluado', 'estado'], encargos.map(e => el('tr', {}, el('td', {}, e.nombre), texto(e.evaluado.nombre),
      texto(t(e.respondido ? 'respondida' : 'sin_responder')), el('td', {}, accion(e.respondido ? 'corregir' : 'responder', () => responder(contenido, e, volver))))))) : '',
    el('div', { class: 'titulo' }, el('h2', {}, t('evaluaciones')), puede('EDITAR') ? accion('crear_evaluacion', () => editar(contenido, null, volver), '') : null),
    evaluaciones.length ? tabla(['nombre', 'anio', 'situacion'], evaluaciones.map(e => el('tr', {}, el('td', {}, e.nombre), texto(e.anio), texto(t(e.situacion)), el('td', {},
      puede('EDITAR') ? el('a', { href: '#mejora/evaluaciones/' + e.id }, t('abrir')) : null, ' ',
      e.situacion === 'PUBLICADA' ? accion('resultados', () => verResultados(contenido, e, volver)) : null)))) : el('p', {}, t('vacio')));
}

async function verUna(contenido, id) {
  const datos = await pedir('evaluaciones/una?id=' + id);
  const { evaluacion, empleados } = datos;
  const e = evaluacion.datos;
  const abrir = () => verUna(contenido, id);
  const nombres = ids => empleados.filter(x => ids.includes(x.id)).map(x => x.nombre).join(', ');
  const dato = (clave, valor) => el('div', {}, el('dt', {}, t(clave)), el('dd', {}, valor));
  contenido.replaceChildren(el('div', { class: 'titulo' }, el('h1', {}, `${e.nombre} (${e.anio})`), puede('EDITAR') ? el('div', { class: 'acciones' },
    evaluacion.publicada ? null : accion('editar_', () => editar(contenido, evaluacion, abrir)), eliminar(e.nombre, async () => {
      await pedir('evaluaciones/borrar', { id });
      location.hash = '#mejora/evaluaciones';
    })) : null), e.descripcion ? el('p', { class: 'parrafo' }, e.descripcion) : '',
  el('dl', { class: 'datos' }, dato('evaluados', nombres(e.evaluados)), dato('evaluadores', nombres(e.evaluadores)), dato('niveles', e.niveles.map(n => `${n.nombre} (${n.valor})`).join(', '))),
  el('h2', {}, t('preguntas')), el('ol', {}, e.preguntas.map(p => el('li', {}, p.nombre, p.descripcion ? el('div', { class: 'nota parrafo' }, p.descripcion) : null))),
  verTramite('EVALUACION', evaluacion.id, datos, evaluacion.publicada, abrir));
}

async function editar(contenido, evaluacion, volver) {
  const { empleados } = await pedir('opciones');
  if (!empleados.length) return avisar(t('crear_antes', t('empleados')), true);
  const e = evaluacion?.datos ?? {
    nombre: '', anio: hoy().slice(0, 4), descripcion: '', evaluados: [], evaluadores: [], preguntas: [{ nombre: '', descripcion: '' }],
    niveles: ['nivel_mejorable', 'nivel_correcto', 'nivel_bueno', 'nivel_excelente'].map((n, i) => ({ valor: i + 1, nombre: t(n) })),
  };
  const linea = (...campos) => {
    const fila = el('div', { class: 'linea' }, ...campos, accion('quitar', () => fila.remove()));
    return fila;
  };
  const pregunta = p => linea(campo(t('pregunta'), { name: 'nombre', value: p.nombre, maxlength: 100 }), campo(t('descripcion'), { name: 'descripcion', value: p.descripcion, maxlength: 2000, required: false }));
  const nivel = n => linea(campo(t('nivel'), { name: 'nombre', value: n.nombre, maxlength: 100 }), campo(t('valor'), { name: 'valor', value: n.valor, inputmode: 'numeric', size: 4 }));
  const preguntas = el('div', {}, e.preguntas.map(pregunta));
  const niveles = el('div', {}, e.niveles.map(nivel));
  const leer = donde => [...donde.children].map(f => Object.fromEntries([...f.querySelectorAll('[name]')].map(c => [c.name, c.value])));
  const general = el('div', { class: 'tareas' }, campo(t('nombre'), { name: 'nombre', value: e.nombre, maxlength: 100 }), campo(t('anio'), { name: 'anio', type: 'number', min: 1900, max: 2200, value: e.anio }),
    el('label', {}, t('descripcion'), el('textarea', { name: 'descripcion', rows: 2, maxlength: 2000 }, e.descripcion)));
  contenido.replaceChildren(el('h1', {}, t(evaluacion ? 'editar_' : 'crear_evaluacion')), formulario({ class: 'columna ancha' }, async (_, form) => {
    const { id } = await pedir('evaluaciones', {
      ...leer({ children: [general] })[0], id: evaluacion?.id, preguntas: leer(preguntas), niveles: leer(niveles), evaluados: marcadas(form, 'evaluados'), evaluadores: marcadas(form, 'evaluadores'),
    });
    avisar(t('guardado'));
    if (evaluacion) await volver();
    else location.hash = '#mejora/evaluaciones/' + id;
  }, general, el('h2', {}, t('preguntas')), preguntas, accion('agregar_pregunta', () => preguntas.append(pregunta({ nombre: '', descripcion: '' }))),
  el('h2', {}, t('niveles')), niveles, accion('agregar_nivel', () => niveles.append(nivel({ nombre: '', valor: '' }))),
  grupo('evaluados', t('evaluados'), elegir(empleados), e.evaluados), grupo('evaluadores', t('evaluadores'), elegir(empleados), e.evaluadores),
  el('p', { class: 'nota' }, t('evaluadores_nota')), el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver))));
}

async function responder(contenido, encargo, volver) {
  const quien = { id: encargo.evaluacion, evaluado: encargo.evaluado.id };
  const e = await pedir('evaluaciones/preguntas?' + new URLSearchParams(quien));
  contenido.replaceChildren(el('h1', {}, `${e.nombre}: ${encargo.evaluado.nombre}`), e.descripcion ? el('p', { class: 'parrafo' }, e.descripcion) : '',
    formulario({ class: 'columna ancha' }, async (_, form) => {
      await pedir('evaluaciones/responder', {
        ...quien, respuestas: e.preguntas.map(p => ({ pregunta: p.id, valor: form.elements['valor' + p.id].value, comentario: form.elements['comentario' + p.id].value })),
      });
      avisar(t('guardado'));
      await volver();
    }, e.preguntas.map(p => {
      const antes = e.respuestas.find(r => r.pregunta === p.id);
      return el('fieldset', {}, el('legend', {}, p.nombre), p.descripcion ? el('p', { class: 'nota parrafo' }, p.descripcion) : null,
        e.niveles.map(n => el('label', { class: 'casilla' }, el('input', { type: 'radio', name: 'valor' + p.id, value: n.valor, required: true, checked: antes?.valor === n.valor }), n.nombre)),
        el('label', { class: 'entera' }, t('comentario'), el('textarea', { name: 'comentario' + p.id, rows: 2, maxlength: 2000 }, antes?.comentario ?? '')));
    }), el('p', { class: 'nota' }, t('anonimo_nota')), el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver))));
}

async function verResultados(contenido, evaluacion, volver) {
  const { AYUDA, AZUL, cifra, corto, ejeTexto, ejeValor, grafico } = await import('./graficos.js');
  const resultado = el('section', { 'aria-live': 'polite' });
  const abrir = async ({ evaluado }) => {
    const { informe, niveles } = await pedir('evaluaciones/informe?' + new URLSearchParams({ id: evaluacion.id, evaluado }));
    const nombre = evaluacion.evaluados.find(x => String(x.id) === String(evaluado)).nombre;
    const filas = informe.resultados.filter(r => r.media != null).reverse();
    resultado.replaceChildren(salidas(`${evaluacion.nombre} ${nombre}`, resultado), el('h2', {}, nombre), el('p', { class: 'nota' }, t('han_respondido', informe.respuestas, informe.encargos)),
      filas.length ? grafico({
        grid: { left: 20, right: 40, top: 8, bottom: 4, containLabel: true }, tooltip: { ...AYUDA, valueFormatter: cifra },
        xAxis: ejeValor({ min: Math.min(0, niveles[0].valor), max: niveles.at(-1).valor }), yAxis: ejeTexto(filas.map(r => r.pregunta), { axisLabel: { formatter: n => corto(n, 32), color: '#1c2b30' }, axisLine: { show: false } }),
        series: [{ type: 'bar', name: t('media'), barMaxWidth: 18, itemStyle: { color: AZUL, borderRadius: [0, 4, 4, 0] }, label: { show: true, position: 'right', color: '#1c2b30', formatter: ({ value }) => DECIMAL(value) }, data: filas.map(r => r.media) }],
      }, { alto: 40 + filas.length * 34, etiqueta: `${evaluacion.nombre}: ${nombre}` }) : '',
      el('div', { class: 'tabla' }, el('table', { 'data-hoja': nombre }, el('thead', {}, el('tr', {}, el('th', {}, t('pregunta')), el('th', {}, t('media')), niveles.map(n => el('th', {}, `${n.nombre} (${n.valor})`)), el('th', { class: 'izquierda' }, t('comentarios')))),
        el('tbody', {}, informe.resultados.map(r => el('tr', {}, el('td', {}, r.pregunta), el('td', r.media == null ? {} : { 'data-valor': r.media }, DECIMAL(r.media)), r.votos.map(v => el('td', {}, v)), texto(r.comentarios.map(c => el('div', { class: 'parrafo' }, c)))))))));
  };
  contenido.replaceChildren(el('div', { class: 'titulo' }, el('h1', {}, `${evaluacion.nombre} (${evaluacion.anio})`), accion('volver', volver)),
    evaluacion.evaluados.length > 1 ? formulario({}, abrir, lista(t('evaluado'), 'evaluado', elegir(evaluacion.evaluados)), boton(t('abrir'))) : '', resultado);
  await abrir({ evaluado: evaluacion.evaluados[0].id });
}
