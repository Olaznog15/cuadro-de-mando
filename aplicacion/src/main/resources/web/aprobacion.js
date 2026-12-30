import { accion, avisar, formulario, momento, pedir, puede, t, texto } from './comun.js';
import { boton, casilla, el } from './dom.js';

/** Por dónde va la aprobación, qué se ha respondido y, si la cuenta puede, el formulario para responder. */
export function verTramite(tramite, elemento, { pendientes, respuestas }, terminado, alCambiar) {
  const enviar = async (ruta, datos) => {
    await pedir('aprobaciones' + ruta, { tramite, elemento, ...datos });
    avisar(t('guardado'));
    await alCambiar();
  };
  return el('section', { class: 'tramite' }, el('div', { class: 'titulo' }, el('h2', {}, t('aprobacion')),
    !terminado && puede('EDITAR') ? pendientes.length ? accion('anular_solicitud', () => enviar('/anular')) : accion('solicitar_aprobacion', () => enviar('/solicitar'), '') : null),
  pendientes.map(p => el('div', { class: 'panel' }, el('h3', {}, t('paso_pendiente', t(p.nombre))), p.puede ? responder(tramite, p, enviar) : el('p', { class: 'nota' }, t('paso_ajeno')))),
  respuestas.length ? el('div', { class: 'tabla' }, el('table', { 'data-hoja': t('aprobacion') },
    el('thead', {}, el('tr', {}, ['paso', 'respuesta', 'motivo', 'cuenta', 'momento'].map(c => el('th', { class: 'izquierda' }, t(c))))),
    el('tbody', {}, respuestas.map(r => el('tr', {}, texto(t(r.paso)), texto(t(r.aprobado ? 'aprobado' : 'rechazado')), texto(r.motivo), texto(r.cuenta), texto(momento(r.instante)))))))
    : pendientes.length ? null : el('p', { class: 'nota' }, t('sin_solicitar')),
  pendientes.length ? el('details', {}, el('summary', {}, t('ver_dibujo')), el('div', { class: 'tabla' }, el('img', {
    class: 'dibujo', alt: t('ver_dibujo'), src: 'api/aprobaciones/dibujo?' + new URLSearchParams({ tramite, elemento, paso: pendientes[0].id }),
  }))) : null);
}

function responder(tramite, { id: paso, nombre }, enviar) {
  // En PDCA, al aprobar el último paso se puede preparar el proyecto siguiente.
  const ultimo = tramite === 'PDCA' && !['Plan', 'Do', 'Check'].includes(nombre);
  const motivo = el('textarea', { name: 'motivo', rows: 2, maxlength: 2000 });
  const form = formulario({ class: 'respuesta' }, datos => enviar('', { ...datos, paso, aprobado: true }),
    el('label', {}, t('motivo'), motivo), ultimo ? casilla(t('continuar_pdca'), { name: 'seguir' }) : null, boton(t('aprobar')),
    accion('rechazar', () => enviar('', { paso, aprobado: false, motivo: motivo.value }), 'peligro'));
  return form;
}
