import { avisar, cabeza, elegir, formulario, intentar, nada, pedir, principal, t } from './comun.js';
import { editorCodigo } from './codigo.js';
import { boton, campo, casilla, el, lista } from './dom.js';
import { icono } from './iconos.js';
import { verOrganigrama } from './organigrama.js';

const ANIO = new Date().getFullYear();
const INICIALES = {
  coeficiente_1: '0.05', coeficiente_2: '0.3', coeficiente_3: '-0.25', periodos: '3', frecuencia: 'ANUAL', desde: `${ANIO - 7}-01-01`, hasta: `${ANIO}-12-31`,
  margen: '0', activo: true, por_departamento: true, por_empleado: true,
};

/** Las fichas largas se reparten en partes; el resto de campos va a la general. */
const PARTES = {
  KPI: {
    parte_calculo: ['formula', 'tendencia', 'agregacion', 'agregacion_propia'], parte_valores: ['maximo', 'objetivo', 'minimo', 'criterio', 'comparar_con', 'margen'],
    parte_quien: ['departamento', 'por_departamento', 'empleado', 'por_empleado', 'activo'],
  },
  TRANSFERENCIA: {
    parte_archivos: ['nombres', 'programa_nombres', 'carpeta', 'carpeta_local'], parte_programa: ['programa', 'leer', 'codificacion', 'saltar', 'corte', 'separador', 'partes'],
  },
};
function repartir(tipo, campos) {
  const partes = PARTES[tipo] ?? {};
  const colocados = Object.values(partes).flat();
  return { parte_general: campos.filter(c => !colocados.includes(c.nombre)), ...Object.fromEntries(Object.entries(partes).map(([n, suyos]) => [n, campos.filter(c => suyos.includes(c.nombre))])) };
}

/** Dibuja el control que corresponde a un campo de la ficha. */
function control(c, valor, enlaces, tipo) {
  const nombre = t('campo_' + c.nombre);
  const base = { name: c.nombre, required: c.obligatorio };
  switch (c.clase) {
    case 'PARRAFO':
      return el('label', {}, nombre, el('textarea', { ...base, rows: 4 }, valor ?? ''));
    case 'CODIGO':
      return editorCodigo(tipo, c.nombre, valor);
    case 'DECIMAL':
      return campo(nombre, { ...base, value: valor, inputmode: 'decimal' });
    case 'FECHA':
      return campo(nombre, { ...base, type: 'date', value: valor });
    case 'CASILLA':
      return casilla(nombre, { name: c.nombre, checked: Boolean(valor) });
    case 'CLAVE':
      return campo(nombre, { ...base, type: 'password', autocomplete: 'new-password', placeholder: t('clave_conservar') });
    case 'OPCION':
      return lista(nombre, c.nombre, c.opciones.map(o => [o, t(o || 'ninguno')]), valor ?? '');
    case 'ENLACE':
      return lista(nombre, c.nombre, [...(c.obligatorio ? [] : [['', t('ninguno')]]), ...elegir(enlaces[c.destino])], String(valor ?? ''));
    case 'FUENTE':
      return lista(nombre, c.nombre, [['', t('esta_aplicacion')], ...elegir(enlaces.FUENTE)], String(valor ?? ''));
    case 'ENLACES':
      return enlaces[c.destino].length ? el('fieldset', { 'data-enlaces': c.nombre }, el('legend', {}, nombre),
        elegir(enlaces[c.destino]).map(([id, n]) => casilla(n, { value: id, checked: (valor ?? []).includes(Number(id)) }))) : null;
    default:
      return campo(nombre, { ...base, value: valor });
  }
}

/**
 * Abre el formulario de una ficha.
 * @param fila null para crear una nueva
 * @param valores valores ya decididos al crear, por ejemplo a qué perspectiva pertenece
 * @param volver función que redibuja la pantalla anterior
 */
export async function editar(tipo, fila, volver, valores = {}) {
  const { campos, enlaces } = await pedir('fichas?tipo=' + tipo);
  const datos = fila ?? { ...INICIALES, ...valores };
  // Un elemento no puede depender de sí mismo.
  if (fila && enlaces[tipo]) enlaces[tipo] = enlaces[tipo].filter(o => o.id !== fila.id);
  const falta = campos.find(c => c.clase === 'ENLACE' && c.obligatorio && !enlaces[c.destino].length);
  if (falta) {
    avisar(t('crear_antes', t('campo_' + falta.nombre)), true);
    return;
  }
  principal.replaceChildren(cabeza(fila?.nombre ?? t('crear_de', t(tipo)), volver, fila ? el('small', {}, t(tipo), ' · ', fila.codigo) : null),
    formulario({ class: 'ficha' }, async (recibidos, form) => {
      for (const grupo of form.querySelectorAll('[data-enlaces]'))
        recibidos[grupo.dataset.enlaces] = [...grupo.querySelectorAll(':checked')].map(c => c.value);
      await pedir('fichas', { tipo, id: fila?.id, valores: recibidos });
      avisar(t('guardado'));
      await volver();
    },
    Object.entries(repartir(tipo, campos)).map(([parte, suyos]) => el('section', { class: 'parte' }, el('div', {}, el('h2', {}, t(parte)), el('p', { class: 'nota' }, t('nota_' + parte))),
      el('div', { class: 'campos' }, parte === 'parte_general' ? campo(t('campo_codigo'), { name: 'codigo', value: fila?.codigo, required: false, maxlength: 20, placeholder: t('automatico_codigo') }) : null,
        suyos.map(c => control(c, datos[c.nombre], enlaces, tipo))))),
    el('div', { class: 'acciones fijas' }, boton(t('guardar')),
      boton(t('cancelar'), { type: 'button', class: 'discreto', onclick: () => intentar(volver) }),
      fila ? boton(t('eliminar'), {
        type: 'button', class: 'peligro',
        onclick: () => intentar(async () => {
          if (!confirm(t(tipo === 'KPI' ? 'confirmar_kpi' : 'confirmar', fila.nombre))) return;
          await pedir('fichas/borrar', { tipo, id: fila.id });
          avisar(t('eliminado'));
          await volver();
        }),
      }) : null)), ...(['KPI', 'PLANTILLA'].includes(tipo) && fila ? [await verAdjuntos(tipo, fila)] : []));
  scrollTo(0, 0);
}

async function verAdjuntos(tipo, ficha) {
  const suyos = tipo === 'KPI' ? {} : { tipo };
  const direccion = datos => new URLSearchParams({ ...suyos, ...datos });
  const seccion = el('section', { class: 'adjuntos' });
  const dibujar = async () => {
    const { adjuntos } = await pedir('adjuntos?' + direccion());
    seccion.replaceChildren(el('h2', {}, t('adjuntos')), tipo === 'PLANTILLA' ? el('p', { class: 'nota' }, t('adjuntos_plantilla')) : '', el('ul', {}, adjuntos.filter(a => a.ficha === ficha.id).map(a => el('li', {},
      el('a', { href: 'api/adjunto?' + direccion({ id: a.id }), target: '_blank', rel: 'noopener' }, a.nombre), ' ',
      boton(t('eliminar'), {
        type: 'button', class: 'discreto', 'aria-label': t('eliminar_de', a.nombre),
        onclick: () => intentar(async () => {
          if (!confirm(t('confirmar', a.nombre))) return;
          await pedir('adjuntos/borrar', { ...suyos, id: a.id });
          await dibujar();
        }),
      })))),
    el('label', {}, t('subir_archivo'), el('input', {
      type: 'file',
      onchange: ({ target }) => intentar(async () => {
        const [archivo] = target.files;
        if (!archivo) return;
        await pedir('adjuntos?' + direccion({ ficha: ficha.id, nombre: archivo.name }), archivo);
        avisar(t('guardado'));
        await dibujar();
      }),
    })));
  };
  await dibujar();
  return seccion;
}

/** A partir de cuántas fichas hace falta un buscador. */
const MUCHAS = 10;

/** Lista de fichas con botones para crear y editar. «mas» puede añadir otro a cada una; «acciones» van junto al título. */
export async function tabla(tipo, titulo, columnas, volver, mas = () => null, ...acciones) {
  const { filas, campos, enlaces } = await pedir('fichas?tipo=' + tipo);
  const mostrar = (fila, nombre) => {
    const c = campos.find(x => x.nombre === nombre);
    if (c?.clase === 'OPCION' && fila[nombre]) return t(fila[nombre]);
    if (c?.clase === 'ENLACE' && fila[nombre]) return enlaces[c.destino].find(o => o.id === fila[nombre]).nombre;
    if (c?.clase !== 'ENLACES') return fila[nombre] ?? '';
    return fila[nombre].map(id => enlaces[c.destino].find(o => o.id === id).nombre).join(', ');
  };
  const lineas = filas.map(f => el('tr', {}, columnas.map(c => el('td', { class: 'izquierda' }, mostrar(f, c))),
    el('td', {}, mas(f), ' ', boton(t('editar_'), { class: 'discreto', 'aria-label': t('editar_de', f.nombre), onclick: () => intentar(() => editar(tipo, f, volver)) }))));
  const textos = lineas.map(l => [...l.cells].slice(0, -1).map(c => c.textContent).join('\n').toLowerCase());
  const buscar = ({ target }) => lineas.forEach((l, i) => l.hidden = !textos[i].includes(target.value.trim().toLowerCase()));
  return el('section', {},
    el('div', { class: 'titulo' }, el('h2', {}, t(titulo)), el('div', { class: 'acciones' },
      filas.length > MUCHAS ? el('input', { type: 'search', placeholder: t('buscar'), 'aria-label': t('buscar'), oninput: buscar }) : null, filas.length ? acciones : null,
      el('button', { class: 'discreto', onclick: () => intentar(() => editar(tipo, null, volver)) }, icono('crear'), t('crear_de', t(tipo))))),
    filas.length ? el('div', { class: 'tabla' }, el('table', {},
      el('thead', {}, el('tr', {}, columnas.map(c => el('th', { class: 'izquierda' }, t('campo_' + c))), el('th', {}))),
      el('tbody', {}, lineas)))
      :
      nada('vacio'));
}

export async function verOrganizacion() {
  const organigrama = tipo => boton(t('organigrama'), { class: 'discreto', onclick: () => intentar(() => verOrganigrama(tipo, verOrganizacion)) });
  const partes = [
    await tabla('DEPARTAMENTO', 'departamentos', ['codigo', 'nombre', 'superior', 'direccion'], verOrganizacion, undefined, organigrama('DEPARTAMENTO')),
    await tabla('EMPLEADO', 'empleados', ['codigo', 'nombre', 'cargo', 'departamento', 'superior'], verOrganizacion, undefined, organigrama('EMPLEADO')),
  ];
  principal.replaceChildren(el('h1', {}, t('organizacion')), ...partes);
}
