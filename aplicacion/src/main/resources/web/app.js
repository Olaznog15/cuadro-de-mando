import { elegirIdioma, verClave, verConfigurar, verEntrar } from './acceso.js';
import { mostrarAnuncios, verAgenda } from './agenda.js';
import { verAjustes } from './ajustes.js';
import { verAutomatico } from './automatico.js';
import { intentar, pedir, sesion, t } from './comun.js';
import { verCuadro } from './cuadro.js';
import { el } from './dom.js';
import { verEstructura } from './estructura.js';
import { verEstrategia } from './estrategia.js';
import { verOrganizacion } from './fichas.js';
import { olvidarFiltro } from './filtro.js';
import { icono } from './iconos.js';
import { verMedir } from './medir.js';
import { verMejora } from './mejora.js';
import { verUsuarios } from './usuarios.js';

/** Dirección de cada pantalla, permiso que necesita y función que la dibuja. */
const PANTALLAS = {
  cuadro: ['VER', verCuadro],
  // Se cargan al abrirlas porque llevan la biblioteca de gráficos.
  paneles: ['VER', async () => (await import('./paneles.js')).verPaneles()],
  informes: ['VER', async () => (await import('./informes.js')).verInformes()],
  consultas: ['VER', async () => (await import('./consultas.js')).verConsultas()],
  estrategia: ['VER', verEstrategia], mejora: ['VER', verMejora], agenda: ['VER', verAgenda], medir: ['MEDIR', verMedir], estructura: ['EDITAR', verEstructura],
  organizacion: ['EDITAR', verOrganizacion], usuarios: ['ADMINISTRAR', verUsuarios],
  automatico: ['ADMINISTRAR', verAutomatico],
  ajustes: ['ADMINISTRAR', verAjustes], clave: ['VER', verClave],
};
/** Cómo se reparten en el menú. */
const GRUPOS = {
  seguimiento: ['cuadro', 'paneles', 'informes', 'consultas'], planificar: ['estrategia', 'mejora', 'agenda'],
  datos: ['medir', 'estructura', 'organizacion'], administrar: ['usuarios', 'automatico', 'ajustes'],
};
const LATERAL = document.documentElement.dataset.estilo !== 'b';
const cabecera = document.querySelector('header');
const menu = document.querySelector('#menu');
const abrirMenu = abierto => {
  cabecera.classList.toggle('abierta', abierto);
  menu.setAttribute('aria-expanded', abierto);
  menu.replaceChildren(icono(abierto ? 'cerrar' : 'menu'));
};
const cerrarMenus = () => {
  abrirMenu(false);
  document.querySelector('#cuenta').open = false;
};

async function iniciar() {
  const estado = await pedir('estado');
  const { usuario } = estado;
  sesion.usuario = usuario;
  cabecera.hidden = !usuario;
  if (!estado.configurado) return verConfigurar(iniciar);
  if (!usuario) return verEntrar(iniciar);
  document.querySelector('#quien').replaceChildren(el('span', { class: 'inicial', 'aria-hidden': 'true' }, usuario.nombre.slice(0, 1).toUpperCase()), el('span', {}, usuario.nombre), icono('abrir'));
  await navegar();
}

async function navegar() {
  if (!sesion.usuario) return;
  const pedida = location.hash.slice(1).split('/')[0];
  const permitidas = Object.keys(PANTALLAS).filter(p => sesion.usuario.permisos.includes(PANTALLAS[p][0]));
  const actual = permitidas.includes(pedida) ? pedida : 'cuadro';
  cabecera.querySelector('nav').replaceChildren(...Object.entries(GRUPOS).map(([grupo, suyas]) => [grupo, suyas.filter(p => permitidas.includes(p))])
    .filter(([, suyas]) => suyas.length).map(([grupo, suyas]) => el('details', { class: suyas.includes(actual) ? 'grupo actual' : 'grupo', name: LATERAL ? null : 'menu', open: LATERAL },
      el('summary', {}, icono(grupo), t(grupo)), el('div', {}, suyas.map(p => el('a', { href: '#' + p, 'aria-current': p === actual && 'page' }, icono(p), t(p)))))));
  cerrarMenus();
  await intentar(PANTALLAS[actual][1]);
  await intentar(mostrarAnuncios);
}

document.title = t('aplicacion');
document.querySelector('#titulo').append(icono('aplicacion'), t('aplicacion'));
menu.setAttribute('aria-label', t('menu'));
menu.addEventListener('click', () => abrirMenu(!cabecera.classList.contains('abierta')));
document.querySelector('#clave').append(icono('clave'), t('clave'));
document.querySelector('#idioma').append(elegirIdioma());
document.querySelector('#salir').append(icono('salir'), t('salir'));
document.querySelector('#salir').addEventListener('click', () => intentar(async () => {
  await pedir('salir', {});
  olvidarFiltro();
  document.querySelector('#anuncios').hidden = true;
  await iniciar();
}));
addEventListener('hashchange', navegar);
addEventListener('sesioncaducada', () => intentar(iniciar));
await intentar(iniciar);
