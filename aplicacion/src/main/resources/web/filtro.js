import { elegir, formulario, FRECUENCIAS, pedir, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';

let ultimo = null;

/** Al salir, la siguiente persona no hereda el filtro. */
export const olvidarFiltro = () => { ultimo = null; };

export const lugar = (opciones, departamento, empleado) => [
  lista(t('departamento'), 'departamento', [['', t('toda')], ...elegir(opciones.departamentos)], departamento),
  opciones.empleados.length ? lista(t('empleado'), 'empleado', [['', t('ninguno')], ...elegir(opciones.empleados)], empleado) : null,
];

/** Pide las opciones. Si todavía no hay ninguna visión, lo explica y devuelve null. */
export async function pedirOpciones(contenido) {
  const opciones = await pedir('opciones');
  if (opciones.visiones.length) return opciones;
  contenido.replaceChildren(el('p', {}, t('sin_vision')));
  return null;
}

/** Formulario con el filtro y, debajo, lo que dibuje la función con el informe calculado. El filtro se recuerda entre pantallas. */
export async function conInforme(contenido, dibujar) {
  const opciones = await pedirOpciones(contenido);
  if (!opciones) return;
  const anio = new Date().getFullYear();
  const f = ultimo ?? {
    vision: String(opciones.visiones[0].id), frecuencia: 'ANUAL', desde: `${anio - 7}-01-01`, hasta: `${anio}-12-31`,
    departamento: '', empleado: '',
  };
  const resultado = el('section', { 'aria-live': 'polite' });
  const calcular = async filtro => {
    const informe = await pedir('informe?' + new URLSearchParams(filtro));
    ultimo = filtro;
    await dibujar(resultado, informe);
  };
  contenido.replaceChildren(formulario({}, calcular,
    lista(t('vision'), 'vision', elegir(opciones.visiones), f.vision),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, f.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: f.desde }),
    campo(t('hasta'), { name: 'hasta', type: 'date', value: f.hasta }),
    ...lugar(opciones, f.departamento, f.empleado),
    boton(t('calcular'))), resultado);
  await calcular(f);
}
