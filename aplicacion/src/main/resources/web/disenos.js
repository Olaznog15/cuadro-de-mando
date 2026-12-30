import { pedirArchivo } from './api.js';
import { accion, avisar, cabeza, formulario, intentar, nada, pedir, puede, t, tabla, texto, traducir } from './comun.js';
import { verConsultas } from './consultas.js';
import { boton, campo, casilla, el } from './dom.js';
import { ejemplos } from './ejemplos.js';
import { editar } from './fichas.js';

/** Lista de una clase de diseño. Quien administra también puede crearlos y cambiarlos. */
export async function listaDisenos(tipo, abrir) {
  const { disenos } = await pedir('disenos?tipo=' + tipo);
  const administra = puede('ADMINISTRAR');
  const volver = () => verConsultas();
  const cambiar = async d => editar(tipo, (await pedir('fichas?tipo=' + tipo)).filas.find(f => f.id === d.id), volver);
  return [el('p', { class: 'nota' }, t('nota_' + tipo)),
    administra ? el('div', { class: 'acciones barra' }, accion('crear_' + tipo, () => editar(tipo, null, volver, ejemplos()[tipo]), '')) : '',
    disenos.length ? tabla(['nombre', 'descripcion'], disenos.map(d => el('tr', {}, el('td', {}, d.nombre), texto(d.descripcion),
      el('td', {}, accion('abrir', () => abrir(d)), ' ', administra ? accion('editar_', () => cambiar(d)) : null)))) : nada('vacio')];
}

export async function verPlantillas(contenido) {
  const sitio = el('section', { 'aria-live': 'polite' });
  contenido.replaceChildren(...await listaDisenos('PLANTILLA', d => abrirPlantilla(d, sitio)), sitio);
}

async function abrirPlantilla(plantilla, sitio) {
  const { parametros } = await pedir('plantillas/parametros?id=' + plantilla.id);
  const hoja = el('div');
  const hacer = async datos => {
    const direccion = new URLSearchParams({ id: plantilla.id, ...datos });
    const pdf = URL.createObjectURL(await pedirArchivo('plantillas/pdf?' + direccion));
    hoja.replaceChildren(el('p', {}, el('a', { href: 'api/plantillas/pdf?' + direccion, target: '_blank', rel: 'noopener' }, t('abrir_aparte'))),
      el('iframe', { class: 'pdf', src: pdf, title: plantilla.nombre }));
  };
  sitio.replaceChildren(el('h2', { class: 'separado' }, plantilla.nombre), parametros.length ? formulario({}, hacer, parametros.map(pregunta), boton(t('hacer_informe'))) : '', hoja);
  sitio.scrollIntoView({ block: 'nearest' });
  if (!parametros.length) await hacer({});
}

function pregunta({ nombre, descripcion, clase, inicial }) {
  const atributos = { name: nombre, value: inicial, required: false };
  if (clase === 'CASILLA') return casilla(descripcion || nombre, { name: nombre, checked: inicial === 'true' });
  return campo(descripcion || nombre, { ...atributos, ...{ FECHA: { type: 'date' }, NUMERO: { inputmode: 'decimal' } }[clase] });
}

export async function verFormularios(contenido) {
  contenido.replaceChildren(...await listaDisenos('FORMULARIO', d => abrirFormulario(d, contenido)));
}

/** La página la escribe quien administra. Los datos que lleva dentro llegan ya escapados y el navegador no ejecuta código de ella. */
async function abrirFormulario(diseno, contenido) {
  const form = el('form', { class: 'propio' });
  const hacer = async (pulsado, datos) => {
    const { html, mensaje } = await pedir('formularios/hacer', { id: diseno.id, accion: pulsado, datos });
    form.innerHTML = html;
    if (mensaje) avisar(traducir(mensaje));
  };
  form.addEventListener('submit', evento => {
    evento.preventDefault();
    intentar(() => hacer(evento.submitter?.name || 'enviar', leer(form)));
  });
  await hacer('', {});
  contenido.replaceChildren(cabeza(diseno.nombre, () => verFormularios(contenido)), form);
}

/** Un nombre que se repite llega como lista; una casilla sola, como true o false. */
function leer(form) {
  const datos = {};
  for (const nombre of new Set([...form.elements].filter(c => c.name && c.tagName !== 'BUTTON').map(c => c.name))) {
    const suyos = [...form.querySelectorAll(`[name="${CSS.escape(nombre)}"]`)];
    const valores = new FormData(form).getAll(nombre).filter(v => typeof v === 'string');
    datos[nombre] = suyos.length === 1 && suyos[0].type === 'checkbox' ? suyos[0].checked
      : suyos.length > 1 && suyos[0].type !== 'radio' || suyos[0].multiple ? valores : valores[0] ?? '';
  }
  return datos;
}
