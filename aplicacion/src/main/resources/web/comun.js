import { pedir as pedirApi } from './api.js';
import { el, valores } from './dom.js';

const textos = await (await fetch('textos/es.json')).json();

/** Texto en el idioma de la persona. {0}, {1}... se sustituyen por los datos. */
export const t = (clave, ...datos) => (textos[clave] ?? clave).replace(/\{(\d)\}/g, (_, i) => datos[i]);
export const numero = new Intl.NumberFormat('es', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
export const principal = document.querySelector('main');
export const FRECUENCIAS = ['ANUAL', 'SEMESTRE', 'TRIMESTRE', 'MES', 'SEMANA', 'DIA'].map(f => [f, t(f)]);

/** Cuenta con la que se ha entrado; la pone app.js. */
export const sesion = { usuario: null };
export const puede = permiso => sesion.usuario.permisos.includes(permiso);

export const pedir = (ruta, datos) => pedirApi(ruta, datos, t('sin_conexion'));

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

/** Pantalla con varias vistas. La elegida va en la dirección: #pantalla/vista. */
export const conPestanas = (pantalla, vistas) => async () => {
  const pedida = location.hash.split('/')[1];
  const actual = pedida in vistas ? pedida : Object.keys(vistas)[0];
  const contenido = el('div');
  principal.replaceChildren(el('nav', { class: 'pestanas', 'aria-label': t(pantalla) }, Object.keys(vistas).map(v =>
    el('a', { href: `#${pantalla}/${v}`, 'aria-current': v === actual && 'page' }, t(v)))), contenido);
  await vistas[actual](contenido);
};
