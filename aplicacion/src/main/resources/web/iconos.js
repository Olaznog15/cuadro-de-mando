const SVG = 'http://www.w3.org/2000/svg';

/** Crea un elemento SVG. */
export function svg(etiqueta, atributos = {}, ...hijos) {
  const nodo = document.createElementNS(SVG, etiqueta);
  for (const [nombre, valor] of Object.entries(atributos)) if (valor != null) nodo.setAttribute(nombre, valor);
  nodo.append(...hijos.flat().filter(h => h != null));
  return nodo;
}

/** Dibujo de iconos.svg. Es solo un adorno: quien lo usa pone el texto. */
export const icono = nombre => svg('svg', { class: 'icono', 'aria-hidden': 'true' }, svg('use', { href: 'iconos.svg#' + nombre }));

/** Línea pequeña con la evolución. Los periodos sin valor no se dibujan. */
export function chispa(valores, { ancho = 96, alto = 28, relleno = false } = {}) {
  const hay = valores.filter(v => v != null);
  const dibujo = svg('svg', { class: 'chispa', viewBox: `0 0 ${ancho} ${alto}`, width: ancho, height: alto, 'aria-hidden': 'true' });
  if (!hay.length) return dibujo;
  const minimo = Math.min(...hay);
  const tramo = Math.max(...hay) - minimo || 1;
  const puntos = hay.map((v, i) => [4 + (hay.length > 1 ? i * (ancho - 8) / (hay.length - 1) : ancho - 8), alto - 5 - (v - minimo) * (alto - 10) / tramo]);
  const linea = puntos.map(p => p.map(n => n.toFixed(1)).join(' ')).join('L');
  if (relleno) dibujo.append(svg('path', { class: 'relleno', d: `M${linea}L${puntos.at(-1)[0]} ${alto}L${puntos[0][0]} ${alto}Z` }));
  dibujo.append(svg('path', { class: 'trazo', d: 'M' + linea }), svg('circle', { cx: puntos.at(-1)[0], cy: puntos.at(-1)[1], r: 3 }));
  return dibujo;
}

/** Anillo que se llena según el valor, de 0 a 100. */
export function anillo(valor, color, grosor = 9) {
  const parte = Math.max(0, Math.min(100, valor ?? 0));
  const circulo = extra => svg('circle', { cx: 50, cy: 50, r: 50 - grosor / 2, 'stroke-width': grosor, pathLength: 100, ...extra });
  return svg('svg', { class: 'anillo', viewBox: '0 0 100 100', 'aria-hidden': 'true' }, circulo({ class: 'pista' }),
    parte ? circulo({ stroke: color, 'stroke-dasharray': `${parte} 100`, 'stroke-linecap': 'round', transform: 'rotate(-90 50 50)' }) : null);
}
