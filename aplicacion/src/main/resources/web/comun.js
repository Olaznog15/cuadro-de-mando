import { pedir as pedirApi } from './api.js';
import { boton, casilla, el, valores } from './dom.js';
import { icono } from './iconos.js';
import { t, traducir } from './idioma.js';

export { fecha, fechaCorta, hoy, momento, numero, t, traducir } from './idioma.js';
export const principal = document.querySelector('main');
export const FRECUENCIAS = ['ANUAL', 'SEMESTRE', 'TRIMESTRE', 'MES', 'SEMANA', 'DIA'].map(f => [f, t(f)]);

/** Cuenta con la que se ha entrado; la pone app.js. */
export const sesion = { usuario: null };
export const puede = permiso => sesion.usuario.permisos.includes(permiso);

export async function pedir(ruta, datos) {
  try {
    return await pedirApi(ruta, datos);
  } catch (error) {
    error.message = traducir(error.message);
    throw error;
  }
}

/** Convierte [{id, nombre}] en opciones para una lista. */
export const elegir = opciones => opciones.map(o => [String(o.id), o.nombre]);

let reloj;
export function avisar(texto, error = false) {
  const aviso = document.querySelector('#aviso');
  aviso.textContent = texto;
  aviso.className = error ? 'error' : '';
  aviso.hidden = false;
  clearTimeout(reloj);
  reloj = setTimeout(() => { aviso.hidden = true; }, error ? 8000 : 3000);
}

/** Ejecuta una acción y enseña el error si falla. Si la sesión ha caducado, avisa a app.js para volver a la entrada. */
export async function intentar(accion) {
  try {
    await accion();
  } catch (error) {
    avisar(error.message, true);
    if (error.codigo === 401) dispatchEvent(new Event('sesioncaducada'));
  }
}

export function formulario(atributos, alEnviar, ...campos) {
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

/** Casillas para elegir varias opciones de una lista de [valor, texto]. */
export const grupo = (nombre, leyenda, opciones, elegidas) => el('fieldset', { 'data-grupo': nombre }, el('legend', {}, leyenda),
  opciones.map(([valor, texto]) => casilla(texto, { value: valor, checked: elegidas.map(String).includes(valor) })));
export const marcadas = (donde, nombre) => [...donde.querySelectorAll(`[data-grupo=${nombre}] :checked`)].map(c => c.value);

/** Tabla de textos con una última columna para los botones. */
export const tabla = (columnas, filas, hoja) => el('div', { class: 'tabla' }, el('table', { 'data-hoja': hoja },
  el('thead', {}, el('tr', {}, columnas.map(c => el('th', { class: 'izquierda' }, t(c))), el('th', {}))), el('tbody', {}, filas)));
/** Lo que se ve donde todavía no hay datos. */
export const nada = clave => el('p', { class: 'nada' }, icono('nada'), t(clave));
/** Título de una pantalla que se abre desde otra, con el botón para volver. */
export const cabeza = (titulo, volver, ...mas) => el('div', { class: 'cabeza' }, el('button', { type: 'button', class: 'simple', onclick: () => intentar(volver) }, icono('volver'), t('volver')), el('h1', {}, titulo), ...mas);
export const texto = (...contenido) => el('td', { class: 'izquierda' }, ...contenido);
export const accion = (clave, hacer, clase = 'discreto') => boton(t(clave), { class: clase, type: 'button', onclick: () => intentar(hacer) });
export const eliminar = (nombre, hacer) => accion('eliminar', async () => {
  if (confirm(t('confirmar', nombre))) await hacer();
}, 'peligro');

/** Pantalla con varias vistas. La elegida va en la dirección: #pantalla/vista. Cada vista puede pedir un permiso: [permiso, función]. */
export const conPestanas = (pantalla, todas) => async () => {
  const vistas = Object.fromEntries(Object.entries(todas).map(([n, v]) => [n, Array.isArray(v) ? v : ['VER', v]]).filter(([, [p]]) => puede(p)).map(([n, [, v]]) => [n, v]));
  const pedida = location.hash.split('/')[1];
  const actual = pedida in vistas ? pedida : Object.keys(vistas)[0];
  const contenido = el('div', { class: 'contenido' });
  principal.replaceChildren(el('p', { class: 'seccion' }, t(pantalla)), el('nav', { class: 'pestanas', 'aria-label': t(pantalla) }, Object.keys(vistas).map(v =>
    el('a', { href: `#${pantalla}/${v}`, 'aria-current': v === actual && 'page' }, t(v)))), contenido);
  await vistas[actual](contenido);
};
