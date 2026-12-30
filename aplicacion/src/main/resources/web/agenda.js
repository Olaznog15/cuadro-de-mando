import { accion, avisar, conPestanas, elegir, eliminar, fecha, formulario, hoy, pedir, t, tabla, texto } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { idioma } from './idioma.js';

export const verAgenda = conPestanas('agenda', { notas: verNotas, anuncios: ['ADMINISTRAR', verAnuncios] });

const ocultos = new Set();
/** Los anuncios que tocan ahora, encima de cualquier pantalla. Los ocultados vuelven al recargar la página. */
export async function mostrarAnuncios() {
  const caja = document.querySelector('#anuncios');
  const anuncios = (await pedir('anuncios')).anuncios.filter(a => !ocultos.has(a.id));
  caja.hidden = !anuncios.length;
  caja.replaceChildren(...anuncios.map(a => el('div', {}, el('div', {}, el('strong', {}, a.titulo), el('p', { class: 'parrafo' }, a.texto)), accion('ocultar', async () => {
    ocultos.add(a.id);
    await mostrarAnuncios();
  }))));
}

const sumarMes = (mes, n) => new Date(Date.UTC(+mes.slice(0, 4), +mes.slice(5, 7) - 1 + n, 1)).toISOString().slice(0, 10);
const nombreMes = new Intl.DateTimeFormat(idioma, { month: 'long', year: 'numeric', timeZone: 'UTC' });
const nombreDia = new Intl.DateTimeFormat(idioma, { weekday: 'short', timeZone: 'UTC' });
let mes = hoy().slice(0, 8) + '01';

async function verNotas(contenido) {
  const { notas, correo } = await pedir('notas?mes=' + mes);
  const abrir = () => verNotas(contenido);
  const mover = n => async () => {
    mes = sumarMes(mes, n);
    await abrir();
  };
  const primero = new Date(mes);
  const dias = new Date(new Date(sumarMes(mes, 1)) - 1).getUTCDate();
  const celdas = Array.from({ length: dias }, (_, i) => {
    const dia = mes.slice(0, 8) + String(i + 1).padStart(2, '0');
    return el('div', { class: 'dia' + (dia === hoy() ? ' hoy' : ''), style: i ? {} : { gridColumnStart: (primero.getUTCDay() + 6) % 7 + 1 } },
      el('button', { type: 'button', class: 'numero', 'aria-label': t('crear_nota_el', fecha(dia)), onclick: () => editarNota(contenido, { fecha: dia, desde: '09:00', hasta: '10:00', titulo: '', texto: '', para: '' }, correo, abrir) }, i + 1),
      notas.filter(n => n.fecha === dia).map(n => el('button', { type: 'button', class: 'evento', onclick: () => editarNota(contenido, n, correo, abrir) }, el('time', {}, n.desde), ' ', n.titulo)));
  });
  contenido.replaceChildren(el('div', { class: 'titulo' }, el('h1', {}, nombreMes.format(primero)), el('div', { class: 'acciones' }, accion('mes_anterior', mover(-1)), accion('mes_siguiente', mover(1)))),
    el('p', { class: 'nota' }, t('agenda_nota')), el('div', { class: 'calendario' },
      Array.from({ length: 7 }, (_, i) => el('div', { class: 'semana' }, nombreDia.format(new Date(Date.UTC(2024, 0, i + 1))))), celdas));
}

function editarNota(contenido, nota, correo, volver) {
  contenido.replaceChildren(el('h1', {}, t(nota.id ? 'editar_' : 'crear_nota')), formulario({ class: 'columna ancha' }, async datos => {
    await pedir('notas', { ...datos, id: nota.id });
    avisar(t('guardado'));
    await volver();
  }, campo(t('titulo'), { name: 'titulo', value: nota.titulo, maxlength: 100 }), campo(t('dia'), { name: 'fecha', type: 'date', value: nota.fecha }),
  el('div', { class: 'acciones' }, campo(t('desde'), { name: 'desde', type: 'time', value: nota.desde }), campo(t('hasta'), { name: 'hasta', type: 'time', value: nota.hasta })),
  el('label', {}, t('texto'), el('textarea', { name: 'texto', rows: 4, maxlength: 2000 }, nota.texto)),
  campo(t('avisar_a'), { name: 'para', value: nota.para, required: false, maxlength: 500 }), el('p', { class: 'nota' }, t(correo ? 'avisar_nota' : 'correo_inactivo')),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), nota.id ? eliminar(nota.titulo, async () => {
    await pedir('notas/borrar', { id: nota.id });
    await volver();
  }) : null)));
}

async function verAnuncios(contenido) {
  const { anuncios, usuarios } = await pedir('anuncios/todos');
  const volver = async () => {
    await verAnuncios(contenido);
    await mostrarAnuncios();
  };
  const para = [['', t('todas_cuentas')], ...elegir(usuarios)];
  const editar = a => contenido.replaceChildren(el('h1', {}, t(a.id ? 'editar_' : 'crear_anuncio')), formulario({ class: 'columna ancha' }, async datos => {
    await pedir('anuncios', { ...datos, id: a.id });
    ocultos.delete(a.id);
    avisar(t('guardado'));
    await volver();
  }, campo(t('titulo'), { name: 'titulo', value: a.titulo, maxlength: 100 }), el('label', {}, t('texto'), el('textarea', { name: 'texto', rows: 4, maxlength: 2000 }, a.texto)),
  lista(t('para'), 'usuario', para, String(a.usuario ?? '')),
  el('div', { class: 'acciones' }, campo(t('primer_dia'), { name: 'primer_dia', type: 'date', value: a.primerDia }), campo(t('ultimo_dia'), { name: 'ultimo_dia', type: 'date', value: a.ultimoDia })),
  el('div', { class: 'acciones' }, campo(t('desde'), { name: 'desde', type: 'time', value: a.desde }), campo(t('hasta'), { name: 'hasta', type: 'time', value: a.hasta })),
  el('div', { class: 'acciones' }, boton(t('guardar')), accion('cancelar', volver), a.id ? eliminar(a.titulo, async () => {
    await pedir('anuncios/borrar', { id: a.id });
    await volver();
  }) : null)));
  contenido.replaceChildren(el('div', { class: 'acciones barra' }, accion('crear_anuncio', () => editar({ titulo: '', texto: '', primerDia: hoy(), ultimoDia: hoy(), desde: '00:00', hasta: '23:59' }), '')),
    anuncios.length ? tabla(['titulo', 'para', 'dias', 'horas'], anuncios.map(a => el('tr', {}, el('td', {}, a.titulo), texto(para.find(([id]) => id === String(a.usuario ?? ''))?.[1]),
      texto(`${fecha(a.primerDia)} – ${fecha(a.ultimoDia)}`), texto(`${a.desde} – ${a.hasta}`), el('td', {}, accion('editar_', () => editar(a)))))) : el('p', {}, t('vacio')));
}
