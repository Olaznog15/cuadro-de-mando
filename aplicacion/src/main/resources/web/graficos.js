import { numero } from './comun.js';
import { el } from './dom.js';
import * as echarts from './externo/echarts.esm.min.js';

/** Azul para las cantidades; rojo solo para lo que baja. */
const tema = getComputedStyle(document.documentElement);
const color = nombre => tema.getPropertyValue('--' + nombre).trim();
export const AZUL = color('marca');
export const ROJO = '#e0525c';
export const ESCALA = ['#cce3fd', '#84b9f3', '#338ced', '#1b64be', '#0e3d7e'];
export const RAYA = color('linea');
export const TINTA = color('tinta');
export const SUAVE = color('suave');
const LETRA = { fontFamily: color('letra'), color: SUAVE };

/** Opciones que comparten todos los gráficos. El recuadro de ayuda se dibuja en el lienzo porque la web no admite estilos sueltos. */
export const AYUDA = { renderMode: 'richText', confine: true, backgroundColor: '#fff', borderColor: RAYA, textStyle: { ...LETRA, color: TINTA, fontSize: 13 } };
export const ejeTexto = (datos, extra = {}) => ({ type: 'category', data: datos, axisTick: { show: false }, axisLine: { lineStyle: { color: RAYA } }, axisLabel: LETRA, ...extra });
export const ejeValor = (extra = {}) => ({ type: 'value', splitLine: { lineStyle: { color: RAYA } }, axisLabel: LETRA, splitNumber: 4, ...extra });
export const cifra = v => v == null || Number.isNaN(Number(v)) ? '–' : numero.format(v);
export const corto = (texto, n) => texto.length > n ? texto.slice(0, n - 1) + '…' : texto;

/** Espera a tener sitio para dibujarse y se adapta cuando cambia el tamaño. Al quitarlo de la página libera la memoria. */
export function grafico(opcion, { alto = 240, etiqueta, clic } = {}) {
  const caja = el('div', { class: 'grafico', role: 'img', 'aria-label': etiqueta, style: { height: alto + 'px' } });
  let dibujo = null;
  new ResizeObserver((_, observador) => {
    if (!caja.isConnected) {
      dibujo?.dispose();
      observador.disconnect();
    } else if (dibujo) {
      dibujo.resize();
    } else if (caja.clientWidth) {
      dibujo = echarts.init(caja);
      dibujo.setOption({ textStyle: LETRA, animation: false, ...opcion });
      if (clic) dibujo.on('click', clic);
    }
  }).observe(caja);
  caja.imagen = () => conTitulo(dibujo.renderToCanvas({ pixelRatio: 2, backgroundColor: '#fff' }), etiqueta);
  return caja;
}

/** Imagen con su título encima, para que se entienda fuera de la página. */
function conTitulo(lienzo, etiqueta) {
  const papel = el('canvas', { width: lienzo.width, height: lienzo.height + 48 });
  const pincel = papel.getContext('2d');
  pincel.fillStyle = '#fff';
  pincel.fillRect(0, 0, papel.width, papel.height);
  pincel.fillStyle = TINTA;
  pincel.font = '600 26px system-ui, sans-serif';
  pincel.fillText(etiqueta, 8, 32, papel.width - 16);
  pincel.drawImage(lienzo, 0, 48);
  return { datos: papel.toDataURL(), ancho: papel.width / 2, alto: papel.height / 2, etiqueta };
}

let mundo;
/** Costas y fronteras de Natural Earth, incluidas en la aplicación. */
export async function cargarMundo() {
  mundo ??= fetch('externo/mundo.json').then(r => r.json()).then(datos => echarts.registerMap('mundo', datos));
  await mundo;
}
