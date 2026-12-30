import { cabeza, intentar, pedir, principal, t } from './comun.js';
import { el } from './dom.js';
import { editar } from './fichas.js';
import { icono } from './iconos.js';

/** Quién depende de quién. Lo que tiene varios superiores aparece debajo de cada uno. */
export async function verOrganigrama(tipo, volver) {
  const { filas } = await pedir('fichas?tipo=' + tipo);
  const ver = () => verOrganigrama(tipo, volver);
  const rama = fila => {
    const suyas = filas.filter(f => f.superior.includes(fila.id));
    return el('li', {}, el('button', { type: 'button', 'aria-label': t('editar_de', fila.nombre), onclick: () => intentar(() => editar(tipo, fila, ver)) },
      el('strong', {}, fila.nombre), el('small', {}, fila.cargo || fila.codigo)), suyas.length ? el('ul', {}, suyas.map(rama)) : null);
  };
  const imprimir = el('button', { type: 'button', class: 'simple salidas', onclick: () => print() }, icono('imprimir'), t('imprimir'));
  const titulo = t(tipo === 'EMPLEADO' ? 'empleados' : 'departamentos');
  principal.replaceChildren(cabeza(t('organigrama'), volver, el('small', {}, titulo), imprimir),
    el('div', { class: 'organigrama' }, el('ul', {}, filas.filter(f => !f.superior.length).map(rama))));
}
