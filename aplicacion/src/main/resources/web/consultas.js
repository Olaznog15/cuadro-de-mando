import { accion, avisar, conPestanas, elegir, eliminar, formulario, intentar, nada, pedir, puede, t, tabla, texto } from './comun.js';
import { boton, campo, casilla, el, lista } from './dom.js';
import { verCubos } from './cubos.js';
import { verFormularios, verPlantillas } from './disenos.js';
import { dibujar, tablaDatos } from './graficoConsulta.js';
import { salidas } from './resultado.js';

export const verConsultas = conPestanas('consultas', {
  guardadas: verGuardadas, plantillas: verPlantillas, formularios: verFormularios, cubos: verCubos, fuentes: ['ADMINISTRAR', verFuentes],
});

async function verGuardadas(contenido) {
  const { consultas, graficos } = await pedir('consultas');
  const administra = puede('ADMINISTRAR');
  const volver = () => verGuardadas(contenido);
  const resultado = el('section', { 'aria-live': 'polite' });
  const hacer = async c => {
    const datos = await pedir('consultas/hacer?id=' + c.id);
    resultado.replaceChildren(salidas(c.nombre, resultado), el('h2', {}, c.nombre), dibujar(c, datos), c.grafico === 'TABLA' ? '' : tablaDatos(c.nombre, datos));
    resultado.scrollIntoView({ block: 'nearest' });
  };
  contenido.replaceChildren(administra ? el('div', { class: 'acciones barra' }, accion('crear_consulta', () => editar(contenido, null, graficos, volver), '')) : '',
    consultas.length ? tabla(['nombre', 'grafico'], consultas.map(c => el('tr', {}, el('td', {}, c.nombre), texto(t(c.grafico)),
      el('td', {}, accion('abrir', () => hacer(c)), ' ', administra ? accion('editar_', () => editar(contenido, c, graficos, volver)) : null)))) : nada('vacio'), resultado);
}

async function editar(contenido, consulta, graficos, volver) {
  const { fuentes } = await pedir('fuentes');
  const c = consulta ?? { nombre: '', fuente: '', sql: '', grafico: 'TABLA', paraTodos: false, series: [] };
  const prueba = el('section', { 'aria-live': 'polite' });
  const tablas = el('ul');
  let columnas = [];
  const serie = ({ etiqueta, valor }) => {
    const linea = el('div', { class: 'linea', 'data-serie': '' }, ...[['etiqueta', etiqueta], ['valor', valor]].map(([n, v]) => campo(t('columna_' + n), { 'data-dato': n, value: v, list: 'columnas', maxlength: 100, required: false })),
      boton(t('quitar'), { type: 'button', class: 'discreto', onclick: () => linea.remove() }));
    return linea;
  };
  const series = el('div', {}, (c.series.length ? c.series : [{}]).map(serie));
  const leer = () => [...series.children].map(l => Object.fromEntries([...l.querySelectorAll('[data-dato]')].map(i => [i.dataset.dato, i.value])));
  const nombres = el('datalist', { id: 'columnas' });
  const form = formulario({ class: 'columna ancha' }, async datos => {
    await pedir('consultas', { ...datos, id: consulta?.id, series: leer() });
    avisar(t('guardado'));
    await volver();
  }, campo(t('nombre'), { name: 'nombre', value: c.nombre, maxlength: 100 }), lista(t('fuente'), 'fuente', [['', t('esta_aplicacion')], ...elegir(fuentes)], String(c.fuente ?? '')),
  el('label', {}, t('consulta_sql'), el('textarea', { name: 'sql', rows: 8, required: true, spellcheck: 'false', class: 'codigo' }, c.sql)),
  el('details', { ontoggle: evento => evento.target.open && intentar(async () => {
    const lista = await pedir('fuentes/tablas?fuente=' + form.elements.fuente.value);
    tablas.replaceChildren(...lista.tablas.map(x => el('li', {}, x)));
  }) }, el('summary', {}, t('tablas')), tablas),
  el('div', { class: 'acciones' }, accion('probar', async () => {
    const { fuente, sql, grafico } = form.elements;
    const datos = await pedir('consultas/probar', { fuente: fuente.value, sql: sql.value });
    columnas = datos.columnas;
    nombres.replaceChildren(...columnas.map(value => el('option', { value })));
    const suyas = leer().filter(s => s.etiqueta && s.valor);
    prueba.replaceChildren(suyas.length ? dibujar({ nombre: c.nombre, grafico: grafico.value, series: suyas }, datos) : '', tablaDatos(t('probar'), datos));
  })),
  lista(t('grafico'), 'grafico', graficos.map(g => [g, t(g)]), c.grafico), el('h2', {}, t('series')), el('p', { class: 'nota' }, t('series_nota')), nombres, series,
  accion('agregar_serie', () => series.append(serie({}))), casilla(t('para_todos'), { name: 'para_todos', checked: c.paraTodos }),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), consulta ? eliminar(c.nombre, async () => {
    await pedir('consultas/borrar', { id: consulta.id });
    await volver();
  }) : null));
  contenido.replaceChildren(el('h1', {}, t(consulta ? 'editar_' : 'crear_consulta')), form, prueba);
}

async function verFuentes(contenido) {
  const { fuentes } = await pedir('fuentes');
  const volver = () => verFuentes(contenido);
  contenido.replaceChildren(el('div', { class: 'acciones barra' }, accion('crear_fuente', () => editarFuente(contenido, null, volver), '')), el('p', { class: 'nota' }, t('fuentes_nota')),
    fuentes.length ? tabla(['nombre', 'direccion_jdbc'], fuentes.map(f => el('tr', {}, el('td', {}, f.nombre), texto(f.url), el('td', {}, accion('editar_', () => editarFuente(contenido, f, volver)))))) : nada('vacio'));
}

function editarFuente(contenido, fuente, volver) {
  const f = fuente ?? { nombre: '', url: '', usuario: '' };
  contenido.replaceChildren(el('h1', {}, t(fuente ? 'editar_' : 'crear_fuente')), formulario({ class: 'columna ancha' }, async datos => {
    await pedir('fuentes', { ...datos, id: fuente?.id });
    avisar(t('guardado'));
    await volver();
  }, campo(t('nombre'), { name: 'nombre', value: f.nombre, maxlength: 100 }), campo(t('direccion_jdbc'), { name: 'url', value: f.url, placeholder: 'jdbc:postgresql://localhost/datos', maxlength: 1000 }),
  campo(t('usuario'), { name: 'usuario', value: f.usuario, required: false, autocomplete: 'off', maxlength: 100 }),
  campo(t('clave'), { name: 'clave', type: 'password', required: false, autocomplete: 'new-password', placeholder: f.conClave ? t('clave_guardada') : '' }),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), fuente ? eliminar(f.nombre, async () => {
    await pedir('fuentes/borrar', { id: fuente.id });
    await volver();
  }) : null)));
}
