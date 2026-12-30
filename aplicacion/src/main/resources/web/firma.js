import { t } from './comun.js';
import { boton, el } from './dom.js';

const ANCHO = 460;
const ALTO = 160;

/**
 * Sitio para firmar, con el ratón o el dedo, o con una imagen. La firma sale al imprimir y en Excel; no se envía ni se guarda.
 * @returns lo que se añade al informe
 */
export function firmar() {
  const firma = el('div', { class: 'firma' });
  const lienzo = el('canvas', { width: ANCHO * 2, height: ALTO * 2, role: 'img', 'aria-label': t('firma_dibujar') });
  const pincel = lienzo.getContext('2d');
  Object.assign(pincel, { lineWidth: 4, lineCap: 'round', lineJoin: 'round', strokeStyle: '#14213d' });
  const poner = datos => {
    firma.replaceChildren(el('img', { src: datos, alt: t('firma') }));
    firma.imagen = () => aPng(firma.firstChild);
  };
  const quitar = () => {
    pincel.clearRect(0, 0, lienzo.width, lienzo.height);
    firma.replaceChildren();
    delete firma.imagen;
  };
  const punto = e => [e.offsetX * lienzo.width / lienzo.clientWidth, e.offsetY * lienzo.height / lienzo.clientHeight];
  lienzo.addEventListener('pointerdown', e => {
    lienzo.setPointerCapture(e.pointerId);
    pincel.beginPath();
    pincel.moveTo(...punto(e));
  });
  lienzo.addEventListener('pointermove', e => {
    if (!lienzo.hasPointerCapture(e.pointerId)) return;
    pincel.lineTo(...punto(e));
    pincel.stroke();
  });
  lienzo.addEventListener('pointerup', () => poner(lienzo.toDataURL()));
  const imagen = el('input', {
    type: 'file', accept: 'image/png,image/jpeg,image/webp',
    onchange: () => {
      const lector = new FileReader();
      lector.addEventListener('load', () => poner(lector.result));
      if (imagen.files[0]) lector.readAsDataURL(imagen.files[0]);
    },
  });
  return [el('details', { class: 'firmar' }, el('summary', {}, t('firmar')), el('p', { class: 'nota' }, t('firma_nota')), lienzo,
    el('div', { class: 'acciones' }, boton(t('borrar_firma'), { type: 'button', class: 'discreto', onclick: quitar }), el('label', { class: 'subir' }, t('firma_imagen'), imagen))), firma];
}

function aPng(img) {
  const alto = Math.round(ANCHO * img.naturalHeight / img.naturalWidth);
  const hoja = el('canvas', { width: ANCHO, height: alto });
  hoja.getContext('2d').drawImage(img, 0, 0, ANCHO, alto);
  return { datos: hoja.toDataURL(), ancho: ANCHO, alto, etiqueta: t('firma') };
}
