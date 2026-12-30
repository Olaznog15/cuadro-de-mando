import { elegir, fecha, formulario, FRECUENCIAS, nada, pedir, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';
import { icono } from './iconos.js';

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
  contenido.replaceChildren(nada('sin_vision'));
  return null;
}

/** El filtro ocupa una línea con lo elegido y se abre para cambiarlo. */
function plegado({ departamentos, empleados }) {
  const texto = el('span');
  const nombre = (lista, id) => lista.find(x => String(x.id) === String(id))?.nombre;
  return {
    filtro: el('details', { class: 'plegado' }, el('summary', { title: t('cambiar_filtro') }, icono('filtro'), texto, icono('abrir'))),
    resumir: f => {
      texto.textContent = [t(f.frecuencia), `${fecha(f.desde)} – ${fecha(f.hasta)}`, nombre(empleados, f.empleado) ?? nombre(departamentos, f.departamento) ?? t('toda')].join(' · ');
    },
  };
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
    resumir(filtro);
    await dibujar(resultado, informe);
  };
  const { filtro, resumir } = plegado(opciones);
  filtro.append(formulario({ class: 'filtro' }, async datos => {
    await calcular(datos);
    filtro.open = false;
  },
    lista(t('vision'), 'vision', elegir(opciones.visiones), f.vision),
    lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, f.frecuencia),
    campo(t('desde'), { name: 'desde', type: 'date', value: f.desde }),
    campo(t('hasta'), { name: 'hasta', type: 'date', value: f.hasta }),
    ...lugar(opciones, f.departamento, f.empleado),
    boton(t('calcular'))));
  contenido.replaceChildren(filtro, resultado);
  await calcular(f);
}
