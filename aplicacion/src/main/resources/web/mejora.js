import { conPestanas, pedir, t, tabla, texto } from './comun.js';
import { el } from './dom.js';
import { verEvaluaciones } from './evaluaciones.js';
import { verPdca } from './pdca.js';

export const verMejora = conPestanas('mejora', { pdca: verPdca, evaluaciones: verEvaluaciones, aprobaciones: verAprobaciones });

const DIRECCIONES = { PDCA: 'pdca', EVALUACION: 'evaluaciones' };

/** Lo que la cuenta tiene pendiente de aprobar. */
async function verAprobaciones(contenido) {
  const { aprobaciones } = await pedir('aprobaciones');
  contenido.replaceChildren(aprobaciones.length ? tabla(['nombre', 'tramite', 'paso'], aprobaciones.map(a => el('tr', {}, el('td', {}, a.nombre), texto(t(a.tramite)), texto(t(a.paso)),
    el('td', {}, el('a', { href: `#mejora/${DIRECCIONES[a.tramite]}/${a.elemento}` }, t('abrir')))))) : el('p', {}, t('sin_aprobaciones')));
}
