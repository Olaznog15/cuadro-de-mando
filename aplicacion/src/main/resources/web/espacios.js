import { accion, avisar, elegir, eliminar, formulario, nada, pedir, puede, t } from './comun.js';
import { boton, campo, casilla, el, lista } from './dom.js';
import { conInforme } from './filtro.js';
import { dibujar, tarta } from './graficoConsulta.js';
import { AYUDA, AZUL, cifra, ejeTexto, ejeValor, grafico } from './graficos.js';
import { cabeceraVision, celda, marca, salidas } from './resultado.js';

let abierto = null;

/** Páginas compuestas por la organización con los gráficos que elija. */
export async function verEspacios(contenido) {
  const [{ espacios, tipos }, { consultas }] = await Promise.all([pedir('espacios'), pedir('consultas')]);
  const volver = () => verEspacios(contenido);
  const administra = puede('ADMINISTRAR');
  const actual = espacios.find(e => e.id === abierto) ?? espacios[0];
  const zona = el('div');
  contenido.replaceChildren(el('div', { class: 'acciones barra' }, espacios.map(e => boton(e.nombre, {
    type: 'button', class: 'discreto', 'aria-pressed': String(e === actual),
    onclick: () => {
      abierto = e.id;
      volver();
    },
  })), administra ? accion('crear_espacio', () => editar(contenido, null, tipos, consultas, volver), '') : null,
  administra && actual ? accion('editar_', () => editar(contenido, actual, tipos, consultas, volver)) : null), zona);
  if (!actual) {
    zona.replaceChildren(nada('sin_espacios'));
    return;
  }
  await conInforme(zona, async (resultado, informe) => {
    const paneles = await Promise.all(actual.paneles.map(async p => {
      const contenidoPanel = await PINTAR[p.tipo](p, informe, consultas, `id=${actual.id}&panel=${actual.paneles.indexOf(p)}`);
      return el('article', { class: 'panel' + (p.ancho === 2 ? ' entera' : '') }, el('h3', {}, p.titulo || consultas.find(c => c.id === p.consulta)?.nombre || t(p.tipo)), contenidoPanel);
    }));
    resultado.replaceChildren(cabeceraVision(informe.vision), salidas(actual.nombre, resultado), actual.descripcion ? el('p', { class: 'nota' }, actual.descripcion) : '', el('div', { class: 'espacio' }, paneles));
  });
}

const PINTAR = {
  TARTA_PESOS: (p, { vision }) => tarta({ nombre: '', valores: new Map(vision.hijos.map(h => [h.nombre, h.peso])) }),
  BARRAS_PERSPECTIVAS: (p, { vision }) => grafico({
    grid: { left: 8, right: 8, top: 24, bottom: 8, containLabel: true }, tooltip: { ...AYUDA, valueFormatter: cifra }, xAxis: ejeTexto(vision.hijos.map(h => h.nombre), { axisLabel: { interval: 0, width: 90, overflow: 'break', color: '#56676d' } }), yAxis: ejeValor(),
    series: [{ type: 'bar', barMaxWidth: 40, itemStyle: { color: AZUL, borderRadius: [4, 4, 0, 0] }, label: { show: true, position: 'top', color: '#1c2b30', formatter: ({ value }) => cifra(value) }, data: vision.hijos.map(h => h.valor) }],
  }, { alto: 280, etiqueta: p.titulo || t(p.tipo) }),
  LINEAS_FECHAS: (p, { columnas, vision }) => grafico({
    grid: { left: 8, right: 16, top: 12, bottom: 8, containLabel: true }, tooltip: { ...AYUDA, trigger: 'axis', valueFormatter: cifra }, xAxis: ejeTexto(columnas), yAxis: ejeValor(),
    series: [{ type: 'line', name: vision.nombre, symbolSize: 8, lineStyle: { width: 2 }, itemStyle: { color: AZUL }, data: vision.periodos.map(x => x.valor) }],
  }, { alto: 280, etiqueta: p.titulo || t(p.tipo) }),
  TABLA_KPI: (p, { vision }) => el('div', { class: 'tabla' }, el('table', { 'data-hoja': p.titulo || t(p.tipo), class: 'compacta' },
    el('thead', {}, el('tr', {}, ['TITULO_PERSPECTIVA', 'TITULO_OBJETIVO', 'TITULO_KPI', 'TITULO_META', 'puntuacion'].map((c, i) => el('th', { class: i < 3 && 'izquierda' }, t(c))))),
    el('tbody', {}, vision.hijos.flatMap(a => a.hijos.flatMap(o => o.hijos.map(k => el('tr', {}, el('td', {}, a.nombre), el('td', { class: 'izquierda' }, o.nombre), el('td', { class: 'izquierda' }, k.nombre, marca(k)), el('td', { 'data-valor': k.objetivo }, cifra(k.objetivo)), celda(k)))))))),
  CONSULTA: async (p, _, consultas) => {
    const consulta = consultas.find(c => c.id === p.consulta);
    return consulta ? dibujar(consulta, await pedir('consultas/hacer?id=' + consulta.id)) : el('p', {}, t('consulta_no_disponible'));
  },
  // Página de otra web, aislada de esta aplicación.
  WEB: p => el('iframe', { src: p.direccion, title: p.titulo || p.direccion, sandbox: 'allow-scripts allow-same-origin allow-popups allow-forms', referrerpolicy: 'no-referrer', loading: 'lazy' }),
  // Código que da otra web, aislado también.
  INCRUSTADO: (p, _, consultas, cual) => el('iframe', { src: 'api/espacios/incrustado?' + cual, title: p.titulo || t(p.tipo), sandbox: 'allow-scripts allow-popups allow-forms', loading: 'lazy' }),
};

function editar(contenido, espacio, tipos, consultas, volver) {
  const e = espacio ?? { nombre: '', descripcion: '', paneles: [{ tipo: 'TARTA_PESOS', ancho: 1 }, { tipo: 'BARRAS_PERSPECTIVAS', ancho: 1 }, { tipo: 'LINEAS_FECHAS', ancho: 2 }] };
  const paneles = el('div', { class: 'tareas' });
  const panel = p => {
    const consulta = lista(t('consulta'), '', [['', t('ninguno')], ...elegir(consultas)], String(p.consulta ?? ''));
    const direccion = campo(t('direccion_web'), { type: 'url', placeholder: 'https://', value: p.tipo === 'WEB' && p.direccion, required: false, maxlength: 1000 });
    const codigo = el('label', {}, t('codigo_incrustar'), el('textarea', { rows: 4, class: 'codigo', maxlength: 10000, spellcheck: 'false' }, p.tipo === 'INCRUSTADO' ? p.direccion : ''), el('small', {}, t('nota_incrustar')));
    const tipo = lista(t('tipo'), '', tipos.map(n => [n, t(n)]), p.tipo);
    const mostrar = () => {
      consulta.hidden = control(tipo).value !== 'CONSULTA';
      direccion.hidden = control(tipo).value !== 'WEB';
      codigo.hidden = control(tipo).value !== 'INCRUSTADO';
    };
    tipo.addEventListener('change', mostrar);
    mostrar();
    const titulo = campo(t('titulo'), { value: p.titulo, required: false, maxlength: 100 });
    const entero = casilla(t('ancho_entero'), { checked: p.ancho === 2 });
    const caja = el('fieldset', { class: 'tarea' }, el('legend', {}, t('panel')), tipo, titulo, consulta, direccion, codigo, entero, el('div', { class: 'acciones' },
      accion('subir', () => caja.previousElementSibling?.before(caja)), accion('quitar', () => caja.remove())));
    caja.leer = () => ({ tipo: control(tipo).value, titulo: control(titulo).value, consulta: control(consulta).value, direccion: control(codigo.hidden ? direccion : codigo).value, entero: control(entero).checked });
    return caja;
  };
  paneles.append(...e.paneles.map(panel));
  contenido.replaceChildren(el('h1', {}, t(espacio ? 'editar_' : 'crear_espacio')), formulario({ class: 'columna ancha' }, async datos => {
    await pedir('espacios', { ...datos, id: espacio?.id, paneles: [...paneles.children].map(c => c.leer()) });
    avisar(t('guardado'));
    await volver();
  }, campo(t('nombre'), { name: 'nombre', value: e.nombre, maxlength: 100 }), el('label', {}, t('campo_descripcion'), el('textarea', { name: 'descripcion', rows: 2, maxlength: 1000 }, e.descripcion)),
  el('h2', {}, t('paneles')), paneles, accion('agregar_panel', () => paneles.append(panel({ tipo: 'TABLA_KPI', ancho: 2 }))),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), espacio ? eliminar(e.nombre, async () => {
    await pedir('espacios/borrar', { id: espacio.id });
    await volver();
  }) : null)));
}

const control = etiqueta => etiqueta.querySelector('input, select, textarea');
