/** Crea un elemento. El texto se inserta siempre como texto, nunca como HTML. */
export function el(etiqueta, atributos = {}, ...hijos) {
  const nodo = document.createElement(etiqueta);
  for (const [nombre, valor] of Object.entries(atributos)) {
    if (nombre.startsWith('on')) nodo.addEventListener(nombre.slice(2), valor);
    else if (nombre === 'style') Object.assign(nodo.style, valor);
    else if (valor === true) nodo.setAttribute(nombre, '');
    else if (valor !== false && valor != null) nodo.setAttribute(nombre, valor);
  }
  nodo.append(...hijos.flat(2).filter(h => h != null));
  return nodo;
}

export const campo = (texto, atributos) => el('label', {}, texto, el('input', { required: true, ...atributos }));

export const casilla = (texto, atributos) =>
  el('label', { class: 'casilla' }, el('input', { type: 'checkbox', ...atributos }), texto);

/** @param opciones lista de [valor, texto] */
export const lista = (texto, name, opciones, elegida) => el('label', {}, texto,
  el('select', { name }, opciones.map(([value, t]) => el('option', { value, selected: value === elegida }, t))));

export const boton = (texto, atributos) => el('button', atributos, texto);

/** Valores de un formulario; las casillas valen true o false. */
export function valores(formulario) {
  const datos = Object.fromEntries(new FormData(formulario));
  for (const c of formulario.querySelectorAll('[type=checkbox][name]')) datos[c.name] = c.checked;
  return datos;
}

export function descargar(nombre, blob) {
  const url = URL.createObjectURL(blob);
  el('a', { href: url, download: nombre }).click();
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
